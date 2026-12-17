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
import app.seatcue.core.model.SoldOutBmsException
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
 * Seats ring only when they open (design 5.4.1). At a show's first seat check its free seats are the baseline: they never ring.
 * A seat rings once it has been seen booked at some check and is free again ([WatchedShowState.everBooked]); a match must contain
 * such a seat that the dedupe has not reported yet. The exception is a show listed after the alert was made (not in
 * [AlertWatchState.knownShowKeys]): all its free seats count as just opened at its first check. A show is "known at creation"
 * when a Stage 1 sub-watch's first successful poll listed it (each sub-watch takes its own baseline), or it is the fixed show.
 * A show that leaves the watched set (a show listed earlier pushes it out of the earliest [MAX_WATCHED]) keeps its seat history and its
 * dedupe in the state until it starts, and takes them back when it returns: a seat held when it left and released meanwhile still rings.
 * A state saved before this rule is upgraded on its first tick: the shows it already knew are known, and each of them takes its
 * baseline at its next seat check, so an upgrade never rings for seats that were already open.
 *
 * BookMyShow answers the seat layout of a fully sold-out show with an error ([SoldOutBmsException]). That is a good check in which
 * every seat is booked, not a failure: the failure count is reset, what the dedupe reported is forgotten, and [WatchedShowState.soldOut]
 * is set. The next layout that comes back has every free seat the alert is about newly opened (they were all booked), so a show that was
 * sold out when the alert was made rings when its first seat is released, and one sold out in between rings for the seats it frees.
 *
 * A show stays in its Stage 1 sub-watch's known shows until it has been missing from [DROP_AFTER_ABSENCES] successful
 * polls in a row (a flapping listing must not drop a show and forget its seats) or until it starts. A fatally stopped
 * Stage 1 sub-watch stops refreshing but its known shows stay until they start; a fatally stopped Stage 2 show
 * gives its watched slot to the next one. A show dropped for absence keeps its seat history (and dedupe, sold-out mark) until it has started:
 * a seat released while it was away still rings when it is listed again.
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
        return Tick(alertId, spec, startState(alertId, state)).run()
    }

    /** The state a tick starts from: a new alert's, or a stored one, upgraded to the newly-opened rule when it predates it. */
    private fun startState(alertId: Long, state: AlertWatchState?): AlertWatchState = when {
        state == null -> AlertWatchState(alertId, ringsOnNewlyOpened = true)
        state.ringsOnNewlyOpened -> state
        else -> state.copy(
            ringsOnNewlyOpened = true,
            // Everything the alert already knew about is old news; a show listed from now on is new. Each watched show's first seat check is its baseline.
            knownShowKeys = state.knownShowKeys + state.listedSessionIds + state.watchedShows.map { showKey(it.show) } +
                state.knownShows.values.flatten().map(::showKey),
            subWatches = state.subWatches.mapValues { (key, sub) -> if (key.startsWith("S1:") && sub.lastOkAt != null) sub.copy(baselined = true) else sub },
        )
    }

    /**
     * What one fetched layout says. [opened] are the free qualifying seats that count as newly opened at this check and [matched]
     * is the match that contains one of them (what the status shows); [eligibleIds] are the seats the alert is about, free or booked.
     */
    private sealed interface SeatCheck
    private class SeatPoll(
        val layout: SeatLayout, val candidates: List<Seat>, val availableIds: Set<String>, val eligibleIds: Set<String>,
        val opened: Set<String>, val matched: List<Seat>?,
    ) : SeatCheck
    /** BookMyShow's "sold out" answer instead of a layout: a successful check in which every seat is booked. */
    private data object SoldOut : SeatCheck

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
        val baselineKeys = LinkedHashSet(prev.knownShowKeys)
        val everBooked = LinkedHashMap(prev.everBookedByShow)   // by show key; includes the shows that are not in the watched set right now
        val absent = LinkedHashMap(prev.absentPolls)
        val droppedStarts = LinkedHashMap(prev.droppedStarts)   // shows dropped for absence that have not started: their seat history is kept
        val soldOutKeys = LinkedHashSet(prev.soldOutShowKeys)   // shows whose last seat check was "sold out"; includes the shows outside the watched set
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
            if (fixed != null) baselineKeys += showKey(fixed)   // the fixed show is known at creation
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

            bankSeatHistory(watched)
            // A show that has started can never be watched again (its date passing implies it): forget what we knew of its seats.
            // The shows that have not started keep their seat history and their dedupe while they are outside the watched set, so a seat
            // held (or already reported) when the show left is judged against that when it returns.
            val candidateKeys = candidates().map(::showKey).toSet()
            // A dropped show that is back in the listings, or has started, no longer needs its entry (a started one also forgets its key).
            val startedDropped = droppedStarts.filterValues { it <= nowIst }.keys
            droppedStarts.keys.removeAll(startedDropped + known.values.flatten().mapTo(HashSet(), ::showKey))
            baselineKeys.removeAll(startedDropped)
            val upcoming = candidateKeys + droppedStarts.keys
            baselineKeys.removeAll(known.values.flatten().filter { it.startsAt <= nowIst }.mapTo(HashSet(), ::showKey))
            everBooked.keys.retainAll(upcoming)
            soldOutKeys.retainAll(upcoming)
            val state = prev.copy(
                subWatches = subs, watchedShows = watched, listedSessionIds = listed,
                dedupe = dedupe.snapshot().filterKeys { it in upcoming }, nextDueAtMs = nextDue, status = status,
                lastCheckedAt = now, knownShows = known, alarmedShowKeys = alarmed, absentPolls = absent,
                stage1BatchAt = stage1BatchAt, stage2BatchAt = stage2BatchAt, knownShowKeys = baselineKeys, everBookedByShow = everBooked,
                droppedStarts = droppedStarts, soldOutShowKeys = soldOutKeys,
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
                val listing = day.shows.filter { ShowMatcher.matches(it, spec) }
                refreshKnown(key, listing)
                if (!subs.getValue(key).baselined) {   // the first successful poll of a sub-watch lists what was there at creation
                    baselineKeys += listing.map(::showKey)
                    subs[key] = subs.getValue(key).copy(baselined = true)
                }
            }
            // A date that is over: forget its sub-watch and shows.
            subs.keys.removeAll { it.startsWith("S1:") && it !in liveKeys }
            baselineKeys.removeAll(known.filterKeys { it !in liveKeys }.values.flatten().mapTo(HashSet(), ::showKey))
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
            droppedStarts.keys.removeAll(listedNow)
            val carried = known[key].orEmpty().filter { showKey(it) !in listedNow }.filter { s ->
                val k = showKey(s)
                val misses = (absent[k] ?: 0) + 1
                val keep = misses < DROP_AFTER_ABSENCES && s.startsAt > nowIst
                if (keep) absent[k] = misses else {
                    absent.remove(k)
                    if (s.startsAt > nowIst) droppedStarts[k] = s.startsAt   // dropped for absence, not started: keep its seat history
                }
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
            bankSeatHistory(watched)   // a show that leaves the watched set takes nothing with it: it comes back with its history
            watched = chosen.map { s ->
                old[showKey(s)]?.copy(show = s) ?: WatchedShowState(s, everBooked = everBooked[showKey(s)], soldOut = showKey(s) in soldOutKeys)
            }
            val watchedKeys = chosen.map(::s2Key).toSet()
            val poolKeys = pool.map(::s2Key).toSet()
            subs.keys.removeAll { it.startsWith("S2:") && it !in watchedKeys && !(subs.getValue(it).stopped && it in poolKeys) }
            watchedKeys.forEach { subs.getOrPut(it) { SubWatchState(it) } }
        }

        /** Notes each watched show's seat history in [everBooked] and its sold-out mark in [soldOutKeys], where they stay for as long as the show is a candidate. */
        private fun bankSeatHistory(shows: List<WatchedShowState>) {
            shows.forEach { ws ->
                val key = showKey(ws.show)
                ws.everBooked?.let { everBooked[key] = it }
                if (ws.soldOut) soldOutKeys += key else soldOutKeys -= key
            }
        }

        // ---- Stage 2 -------------------------------------------------------------------------------------------

        private suspend fun pollStage2() {
            if (!stage2Due) return
            watched = watched.map { ws ->
                val key = s2Key(ws.show)
                val sub = subs.getValue(key)
                if (sub.stopped || !seatPolled.add(key)) return@map ws
                if (seatPolled.size == 1) stage2BatchAt = completedAt()   // the batch begins with its first poll, after Stage 1 is done
                val check = poll(key) { pollSeats(ws) } ?: return@map ws
                when (check) {
                    is SeatPoll -> applySeats(ws, check)
                    SoldOut -> applySoldOut(ws)
                }
            }
        }

        /**
         * Everything the matcher says about one layout, computed before anything is remembered, so a throw changes nothing.
         * A free seat counts as newly opened when it was seen booked at an earlier check of this show; at the first check of a
         * show that was listed after the alert was made, every free seat counts (that is the moment its seats opened), and so it does at the
         * first layout after a "sold out" answer (every seat was booked meanwhile). That answer itself is [SoldOut], not an exception.
         */
        private suspend fun pollSeats(ws: WatchedShowState): SeatCheck {
            val show = ws.show
            val layout = try {
                seatApi.layout(show.venueCode, show.sessionId)
            } catch (e: SoldOutBmsException) {
                return SoldOut
            }
            val candidates = SeatMatcher.candidates(layout, spec.seats)
            val newlyListed = ws.everBooked == null && showKey(show) !in baselineKeys
            val booked = ws.everBooked.orEmpty()
            val opened = candidates.map { it.id }.filterTo(HashSet()) { newlyListed || ws.soldOut || it in booked }
            return SeatPoll(
                layout, candidates, layout.rows.flatMap { row -> row.seats.filter { it.available }.map { it.id } }.toSet(),
                SeatMatcher.eligibleIds(layout, spec.seats), opened, if (opened.isEmpty()) null else SeatMatcher.match(layout, spec.seats, opened),
            )
        }

        /**
         * "Sold out": every seat is booked. Nothing is free, so whatever the dedupe reported is forgotten (a seat released later is news again),
         * and the show is marked [WatchedShowState.soldOut] so that the next layout counts every free seat as newly opened (the layout of a
         * sold-out show cannot say which seats exist, so the seats it booked cannot be listed in [WatchedShowState.everBooked] now).
         */
        private fun applySoldOut(ws: WatchedShowState): WatchedShowState {
            val key = showKey(ws.show)
            dedupe.newMatches(key, emptyList(), emptySet())
            baselineKeys += key   // from its first check on, a show is no longer "listed after creation"
            return ws.copy(everBooked = ws.everBooked.orEmpty(), soldOut = true, matchedSeatIds = emptyList())
        }

        private fun applySeats(ws: WatchedShowState, poll: SeatPoll): WatchedShowState {
            val show = ws.show
            val key = showKey(show)
            // The dedupe must see every successful poll, and only those (see SeatDedupe's caller contract).
            val fresh = dedupe.newMatches(key, poll.candidates, poll.availableIds)
            val freshIds = fresh.mapTo(HashSet()) { it.id }
            // A match rings only when it contains a seat that opened (was booked before) and that the dedupe has not reported yet.
            val ringing = poll.opened.filterTo(HashSet()) { it in freshIds }
            val chosen = if (ringing.isEmpty()) null else SeatMatcher.match(poll.layout, spec.seats, ringing)
            baselineKeys += key   // from its first check on, a show is no longer "listed after creation"
            val updated = ws.copy(
                everBooked = ws.everBooked.orEmpty() + (poll.eligibleIds - poll.availableIds) + poll.opened,
                matchedSeatIds = (chosen ?: poll.matched)?.map { it.id }.orEmpty(), soldOut = false,
            )
            if (chosen == null) return updated
            val first = !ws.alarmed && key !in alarmed
            events += WatchEvent.SeatsFound(alertId, show, chosen, first, rowZone(poll.layout, chosen.first()))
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
