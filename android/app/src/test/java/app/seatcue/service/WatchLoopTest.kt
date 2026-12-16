package app.seatcue.service

import app.seatcue.core.bms.SeatLayoutApi
import app.seatcue.core.bms.VenueShowsApi
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.model.TransientBmsException
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.SubWatchState
import app.seatcue.core.watch.WatchEngine
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.data.StoredAlert
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

private val IST = ZoneId.of("Asia/Kolkata")
private val NOW: Instant = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(IST).toInstant()
private val NOW_MS = NOW.toEpochMilli()
private const val MIN = 60_000L

/** A wall clock the test moves by hand. */
private class MutableClock(var at: Instant) : Clock() {
    override fun getZone(): ZoneId = IST
    override fun withZone(zone: ZoneId): Clock = error("not used")
    override fun instant(): Instant = at
}

/** Records the order of dispatch / save / markEnded in [journal]; a save for an id in [rejectSaves] answers false (alert gone). */
private class FakeStore(private val journal: MutableList<String>) : AlertStore {
    val alerts = LinkedHashMap<Long, StoredAlert>()
    val states = HashMap<Long, AlertWatchState>()
    val ended = ArrayList<Pair<Long, Long>>()
    val rejectSaves = HashSet<Long>()

    override suspend fun activeAlerts() = alerts.values.toList()
    override suspend fun loadWatchState(id: Long) = states[id]
    override suspend fun saveWatchState(state: AlertWatchState): Boolean {
        journal += "save:${state.alertId}"
        if (state.alertId in rejectSaves) return false
        states[state.alertId] = state
        return true
    }
    override suspend fun markEnded(id: Long, at: Long) {
        journal += "markEnded:$id"
        ended += id to at
        alerts.remove(id)
    }
}

private fun spec(venue: String, dates: List<String> = listOf("20261216"), fixed: Show? = null, venues: List<String> = listOf(venue)) =
    AlertSpec("hyderabad", "HYD", "avengers", "Avengers", null, null, emptySet(), venues, dates, emptyList(), fixed,
        SeatPreference(2, false, null, false, null, null, true), "ET1")

private fun show(venue: String, session: String, startsAt: LocalDateTime = LocalDateTime.of(2026, 12, 16, 20, 30)) =
    Show(venue, "Venue $venue", "20261216", session, "ET1", "Avengers", "2D", "Telugu", "DOLBY", "S1", startsAt)

/** A date in the past ends an alert on its first tick (Ended event); no matching shows are ever listed. */
private val PAST = listOf("20261215")

/**
 * The real [WatchEngine] over an empty byvenue listing and a seat API that always fails, so a tick does exactly what the
 * engine says for its state. The engine's `totalWatchedShows` lambda doubles as a probe (what the loop told it) and as the
 * way to make a tick throw, which the engine itself never does.
 */
private class Rig(retryMs: Long = 5 * MIN) {
    val clock = MutableClock(NOW)
    val journal = ArrayList<String>()
    val store = FakeStore(journal)
    val logs = ArrayList<String>()
    val venueCalls = ArrayList<String>()
    val totalsSeen = ArrayList<Int>()
    val failDispatchFor = HashSet<Long>()
    var explodeOnTick = 0
    /** How long each listing fetch takes on [clock]; the real queue spaces requests >= 1 s apart, so polls complete staggered. */
    var venueCallTakes = 0L
    var explodeWith: Throwable = IllegalStateException("boom")
    private var ticks = 0
    private val loop: WatchLoop

    private val engine = WatchEngine(
        VenueShowsApi { url ->
            venueCalls += url.substringAfter("venueCode=")
            clock.at = clock.at.plusMillis(venueCallTakes)
            """{"ShowDetails":[]}"""
        },
        SeatLayoutApi { throw TransientBmsException("no layout in this test") },
        clock, { 60_000 }, { 5 * MIN },
        { if (++ticks == explodeOnTick) throw explodeWith; loop.totalWatchedShows.also { totalsSeen += it } },
    )
    private val sink = EventSink { alert, _ ->
        journal += "dispatch:${alert.id}"
        if (alert.id in failDispatchFor) error("sink down")
    }

    init { loop = WatchLoop(store, engine, sink, clock, { retryMs }, logs::add) }

    val totalWatchedShows get() = loop.totalWatchedShows
    suspend fun runOnce() = loop.runOnce()

    fun add(id: Long, spec: AlertSpec, state: AlertWatchState? = null) {
        store.alerts[id] = StoredAlert(id, spec, paused = false, createdAt = 0, endedAt = null)
        if (state != null) store.states[id] = state
    }
}

