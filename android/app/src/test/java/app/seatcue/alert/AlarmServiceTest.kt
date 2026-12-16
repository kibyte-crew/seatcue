package app.seatcue.alert

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class AlarmServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val content = AlarmContent(7, "Seats are open", "2 seats", "Monsoon Static · 2D", "Sun 13 Dec · 7:30 PM · ALLU", listOf("G10", "G11"), "https://x")

    @Test fun serviceRingsOnStartAndStopsOnStopAction() {
        val controller = Robolectric.buildService(AlarmService::class.java, content.putInto(Intent(app, AlarmService::class.java))).create().startCommand(0, 1)
        assertTrue(app.appGraph.alarmPlayer.ringing)
        assertEquals(Notifier.ALARM_ID, shadowOf(controller.get()).lastForegroundNotificationId)

        controller.get().onStartCommand(Intent(app, AlarmService::class.java).setAction(AlarmService.ACTION_STOP), 0, 2)
        assertFalse(app.appGraph.alarmPlayer.ringing)
        assertTrue(shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
    }
}
