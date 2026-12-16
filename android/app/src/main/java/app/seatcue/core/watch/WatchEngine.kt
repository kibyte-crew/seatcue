package app.seatcue.core.watch

import app.seatcue.core.bms.SeatLayoutApi
import app.seatcue.core.bms.VenueShowsApi
import app.seatcue.core.bms.seatIntervalMs
import app.seatcue.core.match.SeatDedupe
import app.seatcue.core.match.SeatMatcher
import app.seatcue.core.match.ShowMatcher
import app.seatcue.core.match.rowZone
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.Show
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs one alert (design §5.1, §6): Stage 1 polls each theatre x date for matching shows, the earliest [MAX_WATCHED]
 * not yet started become the watched set, Stage 2 polls each watched show's seats. State lives in [AlertWatchState];
 * the engine itself holds none, so a [tick] only needs the state the previous tick returned (null for a new alert,
 * which makes every sub-watch due at once).
 *
 * A tick runs every due sub-watch once, one after the other (the request queue paces the HTTP calls). A sub-watch is
 * `S1:<venue>:<date>`, `S2:<venue>:<session>`; its failures are counted per sub-watch (5 in a row: one [WatchEvent.Failing];
 * fatal: [WatchEvent.Stopped] once and never polled again). Cancellation is never swallowed; any other exception
 * counts as a transient failure.
 */
