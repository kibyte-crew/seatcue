package app.seatcue.service

import android.app.Application
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.alert.AlarmContent
import app.seatcue.alert.AlarmService
import app.seatcue.quietSpec
import app.seatcue.appGraph
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.seatcue.testutil.SeatCueTestRunner

/**
 * Both foreground services are declared `specialUse` in the manifest. FOREGROUND_SERVICE_TYPE_SPECIAL_USE only exists from API 34 (minSdk is 30), so
 * below it the services pass no type instead of a constant the running platform does not know (lint InlinedApi); on 30 and 33 they still go foreground.
 */
@RunWith(SeatCueTestRunner::class)
@Config(application = TestApp::class)
class ForegroundTypeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val content = AlarmContent(7, "Seats are open", "2 seats", "Monsoon Static", 0L, "ALLU", "Screen 1", "2D", listOf("G10", "G11"), "https://x")

    private fun watchServiceType(): Int {
        runBlocking { app.appGraph.repository.create(quietSpec()) }
        val c = Robolectric.buildService(WatchService::class.java, Intent(app, WatchService::class.java).putExtra(ServiceController.EXTRA_ACTIVE_COUNT, 1)).create().startCommand(0, 1)
        assertNotNull("in the foreground", shadowOf(c.get()).lastForegroundNotification)
        return c.get().foregroundServiceType
    }

    private fun alarmServiceType(): Int {
        val c = Robolectric.buildService(AlarmService::class.java, content.putInto(Intent(app, AlarmService::class.java))).create().startCommand(0, 1)
        assertNotNull("in the foreground", shadowOf(c.get()).lastForegroundNotification)
        return c.get().foregroundServiceType
    }

    @Test @Config(sdk = [30]) fun on30NoNewerTypeIsPassed() {
        assertEquals(0, watchServiceType())
        assertEquals(0, alarmServiceType())
    }

    @Test @Config(sdk = [33]) fun on33NoNewerTypeIsPassed() {
        assertEquals(0, watchServiceType())
        assertEquals(0, alarmServiceType())
    }

    @Test @Config(sdk = [34]) fun on34SpecialUseIsDeclared() {
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, watchServiceType())
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, alarmServiceType())
    }
}
