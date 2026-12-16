package app.seatcue.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.seatcue.MainActivity
import app.seatcue.R
import app.seatcue.alert.Channels
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The notification that keeps the watch service in the foreground: quiet, ongoing (on 14+ the user can still swipe it away; the next pass posts it again), tap opens the app. */
object OngoingNotification {
    const val ID = 1
    private val HH_MM = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * [activeCount] is null when it is not known yet (the system restarted the service). Alerts that need a look are named
     * so that a healthy-looking "Watching 3 alerts" never hides one that has given up.
     */
    fun title(activeCount: Int?, failingCount: Int, stoppedCount: Int = 0): String {
        val watching = when (activeCount) {
            null -> "Watching alerts"
            1 -> "Watching 1 alert"
            else -> "Watching $activeCount alerts"
        }
        return listOfNotNull(
            watching, "$failingCount failing".takeIf { failingCount > 0 }, "$stoppedCount stopped".takeIf { stoppedCount > 0 },
        ).joinToString(" · ")
    }

    fun text(lastCheckAtMs: Long?, zone: ZoneId): String =
        if (lastCheckAtMs == null) "Starting…" else "Last check ${HH_MM.format(Instant.ofEpochMilli(lastCheckAtMs).atZone(zone))}"

    fun build(
        context: Context, activeCount: Int?, failingCount: Int, lastCheckAtMs: Long?, zone: ZoneId = ZoneId.systemDefault(), stoppedCount: Int = 0,
    ): Notification {
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, Channels.WATCHING)
            .setSmallIcon(R.drawable.ic_stat_watch)
            .setContentTitle(title(activeCount, failingCount, stoppedCount))
            .setContentText(text(lastCheckAtMs, zone))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)   // Android 12+ would hold it back 10 s
            .build()
    }
}
