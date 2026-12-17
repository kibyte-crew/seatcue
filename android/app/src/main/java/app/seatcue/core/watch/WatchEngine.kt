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

/** Consecutive failed polls of one sub-watch after which it counts as failing (one [WatchEvent.Failing], "failing" in the UI). */
const val FAILING_AFTER = 5

/**
 * Runs one alert (design §5.1, §6): Stage 1 polls each theatre x date for matching shows, the earliest [MAX_WATCHED]
 * not yet started become the watched set, Stage 2 polls each watched show's seats. State lives in [AlertWatchState];
 * the engine itself holds none, so a [tick] only needs the state the previous tick returned (null for a new alert,
 * which makes every sub-watch due at once).
 *
 * A stage is polled in batches: when it is due, a tick polls every live sub-watch of that stage once, one after the other
 * (the request queue paces the HTTP calls), and notes when the batch began ([AlertWatchState.stage1BatchAt] /
 * [AlertWatchState.stage2BatchAt]). Stage 1 is due again one stage 1 interval after its batch began, Stage 2 one seat
 * interval after its batch began, so the sub-watches of a stage always come due together and the service wakes once per
 * cycle, not once per sub-watch. A sub-watch is `S1:<venue>:<date>`, `S2:<venue>:<session>`; its failures are counted
 * per sub-watch (5 in a row: one [WatchEvent.Failing]; fatal: [WatchEvent.Stopped] once and never polled again).
 * Cancellation is never swallowed; any other exception counts as a transient failure. `lastCheckedAt` / `lastOkAt` are
 * stamped when each poll completes (for display and failure bookkeeping only; they no longer decide what is due).
 *
 * A show stays in its Stage 1 sub-watch's known shows until it has been missing from [DROP_AFTER_ABSENCES] successful
 * polls in a row (a flapping listing must not drop a show and forget its seats) or until it starts. A fatally stopped
 * Stage 1 sub-watch stops refreshing but its known shows stay until they start; a fatally stopped Stage 2 show
 * gives its watched slot to the next one.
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
        private val startedAt = clock.instant()   // one read: the same moment as epoch ms and as an IST time
        val now = startedAt.toEpochMilli()
        val nowIst: LocalDateTime = LocalDateTime.ofInstant(startedAt, IST)
        val today: String = nowIst.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)
        val stage1Interval = stage1Ms()
        val seatInterval = seatIntervalMs(seatBaseMs(), totalWatchedShows())

        val events = ArrayList<WatchEvent>()
        val subs = LinkedHashMap(prev.subWatches)
        val known = LinkedHashMap(prev.knownShows)
        val listed = LinkedHashSet(prev.listedSessionIds)
        val alarmed = LinkedHashSet(prev.alarmedShowKeys)
        val absent = LinkedHashMap(prev.absentPolls)
        val dedupe = SeatDedupe(prev.dedupe)
        var watched: List<WatchedShowState> = prev.watchedShows
        var stage1BatchAt = prev.stage1BatchAt
        var stage2BatchAt = prev.stage2BatchAt
        // Decided once, from the state the tick began with: a batch that starts in this tick is not due "again" in it.
        val stage1Due = isDue(prev.stage1BatchAt, stage1Interval)
        val stage2Due = isDue(prev.stage2BatchAt, seatInterval)
        val seatPolled = HashSet<String>()   // S2 keys polled in this tick (a replacement show joins the batch already running)

        suspend fun run(): TickResult {
            val fixed = spec.fixedShow
            if (fixed == null) pollStage1()
            do {   // a show that stops for good frees its slot, and the show that takes it is polled in this same tick
                val stoppedBefore = stoppedSeatWatches()
                reconcile()
                pollStage2()
            } while (stoppedSeatWatches() > stoppedBefore)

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
            // A stage that has live sub-watches is next due one interval after its batch began. Never in the past; with
            // nothing live to poll, look again later so the end of the dates is still noticed.
            val dues = listOfNotNull(
                stage1BatchAt?.takeIf { live.any { it.key.startsWith("S1:") } }?.plus(stage1Interval),
                stage2BatchAt?.takeIf { live.any { it.key.startsWith("S2:") } }?.plus(seatInterval),
            )
            val nextDue = if (ended) NEVER else maxOf(now, dues.minOrNull() ?: (now + stage1Interval))
            if (ended) events += WatchEvent.Ended(alertId)

            val watchedKeys = watched.map { showKey(it.show) }.toSet()
            val state = prev.copy(
                subWatches = subs, watchedShows = watched, listedSessionIds = listed,
                dedupe = dedupe.snapshot().filterKeys { it in watchedKeys }, nextDueAtMs = nextDue, status = status,
                lastCheckedAt = now, knownShows = known, alarmedShowKeys = alarmed, absentPolls = absent,
                stage1BatchAt = stage1BatchAt, stage2BatchAt = stage2BatchAt,
            )
            return TickResult(state, events, status, nextDue)
        }

        private fun isDue(batchAt: Long?, interval: Long) = batchAt == null || now - batchAt >= interval

        private fun stoppedSeatWatches() = subs.values.count { it.stopped && it.key.startsWith("S2:") }

        /** The moment a poll finished; one clock read, taken after the fetch so that a slow request is not backdated. */
        private fun completedAt() = clock.instant().toEpochMilli()

        /**
         * Runs [block] for sub-watch [key] and does its success / failure bookkeeping. Null when the poll failed
         * (the caller must then leave everything the poll would have updated alone).
         */
        private suspend fun <T : Any> poll(key: String, block: suspend () -> T): T? {
            val sub = subs.getValue(key)
            try {
                val result = block()
                val at = completedAt()
                subs[key] = sub.copy(consecutiveFailures = 0, failingNotified = false, lastOkAt = at, lastError = null, lastCheckedAt = at)
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (e: FatalBmsException) {
                val reason = e.message.orEmpty()
                subs[key] = sub.copy(stopped = true, stoppedReason = reason, lastCheckedAt = completedAt())
                events += WatchEvent.Stopped(alertId, key, reason)
            } catch (e: Exception) {   // TransientBmsException, and anything unexpected counts as one
                val error = e.message ?: e.javaClass.simpleName
                val failures = sub.consecutiveFailures + 1
                val report = failures >= FAILING_AFTER && !sub.failingNotified
                subs[key] = sub.copy(
                    consecutiveFailures = failures, lastError = error, lastCheckedAt = completedAt(),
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
                if (sub.stopped || !stage1Due) continue
                stage1BatchAt = now   // the batch began with this tick
                val day = poll(key) { venueApi.day(venue, date) } ?: continue
                refreshKnown(key, day.shows.filter { ShowMatcher.matches(it, spec) })
            }
            // A date that is over: forget its sub-watch and shows.
            subs.keys.removeAll { it.startsWith("S1:") && it !in liveKeys }
            known.keys.removeAll { it !in liveKeys }
            val knownKeys = known.values.flatten().map(::showKey).toSet()
            absent.keys.retainAll(knownKeys)

            // Only shows that can still be attended are news; one that started before it was ever seen is not.
            val fresh = known.values.flatten().distinctBy(::showKey)
                .filter { showKey(it) !in listed && it.startsAt > nowIst }.sortedWith(SHOW_ORDER)
            if (fresh.isNotEmpty()) {
                listed += fresh.map(::showKey)
                events += WatchEvent.ShowsListed(alertId, fresh)
            }
        }

        /**
         * [key]'s known shows after a successful poll: [listing], plus the shows it used to list that are missing now
         * but have not yet been missing [DROP_AFTER_ABSENCES] successful polls in a row and have not started.
         */
        private fun refreshKnown(key: String, listing: List<Show>) {
            val listedNow = listing.map(::showKey).toSet()
            absent.keys.removeAll(listedNow)
            val carried = known[key].orEmpty().filter { showKey(it) !in listedNow }.filter { s ->
                val k = showKey(s)
                val misses = (absent[k] ?: 0) + 1
                val keep = misses < DROP_AFTER_ABSENCES && s.startsAt > nowIst
                if (keep) absent[k] = misses else absent.remove(k)
                keep
            }
            known[key] = listing + carried
        }

        /** Shows that may be watched: the fixed show, or every known show that has not started. */
        private fun candidates(): List<Show> {
            spec.fixedShow?.let { return listOf(it).filter { s -> s.startsAt > nowIst } }
            if (!spec.seats.watchSeats) return emptyList()
            return known.values.flatten().associateBy(::showKey).values.filter { it.startsAt > nowIst }
        }

        /**
         * Sets [watched] to the earliest [MAX_WATCHED] candidates whose seat watch has not stopped for good, keeping the
         * state of shows that stay. A show that left loses its sub-watch (its dedupe goes at the end); a stopped one
         * keeps it while it is still a candidate, so it is never polled again.
         */
        private fun reconcile() {
            val pool = candidates()
            val chosen = pool.filter { subs[s2Key(it)]?.stopped != true }.sortedWith(SHOW_ORDER).take(MAX_WATCHED)
            val old = watched.associateBy { showKey(it.show) }
            watched = chosen.map { s -> old[showKey(s)]?.copy(show = s) ?: WatchedShowState(s) }
            val watchedKeys = chosen.map(::s2Key).toSet()
            val poolKeys = pool.map(::s2Key).toSet()
            subs.keys.removeAll { it.startsWith("S2:") && it !in watchedKeys && !(subs.getValue(it).stopped && it in poolKeys) }
            watchedKeys.forEach { subs.getOrPut(it) { SubWatchState(it) } }
        }

        // ---- Stage 2 -------------------------------------------------------------------------------------------

        private suspend fun pollStage2() {
            if (!stage2Due) return
            watched = watched.map { ws ->
                val key = s2Key(ws.show)
                val sub = subs.getValue(key)
                if (sub.stopped || !seatPolled.add(key)) return@map ws
                if (seatPolled.size == 1) stage2BatchAt = completedAt()   // the batch begins with its first poll, after Stage 1 is done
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
            val at = subs.getValue(s2Key(show)).lastCheckedAt
            return updated.copy(alarmed = true, lastMatchAt = at, notifiedSeatIds = chosen.map { it.id }, notifiedAt = at)
        }
    }

    companion object {
        /** How many listed shows one alert watches for seats (the earliest ones). */
        const val MAX_WATCHED = 5
        private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
        private val SHOW_ORDER = compareBy<Show>({ it.startsAt }, { it.venueCode }, { it.sessionId })
        private const val DROP_AFTER_ABSENCES = 3
        private const val NEVER = Long.MAX_VALUE

        /** Identifies a show across venues (a session id alone need not be unique); also the dedupe key. */
        private fun showKey(show: Show) = "${show.venueCode}:${show.sessionId}"
        private fun s2Key(show: Show) = "S2:${showKey(show)}"
    }
}
