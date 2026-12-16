package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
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

    @Test fun noWaitFailsFastDuringBackoff() = runTest {
        val q = queue()
        q.onResult(Family.SEAT_LAYOUT, 403)
        var ran = false
        val e = try {
            q.run(Family.SEAT_LAYOUT, waitForBackoff = false) { ran = true }
            null
        } catch (e: TransientBmsException) { e }
        assertEquals("fails at once instead of sleeping out the 30 s", 0L, currentTime)
        assertFalse(ran)
        assertEquals(403, e!!.httpStatus)
        assertEquals("backing off", e.message)
        assertEquals("a refused call is not another 403", 30_000L, q.backoffMs(Family.SEAT_LAYOUT))

        // The spacing lock is untouched: another family still goes straight through, at the same instant.
        var other = -1L
        q.run(Family.BYVENUE, waitForBackoff = false) { other = currentTime }
        assertEquals(0L, other)
        // And once the backoff is over the same call runs.
        advanceTimeBy(30_000)
        q.run(Family.SEAT_LAYOUT, waitForBackoff = false) { ran = true }
        assertTrue(ran)
    }

    @Test fun noWaitCallQueuedBehindARenewedBackoffFailsToo() = runTest {
        // It got past the first check, then waited for the spacing lock while someone else's 403 renewed the backoff.
        val q = queue()
        var failed: TransientBmsException? = null
        launch { q.run(Family.LOOKUP) { q.onResult(Family.LOOKUP, 403) } }
        launch {
            try { q.run(Family.LOOKUP, waitForBackoff = false) { } } catch (e: TransientBmsException) { failed = e }
        }
        advanceTimeBy(5_000); runCurrent()
        assertEquals(403, failed?.httpStatus)
        // and the lock was released: a later request is not stuck behind it
        var later = false
        launch { q.run(Family.BYVENUE) { later = true } }
        advanceTimeBy(1_000); runCurrent()
        assertTrue(later)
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
