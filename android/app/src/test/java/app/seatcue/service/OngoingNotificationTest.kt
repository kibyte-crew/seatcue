package app.seatcue.service

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.alert.Channels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

private val IST = ZoneId.of("Asia/Kolkata")
private val AT_14_05 = LocalDateTime.of(2026, 12, 16, 14, 5).atZone(IST).toInstant().toEpochMilli()

private val Notification.titleText get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
private val Notification.bodyText get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OngoingNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun build(count: Int?, failing: Int = 0, lastCheck: Long? = AT_14_05, stopped: Int = 0) =
        OngoingNotification.build(app, count, failing, lastCheck, IST, stopped)

    @Test fun ongoingNotificationText() {
        build(count = 3).let {
            assertEquals("Watching 3 alerts", it.titleText)
            assertEquals("Last check 14:05", it.bodyText)
        }
        assertEquals("Watching 1 alert", build(count = 1).titleText)
        assertEquals("Watching 3 alerts \u00b7 1 failing", build(count = 3, failing = 1).titleText)
        assertEquals("Watching 2 alerts \u00b7 2 failing", build(count = 2, failing = 2).titleText)
        build(count = 2, lastCheck = null).let {
            assertEquals("Watching 2 alerts", it.titleText)
            assertEquals("Starting\u2026", it.bodyText)
        }
        assertEquals("a restarted service does not know the count yet", "Watching alerts", build(count = null, lastCheck = null).titleText)
    }

    @Test fun notificationShowsStoppedAndFailing() {
        assertEquals("Watching 4 alerts \u00b7 1 failing \u00b7 2 stopped", build(count = 4, failing = 1, stopped = 2).titleText)
        assertEquals("Watching 2 alerts \u00b7 1 stopped", build(count = 2, stopped = 1).titleText)
        assertEquals("Watching 1 alert \u00b7 1 failing", build(count = 1, failing = 1).titleText)
        assertEquals("Watching 3 alerts", build(count = 3).titleText)
    }

    @Test fun ongoingNotificationIsQuietPersistentAndOpensTheApp() {
        val n = build(count = 1)
        assertEquals(Channels.WATCHING, n.channelId)
        assertTrue("flagged ongoing", n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val opens = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, opens.component!!.className)
    }

    @Test fun watchingChannelIsLowImportanceAndSilent() {
        // SeatCueApp.onCreate has already created it
        val channel = app.getSystemService(NotificationManager::class.java).getNotificationChannel(Channels.WATCHING)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertNull("no sound", channel.sound)
        assertEquals(false, channel.shouldVibrate())
    }
}
