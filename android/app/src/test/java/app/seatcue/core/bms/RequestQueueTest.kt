package app.seatcue.core.bms

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RequestQueueTest {
    private fun TestScope.queue() = RequestQueue(clock = { currentTime }, sleeper = { delay(it) })

    @Test fun requestsAreSpacedOneSecond() = runTest {
        val q = queue()
        val starts = mutableListOf<Long>()
        repeat(3) { launch { q.run(Family.BYVENUE) { starts += currentTime } } }
        advanceTimeBy(10_000); runCurrent()
        assertEquals(listOf(0L, 1000L, 2000L), starts)
    }

    @Test fun backoffDoublesOn403() = runTest {
        val q = queue()
        assertEquals(0L, q.backoffMs(Family.LOOKUP))
        q.onResult(Family.LOOKUP, 403); assertEquals(30_000L, q.backoffMs(Family.LOOKUP))
        q.onResult(Family.LOOKUP, 403); assertEquals(60_000L, q.backoffMs(Family.LOOKUP))
        q.onResult(Family.LOOKUP, 403); assertEquals(120_000L, q.backoffMs(Family.LOOKUP))
    }

    @Test fun backoffCapsAt15Minutes() = runTest {
        val q = queue()
        repeat(40) { q.onResult(Family.PAGE, 403) }
        assertEquals(900_000L, q.backoffMs(Family.PAGE))
    }

    @Test fun successResetsBackoff() = runTest {
        val q = queue()
        q.onResult(Family.PAGE, 403); q.onResult(Family.PAGE, 403)
        q.onResult(Family.PAGE, 200)
        assertEquals(0L, q.backoffMs(Family.PAGE))
        q.onResult(Family.PAGE, 403)
        assertEquals(30_000L, q.backoffMs(Family.PAGE))
    }

    @Test fun backoffDelaysTheBackedOffFamily() = runTest {
        val q = queue()
        q.onResult(Family.SEAT_LAYOUT, 403)
        var startedAt = -1L
        launch { q.run(Family.SEAT_LAYOUT) { startedAt = currentTime } }
        advanceTimeBy(29_999); runCurrent()
        assertEquals(-1L, startedAt)
        advanceTimeBy(1); runCurrent()
        assertEquals(30_000L, startedAt)
    }

    @Test fun backoffDoesNotBlockOtherFamilies() = runTest {
        val q = queue()
        q.onResult(Family.SEAT_LAYOUT, 403)
        var seatDone = false
        var byvenueDone = false
        launch { q.run(Family.SEAT_LAYOUT) { seatDone = true } }
        launch { q.run(Family.BYVENUE) { byvenueDone = true } }
        runCurrent()
        assertTrue(byvenueDone)
        assertFalse(seatDone)
        // a request of another family started later still flows while seat waits
        launch { q.run(Family.LOOKUP) { } }
        advanceTimeBy(1_000); runCurrent()
        assertFalse(seatDone)
        advanceTimeBy(29_000); runCurrent()
        assertTrue(seatDone)
    }

    @Test fun queuedWaitersRespectRenewedBackoff() = runTest {
        val q = queue()
        q.onResult(Family.LOOKUP, 403)
        val starts = mutableListOf<Long>()
        var first = true
        repeat(3) {
            launch {
                q.run(Family.LOOKUP) {
                    starts += currentTime
                    if (first) { first = false; q.onResult(Family.LOOKUP, 403) }
                }
            }
        }
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(30_000L), starts)
        advanceTimeBy(59_000); runCurrent()
        assertEquals(listOf(30_000L), starts) // new 60 s backoff runs until 90 000
        advanceTimeBy(1_000); runCurrent()
        advanceTimeBy(1_000); runCurrent()
        assertEquals(listOf(30_000L, 90_000L, 91_000L), starts)
    }

    @Test fun seatIntervalStretchesAbove10Shows() {
        assertEquals(66_000L, seatIntervalMs(60_000, 11))
        assertEquals(60_000L, seatIntervalMs(60_000, 5))
    }
}
