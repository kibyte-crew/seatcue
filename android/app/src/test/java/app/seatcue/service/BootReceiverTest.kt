package app.seatcue.service

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.quietSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs the receivers for real: [TestApp] makes their background work finish before `onReceive` returns. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class BootReceiverTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val repo get() = app.appGraph.repository

    private fun receive(receiver: BroadcastReceiver, action: String) = receiver.onReceive(app, Intent(action))
    private fun assertServiceStarted() {
        val started = shadowOf(app).nextStartedService
        assertNotNull("the watch service is started", started)
        assertEquals(WatchService::class.java.name, started.component!!.className)
    }

    @Test fun bootStartsServiceWhenAlertsExist() {
        runBlocking { repo.create(quietSpec()) }
        receive(BootReceiver(), Intent.ACTION_BOOT_COMPLETED)
        assertServiceStarted()
    }

    @Test fun bootDoesNothingWithoutAlerts() {
        receive(BootReceiver(), Intent.ACTION_BOOT_COMPLETED)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun bootDoesNothingWhenEveryAlertIsPausedOrEnded() {
        runBlocking {
            repo.setPaused(repo.create(quietSpec()), true)
            repo.markEnded(repo.create(quietSpec()), 1L)
        }
        receive(BootReceiver(), Intent.ACTION_BOOT_COMPLETED)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun packageReplacedStartsService() {
        runBlocking { repo.create(quietSpec()) }
        receive(BootReceiver(), Intent.ACTION_MY_PACKAGE_REPLACED)
        assertServiceStarted()
    }

    @Test fun otherBroadcastsAreIgnored() {
        runBlocking { repo.create(quietSpec()) }
        receive(BootReceiver(), Intent.ACTION_TIME_CHANGED)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun alarmStartsServiceWhenAlertsExist() {
        runBlocking { repo.create(quietSpec()) }
        AlarmReceiver().onReceive(app, Intent(app, AlarmReceiver::class.java))
        assertServiceStarted()
    }

    @Test fun alarmDoesNothingWithoutAlerts() {
        AlarmReceiver().onReceive(app, Intent(app, AlarmReceiver::class.java))
        assertNull(shadowOf(app).nextStartedService)
    }
}