class WatchLoopTest {
    @Test fun dueAlertsOnly() = runTest {
        val r = Rig()
        r.add(1, spec("V1"))                                                      // never ticked: due
        r.add(2, spec("V2"), AlertWatchState(2, nextDueAtMs = NOW_MS + 10 * MIN))  // later: not due
        r.add(3, spec("V3"), AlertWatchState(3, nextDueAtMs = NOW_MS - 1))         // overdue: due
        val result = r.runOnce()
        assertEquals(listOf("V1", "V3"), r.venueCalls)
        assertEquals("alert 2 was not touched", NOW_MS + 10 * MIN, r.store.states.getValue(2).nextDueAtMs)
        assertEquals(0L, r.store.states.getValue(2).lastCheckedAt ?: 0L)
        assertEquals(3, result.activeCount)
        assertEquals(NOW_MS + 5 * MIN, result.nextWakeAtMs)
    }

    @Test fun dispatchBeforeSave() = runTest {
        val r = Rig()
        r.add(1, spec("V1", PAST))   // ends this tick, so it has an Ended event to dispatch
        r.add(2, spec("V2"))
        r.failDispatchFor += 1
        val result = r.runOnce()
        // The sink crashed: nothing of alert 1 is persisted (a persisted alarmedShowKeys would swallow a first alarm), it is
        // not marked ended either, and alert 2 is unaffected.
        assertEquals(listOf("dispatch:1", "save:2"), r.journal)
        assertNull(r.store.states[1])
        assertTrue(r.store.ended.isEmpty())
        assertEquals(2, result.activeCount)
        assertEquals(1, result.failingCount)
        assertEquals(NOW_MS + WatchLoop.DISPATCH_RETRY_MS, result.nextWakeAtMs)
        assertTrue(r.logs.any { "sink down" in it })

        // The sink is back: the retry ticks alert 1 again, so its events are dispatched again, then saved, then it ends.
        r.failDispatchFor.clear()
        r.clock.at = NOW.plusMillis(WatchLoop.DISPATCH_RETRY_MS)
        val retry = r.runOnce()
        assertEquals(listOf("dispatch:1", "save:2", "dispatch:1", "save:1", "markEnded:1"), r.journal)
        assertEquals(1, retry.activeCount)
        assertEquals(0, retry.failingCount)
    }

    @Test fun staleSaveDropped() = runTest {
        val r = Rig()
        r.add(1, spec("V1", PAST))   // would end, but was deleted / paused while its tick ran
        r.add(2, spec("V2"))
        r.store.rejectSaves += 1
        val result = r.runOnce()
        assertEquals(listOf("dispatch:1", "save:1", "save:2"), r.journal)
        assertTrue("a dropped alert must not be marked ended", r.store.ended.isEmpty())
        assertNull(r.store.states[1])
        assertEquals(1, result.activeCount)
        assertEquals(0, result.failingCount)
        assertEquals(NOW_MS + 5 * MIN, result.nextWakeAtMs)
    }

    @Test fun endedSavesThenMarks() = runTest {
        val r = Rig()
        r.add(1, spec("V1", PAST))
        val result = r.runOnce()
        assertEquals(listOf("dispatch:1", "save:1", "markEnded:1"), r.journal)
        assertEquals(listOf(1L to NOW_MS), r.store.ended)
        assertEquals(AlertStatus.ENDED, r.store.states.getValue(1).status)
        assertEquals(LoopResult(activeCount = 0, nextWakeAtMs = Long.MAX_VALUE, seatWatching = false, failingCount = 0, lastCheckAtMs = NOW_MS), result)
    }

    @Test fun endedStateWithoutMarkIsRepaired() = runTest {
        // A crash between "save ENDED" and "markEnded" leaves an active alert whose state is ENDED and never due again.
        val r = Rig()
        r.add(1, spec("V1", PAST), AlertWatchState(1, nextDueAtMs = Long.MAX_VALUE, status = AlertStatus.ENDED, lastCheckedAt = NOW_MS - MIN))
        val result = r.runOnce()
        assertEquals(listOf("save:1", "markEnded:1"), r.journal)
        assertTrue("an ended alert is never polled again", r.venueCalls.isEmpty())
        assertEquals(0, result.activeCount)
        assertEquals(Long.MAX_VALUE, result.nextWakeAtMs)
    }

