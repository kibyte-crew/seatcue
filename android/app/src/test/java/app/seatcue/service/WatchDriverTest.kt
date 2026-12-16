@file:OptIn(ExperimentalCoroutinesApi::class)

package app.seatcue.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIN = 60_000L
private const val START = 1_000_000L

/** [WatchDriver] on virtual time, so nothing here really waits. [results] are what successive passes return. */
private class DriverRig(private val test: TestScope, results: List<() -> LoopResult>, private val firstPassTakes: Long = 0) {
    private val queue = ArrayDeque(results)
    val pokes = Channel<Unit>(Channel.CONFLATED)
    val events = ArrayList<String>()
    val ends = ArrayList<LoopResult>()
    val logs = ArrayList<String>()
    private fun now() = START + test.currentTime
    /** Start of every pass, in ms since the test began. */
    val passAt = ArrayList<Long>()

    init {
        val driver = WatchDriver(
            runOnce = {
                passAt += test.currentTime
                events += "pass"
                if (passAt.size == 1) delay(firstPassTakes)
                queue.removeFirstOrNull()?.invoke() ?: LoopResult(1, Long.MAX_VALUE, false, 0, null)
            },
            now = ::now, pokes = pokes,
            onPassStart = { events += "start" },
            onPassEnd = { ends += it; events += "end" },
            log = logs::add,
        )
        test.backgroundScope.launch { driver.run() }
    }
}

private fun at(ms: Long, active: Int = 1) = { LoopResult(active, START + ms, false, 0, null) }

class WatchDriverTest {
    @Test fun nextPassWaitsUntilNextWake() = runTest {
        val rig = DriverRig(this, listOf(at(5 * MIN), at(12 * MIN)))
        runCurrent()
        assertEquals(listOf(0L), rig.passAt)
        advanceTimeBy(5 * MIN - 1); runCurrent()
        assertEquals("not before the wake time", listOf(0L), rig.passAt)
        advanceTimeBy(1); runCurrent()
        assertEquals(listOf(0L, 5 * MIN), rig.passAt)
        assertEquals(listOf("start", "pass", "end", "start", "pass", "end"), rig.events)   // hooks wrap every pass
        assertEquals(listOf(START + 5 * MIN, START + 12 * MIN), rig.ends.map { it.nextWakeAtMs })
    }

    @Test fun pokeRunsAPassAtOnce() = runTest {
        val rig = DriverRig(this, listOf(at(8 * MIN)))
        runCurrent()
        advanceTimeBy(MIN); runCurrent()
        assertEquals(listOf(0L), rig.passAt)
        rig.pokes.trySend(Unit)   // e.g. an alert was just created
        runCurrent()
        assertEquals(listOf(0L, MIN), rig.passAt)
    }

    @Test fun pokeDuringAPassIsNotLost() = runTest {
        val rig = DriverRig(this, listOf(at(8 * MIN)), firstPassTakes = 5_000)
        runCurrent()
        advanceTimeBy(1_000); runCurrent()
        rig.pokes.trySend(Unit)   // arrives while the first pass is still running
        advanceTimeBy(4_000); runCurrent()
        assertEquals("the pass that follows the first one starts right after it", listOf(0L, 5_000L), rig.passAt)
    }

    @Test fun waitIsCappedAndNeverSpins() = runTest {
        // Nothing scheduled (or the next wake is overdue): the driver still re-reads the database every 10 min at the latest,
        // and never runs passes back to back faster than once a second.
        val rig = DriverRig(this, listOf(at(Long.MAX_VALUE - START, active = 0), at(-5_000)))
        runCurrent()
        advanceTimeBy(WatchDriver.MAX_WAIT_MS - 1); runCurrent()
        assertEquals(listOf(0L), rig.passAt)
        advanceTimeBy(1); runCurrent()
        assertEquals(listOf(0L, WatchDriver.MAX_WAIT_MS), rig.passAt)
        advanceTimeBy(WatchDriver.MIN_WAIT_MS - 1); runCurrent()
        assertEquals(2, rig.passAt.size)
        advanceTimeBy(1); runCurrent()
        assertEquals(WatchDriver.MAX_WAIT_MS + WatchDriver.MIN_WAIT_MS, rig.passAt.last())
    }

    @Test fun failedPassDoesNotKillTheDriver() = runTest {
        val rig = DriverRig(this, listOf({ error("database is locked") }, at(9 * MIN)))
        runCurrent()
        assertTrue(rig.logs.any { "database is locked" in it })
        // We could not read the alerts, so we must not conclude there are none (that would stop the service).
        val failed = rig.ends.single()
        assertTrue(failed.activeCount >= 1)
        assertTrue(failed.failingCount >= 1)
        assertEquals(START + WatchDriver.ERROR_RETRY_MS, failed.nextWakeAtMs)
        advanceTimeBy(WatchDriver.ERROR_RETRY_MS); runCurrent()
        assertEquals(listOf(0L, WatchDriver.ERROR_RETRY_MS), rig.passAt)
    }
}
