package app.seatcue.service

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.quietSpec
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

/**
 * The service end to end on its in-place scope ([TestApp]): real loop, engine and database, no network (the alerts have no
 * theatres) and no waiting (the loop's wait is a suspended coroutine that nothing resumes).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class WatchServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val repo get() = app.appGraph.repository
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun start(count: Int?, startId: Int = 1) =
        Robolectric.buildService(WatchService::class.java, Intent(app, WatchService::class.java).apply { count?.let { putExtra(ServiceController.EXTRA_ACTIVE_COUNT, it) } })
            .create().startCommand(0, startId)

    private val Notification.titleText get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.bodyText get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test fun watchesWhileAlertsAreActive() {
        runBlocking { repo.create(quietSpec()) }
        val controller = start(count = 1)
        val shadow = shadowOf(controller.get())
        val n = shadow.lastForegroundNotification
        assertNotNull("in the foreground at once", n)
        assertEquals("Watching 1 alert", n.titleText)
        assertTrue("after the first pass it knows when it last looked", Regex("Last check \\d\\d:\\d\\d").matches(n.bodyText))
        assertFalse("keeps running", shadow.isStoppedBySelf)
        assertNotNull("Stage 1 only: the alarm is armed for Doze", alarms.peekNextScheduledAlarm())
        assertFalse("and the wake lock is let go between passes", ShadowPowerManager.getLatestWakeLock()!!.isHeld)
        controller.destroy()
        assertNull("destroying the service cancels its alarm", alarms.peekNextScheduledAlarm())
    }

    @Test fun aPokeMakesTheLoopLookAgainAtOnce() {
        runBlocking { repo.create(quietSpec()) }
        val controller = start(count = 1)
        runBlocking { repo.create(quietSpec()) }   // the user added an alert; the UI syncs, which restarts the service
        controller.startCommand(0, 2)
        assertEquals("Watching 2 alerts", shadowOf(controller.get()).lastForegroundNotification.titleText)
        controller.destroy()
    }

    @Test fun deadDriverRestartsOnStart() {
        runBlocking { repo.create(quietSpec()) }
        val controller = start(count = 1)
        // The driver coroutine dies (cancelled here; any escaped Error would do the same). The service is still "running".
        app.appGraph.appScope.coroutineContext[Job]!!.children.forEach { it.cancel() }
        runBlocking { repo.create(quietSpec()) }
        controller.startCommand(0, 2)   // what the alarm watchdog, the UI or boot does
        assertEquals("a new driver looked again, not just poked the dead one", "Watching 2 alerts", shadowOf(controller.get()).lastForegroundNotification.titleText)
        controller.destroy()
    }

    @Test fun stopsItselfWhenNoAlertIsActive() {
        val controller = start(count = 1)
        val shadow = shadowOf(controller.get())
        assertTrue(shadow.isStoppedBySelf)
        assertEquals("stops by the start id it has seen, so a newer start is not cut off", 1, shadow.stopSelfId)
        assertFalse(ShadowPowerManager.getLatestWakeLock()?.isHeld ?: false)
        assertNull(alarms.peekNextScheduledAlarm())
        controller.destroy()
    }

    @Test fun stopsInsteadOfCrashingWhenAndroidRefusesForeground() {
        runBlocking { repo.create(quietSpec()) }
        val controller = Robolectric.buildService(WatchService::class.java, Intent(app, WatchService::class.java)).create()
        shadowOf(controller.get()).setThrowInStartForeground(IllegalStateException("ForegroundServiceStartNotAllowedException"))
        controller.startCommand(0, 3)
        val shadow = shadowOf(controller.get())
        assertTrue(shadow.isStoppedBySelf)
        assertEquals(3, shadow.stopSelfId)
        assertNull("no loop was started", alarms.peekNextScheduledAlarm())
        controller.destroy()
    }

    @Test fun startWithoutCountStillGoesForeground() {
        runBlocking { repo.create(quietSpec()) }
        val controller = start(count = null)   // the system restarting a sticky service sends no intent extras
        assertEquals("Watching 1 alert", shadowOf(controller.get()).lastForegroundNotification.titleText)
        controller.destroy()
    }
}
