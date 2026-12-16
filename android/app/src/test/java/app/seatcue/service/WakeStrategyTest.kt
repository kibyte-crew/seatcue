package app.seatcue.service

import android.app.AlarmManager
import android.app.Application
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowPowerManager

private const val NOW = 1_800_000_000_000L
private const val MIN = 60_000L

@Suppress("DEPRECATION")   // ScheduledAlarm.operation is only exposed as a field
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WakeStrategyTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val wake = WakeStrategy(app, nowMs = { NOW })

    // Robolectric's AlarmManager starts out without exact-alarm permission; the app has it (USE_EXACT_ALARM).
    @Before fun grantExactAlarms() = ShadowAlarmManager.setCanScheduleExactAlarms(true)
    @After fun resetExactAlarms() = ShadowAlarmManager.setCanScheduleExactAlarms(false)

    private fun result(seatWatching: Boolean, nextWake: Long = NOW + MIN, active: Int = 1) = LoopResult(active, nextWake, seatWatching, 0, NOW)
    private fun lock(): PowerManager.WakeLock? = ShadowPowerManager.getLatestWakeLock()

    @Test fun wakeLockHeldWhileSeatWatching() {
        wake.passStarted()
        assertTrue("held for the pass", lock()!!.isHeld)
        assertEquals("SeatCue:watch", shadowOf(lock()).tag)

        wake.passFinished(result(seatWatching = true))
        assertTrue("and kept across the wait between passes", lock()!!.isHeld)
        assertFalse("one lock is re-acquired, not stacked", shadowOf(lock()).isReferenceCounted)
    }

    @Test fun alarmScheduledWhenOnlyStage1() {
        wake.passStarted()
        wake.passFinished(result(seatWatching = false, nextWake = NOW + 5 * MIN))
        assertFalse("released between passes", lock()!!.isHeld)
        val alarm = alarms.peekNextScheduledAlarm()
        assertNotNull("an alarm brings the service back out of Doze", alarm)
        alarm!!
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
        assertEquals(NOW + 5 * MIN, alarm.triggerAtMs)
        assertTrue("it must fire in Doze", alarm.isAllowWhileIdle)
        assertEquals("exact", 0L, alarm.windowLengthMs)
        assertEquals(AlarmReceiver::class.java.name, shadowOf(alarm.operation).savedIntent.component!!.className)
    }

    @Test fun alarmFallsBackToInexactWhenExactIsNotAllowed() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(exactAlarmsAllowed(app))
        wake.passFinished(result(seatWatching = false, nextWake = NOW + 5 * MIN))
        val alarm = alarms.peekNextScheduledAlarm()!!
        assertEquals("still scheduled", NOW + 5 * MIN, alarm.triggerAtMs)
        assertTrue("as an inexact alarm that still runs in Doze", alarm.isAllowWhileIdle)
        assertTrue("inexact", alarm.windowLengthMs != 0L)
    }

    @Test fun exactAlarmsAllowedByDefault() = assertTrue(exactAlarmsAllowed(app))

    @Test fun alarmNeverFurtherOutThanTheDriversCap() {
        wake.passFinished(result(seatWatching = false, nextWake = Long.MAX_VALUE))
        assertEquals(NOW + WatchDriver.MAX_WAIT_MS, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
    }

    @Test fun seatModeArmsWatchdogAlarm() {
        wake.passStarted()
        wake.passFinished(result(seatWatching = true, nextWake = NOW + MIN))
        val alarm = alarms.peekNextScheduledAlarm()
        assertNotNull("a watchdog even though the lock is the normal wake path", alarm)
        assertEquals("a minute after the driver is due to wake, so it only fires if the driver died", NOW + MIN + 60_000, alarm!!.triggerAtMs)
        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(0L, alarm.windowLengthMs)
        assertTrue(lock()!!.isHeld)

        // Re-armed by every pass: the earlier one is replaced, not stacked.
        wake.passFinished(result(seatWatching = true, nextWake = NOW + 2 * MIN))
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(NOW + 2 * MIN + 60_000, alarms.peekNextScheduledAlarm()!!.triggerAtMs)

        // Never further out than the driver's own cap (it passes at least that often), and nothing scheduled: no alarm.
        wake.passFinished(result(seatWatching = true, nextWake = NOW + 3 * WatchDriver.MAX_WAIT_MS))
        assertEquals(NOW + WatchDriver.MAX_WAIT_MS + 60_000, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        wake.passFinished(result(seatWatching = true, nextWake = Long.MAX_VALUE))
        assertNull(alarms.peekNextScheduledAlarm())
        assertTrue(lock()!!.isHeld)
    }

    @Test fun switchingFromStage1ToSeatWatchingMovesTheAlarmToTheWatchdog() {
        wake.passFinished(result(seatWatching = false, nextWake = NOW + 5 * MIN))
        wake.passFinished(result(seatWatching = true, nextWake = NOW + MIN))
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(NOW + MIN + 60_000, alarms.peekNextScheduledAlarm()!!.triggerAtMs)
        assertTrue(lock()!!.isHeld)
    }

    @Test fun nothingHeldOrScheduledWhenNoAlertIsActive() {
        wake.passStarted()
        wake.passFinished(result(seatWatching = false, nextWake = NOW + 5 * MIN))
        wake.passFinished(result(seatWatching = false, nextWake = Long.MAX_VALUE, active = 0))
        assertFalse(lock()!!.isHeld)
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test fun closeReleasesLockAndCancelsAlarm() {
        wake.passStarted()
        wake.passFinished(result(seatWatching = false, nextWake = NOW + 5 * MIN))
        wake.passStarted()
        wake.close()
        assertFalse(lock()!!.isHeld)
        assertNull(alarms.peekNextScheduledAlarm())
    }
}
