package app.seatcue.service

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServiceControllerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun syncStartsWhenActive() {
        ServiceController.sync(app, 2)
        val started = shadowOf(app).nextStartedService
        assertNotNull("the watch service is started", started)
        assertEquals(WatchService::class.java.name, started.component!!.className)
        assertEquals("the notification can name the alerts before the first pass", 2, started.getIntExtra(ServiceController.EXTRA_ACTIVE_COUNT, -1))
        assertNull(shadowOf(app).nextStoppedService)
    }

    @Test fun syncStopsWhenNone() {
        ServiceController.sync(app, 0)
        val stopped = shadowOf(app).nextStoppedService
        assertNotNull("the watch service is stopped", stopped)
        assertEquals(WatchService::class.java.name, stopped.component!!.className)
        assertNull("and nothing is started", shadowOf(app).nextStartedService)
    }

    @Test fun syncSurvivesAForbiddenBackgroundStart() {
        // Android 12+ throws ForegroundServiceStartNotAllowedException (an IllegalStateException) when the app is not allowed to
        // start a foreground service right now; a receiver or activity callback must not crash because of it.
        val refusing = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): android.content.ComponentName? = throw IllegalStateException("not allowed")
        }
        ServiceController.sync(refusing, 1)
    }
}
