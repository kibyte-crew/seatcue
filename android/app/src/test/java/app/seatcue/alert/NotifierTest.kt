package app.seatcue.alert

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.core.match.RowZone
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.NtfyConfig
import app.seatcue.service.EventSink
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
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
import java.time.LocalDateTime

private val Notification.titleText get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
private val Notification.bodyText get() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotifierTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val shadow = shadowOf(manager)
    private val notifier = Notifier(app)

    private fun posted(): List<Notification> = shadow.allNotifications
    private fun seatsFound(first: Boolean, seats: List<String> = listOf("G10", "G11"), zone: RowZone = RowZone.MIDDLE) =
        WatchEvent.SeatsFound(7, show(), seats.map { seat(it.take(1), it.drop(1).toInt()) }, first, zone)

    @Test fun seatEventUsesFullScreenIntent() {
        notifier.dispatch(seatsFound(first = true), alert())
        val n = posted().single()
        assertEquals(Channels.SEAT_ALARM, n.channelId)
        assertEquals("Seats are open", n.titleText)
        assertEquals("2 seats · middle rows · Sun 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · G10, G11", n.bodyText)
        assertEquals(Notification.CATEGORY_ALARM, n.category)
        assertNotNull(n.fullScreenIntent)
        assertEquals(AlarmActivity::class.java.name, shadowOf(n.fullScreenIntent).savedIntent.component!!.className)
        assertTrue("stays until dismissed", n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.PRIORITY_MAX, n.priority)
        assertEquals(setOf("Book", "Stop"), n.actions.map { it.title.toString() }.toSet())
        val book = shadowOf(n.actions.first { it.title == "Book" }.actionIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, book.action)
        assertEquals("https://in.bookmyshow.com/movies/hyderabad/seat-layout/ET00526528/ALUC/8083/20261213", book.data.toString())
        val open = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, open.component!!.className)
        assertEquals("seatcue://match/7", open.data.toString())
    }

    @Test fun alarmStartsTheAlarmService() {
        notifier.dispatch(seatsFound(first = true), alert())
        val started = shadowOf(app).nextStartedService
        assertEquals(AlarmService::class.java.name, started.component!!.className)
    }

    @Test fun followUpIsNormalNotification() {
        notifier.dispatch(seatsFound(first = false, seats = listOf("H1", "H2", "J3", "J4")), alert())
        val n = posted().single()
        assertEquals(Channels.MATCHES, n.channelId)
        assertNull(n.fullScreenIntent)
        assertFalse(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertNull("a follow-up must not ring", shadowOf(app).nextStartedService)
    }

    @Test fun followUpText() {
        notifier.dispatch(seatsFound(first = false, seats = listOf("H1", "H2", "J3", "J4")), alert())
        val n = posted().single()
        assertEquals("4 more seats opened · middle rows H, J", n.titleText)
        assertEquals("Monsoon Static · Sun 13 Dec 7:30 PM · ALLU Cinemas: Kokapet", n.bodyText)
    }

    @Test fun formatEventIsNormalNotification() {
        notifier.dispatch(WatchEvent.ShowsListed(7, listOf(show())), alert())
        val n = posted().single()
        assertEquals(Channels.MATCHES, n.channelId)
        assertNull(n.fullScreenIntent)
        assertEquals("Monsoon Static is listed", n.titleText)
    }

    @Test fun showsListedText() {
        val shows = (1..7).map { show(session = "$it", startsAt = LocalDateTime.of(2026, 12, 13, 19, 30)) }
        assertEquals("1 show · ALLU Cinemas: Kokapet Sun 13 Dec 7:30 PM", Messages.of(WatchEvent.ShowsListed(7, shows.take(1)), alert())!!.body)
        val body = Messages.of(WatchEvent.ShowsListed(7, shows), alert())!!.body
        assertEquals(
            "7 shows · " + List(5) { "ALLU Cinemas: Kokapet Sun 13 Dec 7:30 PM" }.joinToString(", ") + ", …and 2 more",
            body,
        )
    }

    @Test fun failingPostsHealthNotification() {
        notifier.dispatch(WatchEvent.Failing(7, "S1:ALUC:20261213", "HTTP 500"), alert())
        val n = posted().single()
        assertEquals(Channels.HEALTH, n.channelId)
        assertEquals("Monsoon Static: checks failing", n.titleText)
        assertEquals("HTTP 500", n.bodyText)
    }

    @Test fun stoppedPostsHealthNotificationAndEndedNothing() {
        notifier.dispatch(WatchEvent.Stopped(7, "S1:ALUC:20261213", "theatre not found"), alert())
        notifier.dispatch(WatchEvent.Ended(7), alert())
        val n = posted().single()
        assertEquals(Channels.HEALTH, n.channelId)
        assertEquals("Monsoon Static: stopped watching", n.titleText)
        assertEquals("theatre not found", n.bodyText)
    }

    @Test fun alarmChannelHasNoSoundButBypassesDnd() {
        val c = manager.getNotificationChannel(Channels.SEAT_ALARM)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, c.importance)
        assertTrue(c.canBypassDnd())
        assertNull("ring comes only from AlarmPlayer", c.sound)
        assertFalse("buzz comes only from AlarmPlayer", c.shouldVibrate())
        assertEquals(Notification.VISIBILITY_PUBLIC, c.lockscreenVisibility)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, manager.getNotificationChannel(Channels.MATCHES).importance)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, manager.getNotificationChannel(Channels.HEALTH).importance)
    }

    @Test fun firstAlarmFiresFullScreenOnce() {
        val posts = mutableListOf<Notification>()
        val n = Notifier(app, post = { _, _, x -> posts += x }, startService = {})
        n.dispatch(seatsFound(first = true), alert())
        assertNotNull(posts.single().fullScreenIntent)
        assertTrue(posts.single().flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        // the notification the service promotes is an update of that one: no second full-screen launch
        val promoted = Notifier.alarmNotification(app, n.lastAlarm!!, fullScreen = false, silent = false)
        assertNull(promoted.fullScreenIntent)
        assertTrue(promoted.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test fun secondAlarmDoesNotReAlert() {
        val posts = mutableListOf<Notification>()
        val services = mutableListOf<Intent>()
        val n = Notifier(app, post = { _, _, x -> posts += x }, startService = { services += it })
        n.dispatch(seatsFound(first = true), alert())
        n.dispatch(seatsFound(first = true, seats = listOf("H1")), alert())
        assertEquals(2, posts.size)
        assertNull("no new full-screen launch", posts[1].fullScreenIntent)
        assertTrue(posts[1].flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals("1 seat · middle rows · Sun 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · H1", posts[1].bodyText)
        n.alarmEnded()
        n.dispatch(seatsFound(first = true), alert())
        assertNotNull("a new alarm after the last ended fires again", posts[2].fullScreenIntent)
    }

    @Test fun fgsRefusedStillRings() {
        var rang = 0
        val posts = mutableListOf<Notification>()
        val n = Notifier(app, post = { _, _, x -> posts += x }, startService = { throw IllegalStateException("not allowed") }, ring = { rang++ })
        n.dispatch(seatsFound(first = true), alert())
        assertEquals(1, rang)
        assertEquals("the notification stays", 1, posts.size)
    }

    @Test fun deliveryFailureDoesNotThrow() {
        val server = MockWebServer().apply { start(); enqueue(MockResponse(code = 200)) }
        try {
            val failing = Notifier(app, post = { _, _, _ -> throw SecurityException("no POST_NOTIFICATIONS") })
            val sink: EventSink = NotifyingSink(failing, NtfyForwarder(OkHttpClient()), { NtfyConfig(server.url("/").toString().trimEnd('/'), "t") })
            runBlocking { sink.dispatch(alert(), listOf(seatsFound(first = true), WatchEvent.Failing(7, "p", "e"))) }
            assertEquals("ntfy still got the alarm and the failing message", 2, server.requestCount)
        } finally { server.close() }
    }

    @Test fun sinkPostsInOrderAndForwardsToNtfyOnlyWhenEnabled() {
        val server = MockWebServer().apply { start(); enqueue(MockResponse(code = 200)); enqueue(MockResponse(code = 200)) }
        try {
            var config: NtfyConfig? = null
            val sink = NotifyingSink(notifier, NtfyForwarder(OkHttpClient()), { config })
            runBlocking { sink.dispatch(alert(), listOf(seatsFound(first = false), WatchEvent.Ended(7))) }
            assertEquals("ntfyDisabledSendsNothing", 0, server.requestCount)
            assertEquals(1, posted().size)
            config = NtfyConfig(server.url("/").toString().trimEnd('/'), "t")
            runBlocking { sink.dispatch(alert(), listOf(WatchEvent.Ended(7), seatsFound(first = false))) }
            assertEquals("Ended is status only", 1, server.requestCount)
            assertEquals("Book link is the Click header", true, server.takeRequest().headers["Click"]!!.startsWith("https://in.bookmyshow.com/"))
        } finally { server.close() }
    }
}