class WatchEngine(
    private val venueApi: VenueShowsApi,
    private val seatApi: SeatLayoutApi,
    /** Wall clock; show times are compared as Asia/Kolkata local times. */
    private val clock: Clock,
    private val seatBaseMs: () -> Long,
    private val stage1Ms: () -> Long,
    /** Shows being seat-watched across all alerts, which stretches the seat interval above 10. */
    private val totalWatchedShows: () -> Int,
) {
    suspend fun tick(alertId: Long, spec: AlertSpec, state: AlertWatchState?): TickResult {
        // Ended is terminal and was announced by the tick that ended the alert.
        if (state != null && state.status == AlertStatus.ENDED) return TickResult(state, emptyList(), AlertStatus.ENDED, NEVER)
        return Tick(alertId, spec, state ?: AlertWatchState(alertId)).run()
    }

    private class SeatPoll(val layout: SeatLayout, val candidates: List<Seat>, val chosen: List<Seat>?, val availableIds: Set<String>)

    private inner class Tick(val alertId: Long, val spec: AlertSpec, val prev: AlertWatchState) {
        val now = clock.millis()
        val nowIst: LocalDateTime = LocalDateTime.ofInstant(clock.instant(), IST)
        val today: String = nowIst.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)
        val stage1Interval = stage1Ms()
        val seatInterval = seatIntervalMs(seatBaseMs(), totalWatchedShows())

        val events = ArrayList<WatchEvent>()
        val subs = LinkedHashMap(prev.subWatches)
        val known = LinkedHashMap(prev.knownShows)
        val listed = LinkedHashSet(prev.listedSessionIds)
        val alarmed = LinkedHashSet(prev.alarmedShowKeys)
        val dedupe = SeatDedupe(prev.dedupe)
        var watched: List<WatchedShowState> = emptyList()

        suspend fun run(): TickResult {
            val fixed = spec.fixedShow
            if (fixed == null) pollStage1()
            watched = reconcile(watchedSet())
            pollStage2()

            val ended = if (fixed != null) fixed.startsAt <= nowIst
            else spec.dates.all { it < today } || (!spec.seats.watchSeats && listed.isNotEmpty())
            val live = subs.values.filter { !it.stopped }
            val status = when {
                ended -> AlertStatus.ENDED
                watched.any { it.matchedSeatIds.isNotEmpty() } -> AlertStatus.MATCH_FOUND
                live.any { it.consecutiveFailures >= FAILING_AFTER } -> AlertStatus.FAILING
                subs.isNotEmpty() && live.isEmpty() -> AlertStatus.STOPPED
                watched.isNotEmpty() -> AlertStatus.WATCHING_SEATS
                else -> AlertStatus.WAITING_FOR_SHOWS
            }
            // Never in the past; with nothing live to poll, look again later so the end of the dates is still noticed.
            val nextDue = if (ended) NEVER else maxOf(now, live.minOfOrNull { (it.lastCheckedAt ?: now) + intervalOf(it) } ?: (now + stage1Interval))
            if (ended) events += WatchEvent.Ended(alertId)

            val watchedKeys = watched.map { showKey(it.show) }.toSet()
            val state = prev.copy(
                subWatches = subs, watchedShows = watched, listedSessionIds = listed,
                dedupe = dedupe.snapshot().filterKeys { it in watchedKeys }, nextDueAtMs = nextDue, status = status,
                lastCheckedAt = now, knownShows = known, alarmedShowKeys = alarmed,
            )
            return TickResult(state, events, status, nextDue)
        }

        private fun intervalOf(sub: SubWatchState) = if (sub.key.startsWith("S1:")) stage1Interval else seatInterval

        private fun due(sub: SubWatchState, interval: Long) = sub.lastCheckedAt?.let { now - it >= interval } ?: true

        /**
         * Runs [block] for sub-watch [key] and does its success / failure bookkeeping. Null when the poll failed
         * (the caller must then leave everything the poll would have updated alone).
         */
        private suspend fun <T : Any> poll(key: String, block: suspend () -> T): T? {
            val sub = subs.getValue(key)
            try {
                val result = block()
                subs[key] = sub.copy(consecutiveFailures = 0, failingNotified = false, lastOkAt = now, lastError = null, lastCheckedAt = now)
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (e: FatalBmsException) {
                val reason = e.message.orEmpty()
                subs[key] = sub.copy(stopped = true, stoppedReason = reason, lastCheckedAt = now)
                events += WatchEvent.Stopped(alertId, key, reason)
            } catch (e: Exception) {   // TransientBmsException, and anything unexpected counts as one
                val error = e.message ?: e.javaClass.simpleName
                val failures = sub.consecutiveFailures + 1
                val report = failures >= FAILING_AFTER && !sub.failingNotified
                subs[key] = sub.copy(
                    consecutiveFailures = failures, lastError = error, lastCheckedAt = now,
                    failingNotified = sub.failingNotified || report,
                )
                if (report) events += WatchEvent.Failing(alertId, key, error)
            }
            return null
        }

        // ---- Stage 1 -------------------------------------------------------------------------------------------

        private suspend fun pollStage1() {
            val liveKeys = HashSet<String>()
            for (date in spec.dates.filter { it >= today }) for (venue in spec.venueCodes) {
                val key = "S1:$venue:$date"
                liveKeys += key
                val sub = subs.getOrPut(key) { SubWatchState(key) }
                if (sub.stopped || !due(sub, stage1Interval)) continue
                val day = poll(key) { venueApi.day(venue, date) } ?: continue
                known[key] = day.shows.filter { ShowMatcher.matches(it, spec) }
            }
            // A date that is over: forget its sub-watch and shows.
            subs.keys.removeAll { it.startsWith("S1:") && it !in liveKeys }
            known.keys.removeAll { it !in liveKeys }

            val fresh = known.values.flatten().distinctBy(::showKey).filter { showKey(it) !in listed }.sortedWith(SHOW_ORDER)
            if (fresh.isNotEmpty()) {
                listed += fresh.map(::showKey)
                events += WatchEvent.ShowsListed(alertId, fresh)
            }
        }

        /** The shows to watch seats of: the fixed show, or the earliest [MAX_WATCHED] not yet started from live Stage 1. */
        private fun watchedSet(): List<Show> {
            spec.fixedShow?.let { return if (it.startsAt > nowIst) listOf(it) else emptyList() }
            if (!spec.seats.watchSeats) return emptyList()
            return known.filterKeys { subs[it]?.stopped != true }.values.flatten()
                .associateBy(::showKey).values
                .filter { it.startsAt > nowIst }
                .sortedWith(SHOW_ORDER)
                .take(MAX_WATCHED)
        }

        /** Keeps the state of shows that stay watched; shows that left lose their sub-watch (their dedupe goes at the end). */
        private fun reconcile(shows: List<Show>): List<WatchedShowState> {
            val old = prev.watchedShows.associateBy { showKey(it.show) }
            val result = shows.map { s -> old[showKey(s)]?.copy(show = s) ?: WatchedShowState(s) }
            val keys = result.map { s2Key(it.show) }.toSet()
            subs.keys.removeAll { it.startsWith("S2:") && it !in keys }
            keys.forEach { subs.getOrPut(it) { SubWatchState(it) } }
            return result
        }

        // ---- Stage 2 -------------------------------------------------------------------------------------------

        private suspend fun pollStage2() {
            watched = watched.map { ws ->
                val key = s2Key(ws.show)
                val sub = subs.getValue(key)
                if (sub.stopped || !due(sub, seatInterval)) return@map ws
                val seats = poll(key) { pollSeats(ws.show) } ?: return@map ws
                applySeats(ws, seats)
            }
        }

        /** Everything the matcher says about one layout, computed before anything is remembered, so a throw changes nothing. */
        private suspend fun pollSeats(show: Show): SeatPoll {
            val layout = seatApi.layout(show.venueCode, show.sessionId)
            return SeatPoll(
                layout, SeatMatcher.candidates(layout, spec.seats), SeatMatcher.match(layout, spec.seats),
                layout.rows.flatMap { row -> row.seats.filter { it.available }.map { it.id } }.toSet(),
            )
        }

        private fun applySeats(ws: WatchedShowState, poll: SeatPoll): WatchedShowState {
            val show = ws.show
            val key = showKey(show)
            // The dedupe must see every successful poll, and only those (see SeatDedupe's caller contract).
            val fresh = dedupe.newMatches(key, poll.candidates, poll.availableIds)
            val chosen = poll.chosen
            val updated = ws.copy(matchedSeatIds = chosen?.map { it.id }.orEmpty())
            if (chosen == null || fresh.isEmpty()) return updated
            val first = !ws.alarmed && key !in alarmed
            events += WatchEvent.SeatsFound(alertId, show, chosen, first, rowZone(poll.layout, chosen.first().row))
            alarmed += key
            return updated.copy(alarmed = true, lastMatchAt = now)
        }
    }

    private companion object {
        val IST: ZoneId = ZoneId.of("Asia/Kolkata")
        val SHOW_ORDER = compareBy<Show>({ it.startsAt }, { it.venueCode }, { it.sessionId })
        const val MAX_WATCHED = 5
        const val FAILING_AFTER = 5
        const val NEVER = Long.MAX_VALUE

        /** Identifies a show across venues (a session id alone need not be unique); also the dedupe key. */
        fun showKey(show: Show) = "${show.venueCode}:${show.sessionId}"
        fun s2Key(show: Show) = "S2:${showKey(show)}"
    }
}
