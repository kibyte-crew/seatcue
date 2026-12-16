package app.seatcue.alert

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlarmPlayerTest {
    private class FakeRinger : Ringer {
        var starts = 0; var stops = 0
        override fun start(style: AlarmStyle) { starts++ }
        override fun stop() { stops++ }
    }

    private val ringer = FakeRinger()
    private val scope = TestScope()
    private var autoStops = 0
    private val player = AlarmPlayer(ringer, scope, onAutoStop = { autoStops++ }, log = {})

    @Test fun stopCompletesWhenRingerThrows() {
        val throwing = object : Ringer {
            override fun start(style: AlarmStyle) {}
            override fun stop() { throw SecurityException("cancelVibrate: no VIBRATE") }
        }
        val p = AlarmPlayer(throwing, scope, onAutoStop = { autoStops++ }, log = {})
        p.start()
        p.stop()
        assertFalse(p.ringing)
        scope.advanceTimeBy(10 * 60_000L); scope.runCurrent()
        assertEquals("timeout cancelled", 0, autoStops)
        assertTrue("can ring again", p.start())
    }

    @Test fun secondAlarmUpdatesNotPlays() {
        assertTrue(player.start())
        assertFalse("already ringing", player.start())
        assertEquals(1, ringer.starts)
        player.stop()
        assertEquals(1, ringer.stops)
        assertTrue("can ring again after a stop", player.start())
        assertEquals(2, ringer.starts)
    }

    @Test fun alarmAutoStopsAfter5Minutes() {
        player.start()
        scope.advanceTimeBy(5 * 60_000L - 1); scope.runCurrent()
        assertTrue(player.ringing); assertEquals(0, autoStops)
        scope.advanceTimeBy(2); scope.runCurrent()
        assertFalse(player.ringing)
        assertEquals(1, ringer.stops)
        assertEquals(1, autoStops)
    }

    @Test fun stoppingEarlyCancelsTheTimeout() {
        player.start(); player.stop()
        scope.advanceTimeBy(10 * 60_000L); scope.runCurrent()
        assertEquals(0, autoStops)
        assertEquals(1, ringer.stops)
    }

    @Test fun secondStartDoesNotExtendTheTimeout() {
        player.start()
        scope.advanceTimeBy(4 * 60_000L); scope.runCurrent()
        player.start()
        scope.advanceTimeBy(60_001L); scope.runCurrent()
        assertEquals(1, autoStops)
    }
}
