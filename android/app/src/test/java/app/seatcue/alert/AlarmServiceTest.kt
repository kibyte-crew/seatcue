package app.seatcue.alert

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.TestApp
import app.seatcue.core.match.RowZone
import app.seatcue.core.watch.WatchEvent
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

    private fun ringingService() = Robolectric.buildService(AlarmService::class.java, content.putInto(Intent(app, AlarmService::class.java))).create().startCommand(0, 1)

    @Test fun autoStopDetachesThenRepostsSilently() {
        val graph = app.appGraph
        graph.notifier.dispatch(
            WatchEvent.SeatsFound(7, show(), listOf(seat("G", 10)), true, RowZone.MIDDLE), alert(),
        )
        val controller = ringingService()
        controller.get().onStartCommand(Intent(app, AlarmService::class.java).setAction(AlarmService.ACTION_AUTO_STOP), 0, 2)
        assertFalse(graph.alarmPlayer.ringing)
        assertTrue("service stopped itself", shadowOf(controller.get()).isStoppedBySelf)
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("still posted", Channels.SEAT_ALARM, n.channelId)
        assertTrue(n.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(null, n.fullScreenIntent)
    }

    @Test fun lowAlarmVolumeRaisedAndRestored() {
        val audio = app.getSystemService(android.media.AudioManager::class.java)
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
        audio.setStreamVolume(android.media.AudioManager.STREAM_ALARM, 1, 0)
        val ringer = SystemRinger(app)
        ringer.start(AlarmStyle.SOUND_ONLY)
        val raised = audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM)
        assertTrue("raised to >= 70% (was 1 of $max, now $raised)", raised * 10 >= max * 7)
        ringer.stop()
        assertEquals(1, audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
        audio.setStreamVolume(android.media.AudioManager.STREAM_ALARM, max, 0)
        ringer.start(AlarmStyle.SOUND_ONLY); ringer.stop()
        assertEquals("a loud setting is left alone", max, audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM))
    }

    @Test fun otherNotificationTapDoesNotStopAlarm() {
        val graph = app.appGraph
        graph.alarmPlayer.start()
        val link = Intent(app, MainActivity::class.java).setData(Notifier.matchUri(7))
        Robolectric.buildActivity(MainActivity::class.java, link).setup()
        assertTrue("a follow-up tap leaves the alarm ringing", graph.alarmPlayer.ringing)
        Robolectric.buildActivity(MainActivity::class.java, Intent(link).putExtra(MainActivity.EXTRA_FROM_ALARM, true)).setup()
        assertFalse("the alarm's own tap stops it", graph.alarmPlayer.ringing)
    }

    private fun volumeAfterStopWith(ringer: SystemRinger): Int {
        val audio = app.getSystemService(android.media.AudioManager::class.java)
        audio.setStreamVolume(android.media.AudioManager.STREAM_ALARM, 1, 0)
        ringer.start(AlarmStyle.SOUND_AND_VIBRATE)
        ringer.stop()   // must not throw
        return audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM)
    }

    @Test fun stopCompletesWhenVibratorThrows() {
        val ringer = SystemRinger(app, cancelVibration = { throw SecurityException("cancelVibrate: no VIBRATE") })
        assertEquals("volume restored", 1, volumeAfterStopWith(ringer))
    }

    @Test fun stopCompletesWhenMediaPlayerThrows() {
        var cancelled = false
        val ringer = SystemRinger(app, cancelVibration = { cancelled = true }, stopPlayer = { throw IllegalStateException("bad state") })
        assertEquals("volume restored", 1, volumeAfterStopWith(ringer))
        assertTrue("vibration still cancelled", cancelled)
    }

    @Test fun vibratePermissionIsDeclared() {
        val info = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions!!.contains(android.Manifest.permission.VIBRATE))
    }

    @Test fun dismissNeverThrows() {
        app.appGraph.alarmPlayer.start()
        AlarmService.dismiss(app)
        assertFalse(app.appGraph.alarmPlayer.ringing)
    }
}