    @Test fun tickExceptionDoesNotKillLoop() = runTest {
        val r = Rig(retryMs = 2 * MIN)
        r.add(1, spec("V1"))
        r.add(2, spec("V2"))
        r.explodeOnTick = 1   // alert 1's tick throws
        val first = r.runOnce()
        assertNull("a failed tick leaves the state alone", r.store.states[1])
        assertNotNull("the next alert is still ticked and saved", r.store.states[2])
        assertEquals(listOf("V2"), r.venueCalls)
        assertEquals(2, first.activeCount)
        assertEquals(1, first.failingCount)
        assertEquals(NOW_MS + 2 * MIN, first.nextWakeAtMs)   // retried after the Stage 1 interval, not at once
        assertTrue(r.logs.any { "boom" in it })

        r.clock.at = NOW.plusMillis(MIN)   // still waiting out its retry, although its stored state says "due"
        val early = r.runOnce()
        assertEquals(listOf("V2"), r.venueCalls)
        assertEquals(1, early.failingCount)
        assertEquals(NOW_MS + 2 * MIN, early.nextWakeAtMs)

        r.clock.at = NOW.plusMillis(2 * MIN)
        val retried = r.runOnce()
        assertEquals(listOf("V2", "V1"), r.venueCalls)
        assertNotNull(r.store.states[1])
        assertEquals(0, retried.failingCount)
    }

    @Test fun retryDelayOverflowIsSafe() = runTest {
        val r = Rig(retryMs = Long.MAX_VALUE)
        r.add(1, spec("V1"))
        r.explodeOnTick = 1
        val result = r.runOnce()
        assertEquals(Long.MAX_VALUE, result.nextWakeAtMs)
        assertEquals(1, result.activeCount)
    }

    @Test fun cancellationIsNotSwallowed() = runTest {
        val r = Rig()
        r.add(1, spec("V1"))
        r.explodeOnTick = 1
        r.explodeWith = CancellationException("service stopped")
        try {
            r.runOnce()
            fail("expected CancellationException")
        } catch (e: CancellationException) {
            assertTrue(r.journal.isEmpty())
        }
    }

    @Test fun totalWatchedShowsSummed() = runTest {
        val r = Rig()
        val watched = { n: Int, venue: String -> List(n) { WatchedShowState(show(venue, "$venue-$it")) } }
        r.add(1, spec("V1"), AlertWatchState(1, watchedShows = watched(2, "V1"), nextDueAtMs = 0))               // due
        r.add(2, spec("V2"), AlertWatchState(2, watchedShows = watched(3, "V2"), nextDueAtMs = NOW_MS + 10 * MIN)) // not due, still counts
        r.add(3, spec("V3"))                                                                                      // due, no state
        r.runOnce()
        // The sum of the loaded states, taken before any tick: the first tick emptying alert 1's watched set changes nothing.
        assertEquals(listOf(5, 5), r.totalsSeen)
        assertEquals(5, r.totalWatchedShows)
    }

    @Test fun nextWakeIsMinDue() = runTest {
        val r = Rig()
        r.add(1, spec("V1"), AlertWatchState(1, nextDueAtMs = NOW_MS + 10 * MIN))
        r.add(2, spec("V2"), AlertWatchState(2, nextDueAtMs = NOW_MS + 4 * MIN))
        r.add(3, spec("V3"), AlertWatchState(3, nextDueAtMs = NOW_MS + 15 * MIN))
        val result = r.runOnce()
        assertTrue(r.venueCalls.isEmpty())
        assertEquals(3, result.activeCount)
        assertEquals(NOW_MS + 4 * MIN, result.nextWakeAtMs)
    }

    @Test fun nextWakeNeverWhenAllEnded() = runTest {
        val empty = Rig().runOnce()
        assertEquals(LoopResult(0, Long.MAX_VALUE, false, 0, null), empty)

        val r = Rig()
        r.add(1, spec("V1", PAST))
        r.add(2, spec("V2", PAST))
        val result = r.runOnce()
        assertEquals(0, result.activeCount)
        assertEquals(Long.MAX_VALUE, result.nextWakeAtMs)

        // An alert that is "never due" (Long.MAX_VALUE) among the active ones must not overflow either.
        val r2 = Rig()
        r2.add(1, spec("V1"), AlertWatchState(1, nextDueAtMs = Long.MAX_VALUE))
        val never = r2.runOnce()
        assertEquals(1, never.activeCount)
        assertEquals(Long.MAX_VALUE, never.nextWakeAtMs)
    }

