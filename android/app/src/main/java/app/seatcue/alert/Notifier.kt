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
import app.seatcue.appGraph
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
    private val startService: (Intent) -> Unit = { ContextCompat.startForegroundService(context, it) },
    /** In-process fallback when the system refuses the foreground service: the process is alive, so ring from here. */
    private val ring: () -> Unit = { context.appGraph.alarmPlayer.start() },
) {
    /** True from the first alarm's notification until the alarm ends (dismiss or auto-stop): later alarms only update it. */
    @Volatile private var alarmShown = false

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
        val first = !alarmShown
        alarmShown = true
        try {
            post(null, ALARM_ID, alarmNotification(context, content, fullScreen = first, silent = false))
        } catch (e: Exception) {
            log("Could not post the alarm notification of alert ${alert.id} (${e.javaClass.simpleName}: ${e.message}); ringing anyway")
        }
        // The ring does not depend on the notification: without notification permission the sound still plays.
        try {
            startService(content.putInto(Intent(context, AlarmService::class.java)))
        } catch (e: Exception) {
            log("Could not start the alarm service (${e.javaClass.simpleName}: ${e.message}); ringing from the app process")
            try {
                ring()
            } catch (e2: Exception) {
                log("Could not ring either (${e2.javaClass.simpleName}: ${e2.message}); the notification is all there is")
            }
        }
    }

    /** The alarm is over (dismissed or timed out): the next one is a new alarm with its own full-screen launch. */
    fun alarmEnded() { alarmShown = false }

    /** After the auto-stop: the same alarm notification, still there but without sound and without taking over the screen. */
    fun repostSilently() {
        val content = lastAlarm ?: return
        alarmEnded()
        try {
            post(null, ALARM_ID, alarmNotification(context, content, fullScreen = false, silent = true))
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
        message.url?.let { builder.addAction(0, "Book", bookingPendingIntent(context, it)) }
        return builder.build()
    }

    companion object {
        /** One alarm notification: a second alarm while one rings just replaces its text. */
        const val ALARM_ID = 2
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun matchUri(alertId: Long): Uri = Uri.parse("seatcue://match/$alertId")

        /**
         * [fromAlarm] marks the alarm notification's own tap (the only one that ends the ringing). It gets its own request code:
         * PendingIntents ignore extras when matching, so it would otherwise share, and overwrite, the follow-up's.
         */
        fun openMatch(context: Context, alertId: Long, fromAlarm: Boolean = false): PendingIntent = PendingIntent.getActivity(
            context, if (fromAlarm) 1 else 0,
            Intent(context, MainActivity::class.java).setData(matchUri(alertId)).putExtra(MainActivity.EXTRA_ALERT_ID, alertId)
                .putExtra(MainActivity.EXTRA_FROM_ALARM, fromAlarm)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            FLAGS,
        )

        private fun bookingPendingIntent(context: Context, url: String): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS,
        )

        /**
         * Always only-alert-once, so every re-post (the service's promotion, a second alarm's text) is an update, not a new alert.
         * [fullScreen] only on the first post of an alarm; [silent] is the quiet version left behind after the ring timed out.
         */
        fun alarmNotification(context: Context, content: AlarmContent, fullScreen: Boolean, silent: Boolean): Notification {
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
                .setContentIntent(openMatch(context, content.alertId, fromAlarm = true))
                .setOnlyAlertOnce(true)
                .addAction(0, "Book", bookingPendingIntent(context, content.bookingUrl))
                .addAction(0, "Stop", stop)
                .apply {
                    if (silent) setSilent(true)
                    if (fullScreen) setFullScreenIntent(screen, true)   // 34+: only honoured while the user allows full-screen intents; else it is a heads-up
                }
                .build()
        }
    }
}
