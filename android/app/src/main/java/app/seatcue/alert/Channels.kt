package app.seatcue.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Notification channels; created at app start (re-creating one is a no-op). */
object Channels {
    const val WATCHING = "watching"
    const val SEAT_ALARM = "seat_alarm"
    const val MATCHES = "matches"
    const val HEALTH = "health"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(WATCHING, "Watching", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while SeatCue is watching your alerts"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(SEAT_ALARM, "Seat alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Rings like an alarm when the seats you want open up"
                // No channel sound or vibration: the ring and the buzz come only from AlarmPlayer, so nothing plays twice.
                setSound(null, null)
                enableVibration(false)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(MATCHES, "Matches", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "More seats in a show you already heard about, and newly listed shows"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(HEALTH, "Problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "An alert that keeps failing or has stopped watching"
            },
        )
    }
}