    /** What the engine leaves behind for an alert whose Stage 1 batch began [agoMs] before [NOW_MS] and lasted a few seconds. */
    private fun midCycle(id: Long, venue: String, agoMs: Long) = AlertWatchState(
        id, nextDueAtMs = NOW_MS - agoMs + 5 * MIN, stage1BatchAt = NOW_MS - agoMs,
        subWatches = mapOf("S1:$venue:20261216" to SubWatchState("S1:$venue:20261216", lastCheckedAt = NOW_MS - agoMs + 1_000)),
    )

    @Test fun coalescesDueWithin2s() = runTest {
        val r = Rig()
        r.add(1, spec("V1"))                                  // due now
        r.add(2, spec("V2"), midCycle(2, "V2", 5 * MIN - 2_000))   // due in 2 s: ticked in the same pass
        r.add(3, spec("V3"), midCycle(3, "V3", 5 * MIN - 2_001))   // just outside the window
        val result = r.runOnce()
        assertEquals("alerts 1 and 2 were ticked, 3 was not", 2, r.totalsSeen.size)
        // The engine's own due check stays strict: alert 2 is looked at but its poll waits for its own due time.
        assertEquals(listOf("V1"), r.venueCalls)
        assertEquals(NOW_MS + 2_000, result.nextWakeAtMs)
    }

    @Test fun oneWakePerCycle() = runTest {
        val r = Rig()
        r.venueCallTakes = 1_000   // polls complete 1 s apart, as the request queue spaces them
        r.add(1, spec("V1", venues = listOf("V1", "V2", "V3")))
        var result = r.runOnce()
        repeat(3) {
            assertEquals("each pass polls all three theatres", 3 * (it + 1), r.venueCalls.size)
            r.clock.at = Instant.ofEpochMilli(result.nextWakeAtMs)   // the very next wake, not a later one
            result = r.runOnce()
        }
        assertEquals("exactly one pass per Stage 1 cycle: 4 passes, 3 polls each", 12, r.venueCalls.size)
        assertEquals(NOW_MS + 4 * 5 * MIN, result.nextWakeAtMs)
    }

    @Test fun seatWatchingFlag() = runTest {
        val r = Rig()
        r.add(1, spec("V1"))
        assertFalse("Stage 1 only", r.runOnce().seatWatching)

        r.add(2, spec("V2", fixed = show("V2", "77")))   // a fixed show that has not started is seat-watched at once
        r.clock.at = NOW.plusMillis(5 * MIN)
        val result = r.runOnce()
        assertTrue(result.seatWatching)
        assertEquals(1, r.store.states.getValue(2).watchedShows.size)
        assertEquals(NOW_MS + 5 * MIN + 60_000, result.nextWakeAtMs)   // the seat interval is the sooner wake
    }

    @Test fun failingAndStoppedCounts() = runTest {
        val r = Rig()
        fun sub(venue: String, failures: Int, stopped: Boolean = false) =
            mapOf("S1:$venue:20261216" to SubWatchState("S1:$venue:20261216", consecutiveFailures = failures, stopped = stopped))
        fun add(id: Long, status: AlertStatus, subs: Map<String, SubWatchState> = emptyMap()) =
            r.add(id, spec("V$id"), AlertWatchState(id, nextDueAtMs = NOW_MS + MIN, status = status, subWatches = subs))
        add(1, AlertStatus.FAILING)
        add(2, AlertStatus.STOPPED)
        add(3, AlertStatus.MATCH_FOUND, sub("V3", failures = 5))                  // a match, and a part of it failing for 5 polls
        add(4, AlertStatus.WATCHING_SEATS, sub("V4", failures = 4))               // not yet
        add(5, AlertStatus.MATCH_FOUND, sub("V5", failures = 5, stopped = true))   // a part that stopped for good is not "failing"
        add(6, AlertStatus.WAITING_FOR_SHOWS)
        val result = r.runOnce()
        assertEquals(6, result.activeCount)
        assertEquals("FAILING, and a live sub-watch at 5 failures behind a match", 2, result.failingCount)
        assertEquals("STOPPED", 1, result.stoppedCount)
    }

    @Test fun failingAndLastCheckComeFromStates() = runTest {
        val r = Rig()
        r.add(1, spec("V1"), AlertWatchState(1, nextDueAtMs = NOW_MS + MIN, status = AlertStatus.FAILING, lastCheckedAt = NOW_MS - 1_000))
        r.add(2, spec("V2"), AlertWatchState(2, nextDueAtMs = NOW_MS + 2 * MIN, lastCheckedAt = NOW_MS - 5_000))
        val result = r.runOnce()
        assertEquals(1, result.failingCount)
        assertEquals(NOW_MS - 1_000, result.lastCheckAtMs)
    }
}
