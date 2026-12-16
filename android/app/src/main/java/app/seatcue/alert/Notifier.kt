package app.seatcue.alert

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.seatcue.MainActivity
import app.seatcue.R
import app.seatcue.TAG
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import kotlin.coroutines.cancellation.CancellationException

/**
 * Turns watch events into phone notifications: the first seat match of a show becomes the alarm (full-screen notification plus
 * [AlarmService] ringing), everything else a normal notification. Delivery problems (no POST_NOTIFICATIONS permission, a blocked
 * channel, the system refusing the service) are logged and never thrown, so the watch loop's retry stays reserved for bugs.
 */
class Notifier(
    private val context: Context,
    private val post: (tag: String?, id: Int, Notification) -> Unit = { tag, id, n ->
        context.getSystemService(NotificationManager::class.java).notify(tag, id, n)
    },
    private val log: (String) -> Unit = { Log.w(TAG, it) },
) {
    /** The alarm currently shown or last shown; the auto-stop re-posts it quietly. */
    @Volatile var lastAlarm: AlarmContent? = null
        private set

    fun dispatch(event: WatchEvent, alert: StoredAlert) {
        val message = Messages.of(event, alert) ?: return
        try {
            when (message.kind) {
                MessageKind.ALARM -> alarm(event as WatchEvent.SeatsFound, alert, message)
                MessageKind.FOLLOW_UP -> {
                    val e = event as WatchEvent.SeatsFound
                    post("match:${alert.id}:${e.show.venueCode}:${e.show.sessionId}", 0, matchNotification(Channels.MATCHES, alert, message))
                }
                MessageKind.LISTED -> post("listed:${alert.id}", 0, matchNotification(Channels.MATCHES, alert, message))
                MessageKind.FAILING -> post("failing:${alert.id}:${(event as WatchEvent.Failing).part}", 0, matchNotification(Channels.HEALTH, alert, message))
                MessageKind.STOPPED -> post("stopped:${alert.id}:${(event as WatchEvent.Stopped).part}", 0, matchNotification(Channels.HEALTH, alert, message))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Could not show the ${message.kind} notification of alert ${alert.id} (${e.javaClass.simpleName}: ${e.message})")
        }
    }

    private fun alarm(event: WatchEvent.SeatsFound, alert: StoredAlert, message: Message) {
        val content = AlarmContent.of(event, alert, message)
        lastAlarm = content
        try {
            post(null, ALARM_ID, alarmNotification(context, content, silent = false))
        } catch (e: Exception) {
            log("Could not post the alarm notification of alert ${alert.id} (${e.javaClass.simpleName}: ${e.message}); ringing anyway")
        }
        // The ring does not depend on the notification: without notification permission the sound still plays.
        try {
            ContextCompat.startForegroundService(context, content.putInto(Intent(context, AlarmService::class.java)))
        } catch (e: Exception) {
            log("Could not start the alarm service (${e.javaClass.simpleName}: ${e.message}); the notification is all there is")
        }
    }

    /** After the auto-stop: the same alarm notification, still there but without sound and without taking over the screen. */
    fun repostSilently() {
        val content = lastAlarm ?: return
        try {
            post(null, ALARM_ID, alarmNotification(context, content, silent = true))
        } catch (e: Exception) {
            log("Could not re-post the alarm notification (${e.javaClass.simpleName}: ${e.message})")
        }
    }

    private fun matchNotification(channel: String, alert: StoredAlert, message: Message): Notification {
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
            .setAutoCancel(true)
            .setCategory(if (channel == Channels.HEALTH) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_EVENT)
            .setContentIntent(openMatch(context, alert.id))
        message.url?.let { builder.addAction(0, "Book", openBooking(context, it)) }
        return builder.build()
    }

    companion object {
        /** One alarm notification: a second alarm while one rings just replaces its text. */
        const val ALARM_ID = 2
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun matchUri(alertId: Long): Uri = Uri.parse("seatcue://match/$alertId")

        fun openMatch(context: Context, alertId: Long): PendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setData(matchUri(alertId)).putExtra(MainActivity.EXTRA_ALERT_ID, alertId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            FLAGS,
        )

        private fun openBooking(context: Context, url: String): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS,
        )

        /** [silent]: the quiet version shown after the ring timed out (or an update of one that is ringing). */
        fun alarmNotification(context: Context, content: AlarmContent, silent: Boolean): Notification {
            val screen = PendingIntent.getActivity(
                context, 0, content.putInto(Intent(context, AlarmActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                FLAGS,
            )
            val stop = PendingIntent.getService(
                context, 0, Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_STOP), FLAGS,
            )
            return NotificationCompat.Builder(context, Channels.SEAT_ALARM)
                .setSmallIcon(R.drawable.ic_stat_watch)
                .setContentTitle(content.title)
                .setContentText(content.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(openMatch(context, content.alertId))
                .addAction(0, "Book", openBooking(context, content.bookingUrl))
                .addAction(0, "Stop", stop)
                .apply {
                    if (silent) setSilent(true).setOnlyAlertOnce(true)
                    else setFullScreenIntent(screen, true)   // 34+: only honoured while the user allows full-screen intents; else it is a heads-up
                }
                .build()
        }
    }
}
