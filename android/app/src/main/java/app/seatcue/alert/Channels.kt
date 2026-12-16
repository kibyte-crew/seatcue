package app.seatcue.alert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Notification channels; created at app start (re-creating one is a no-op). Task 10 adds the alarm and match channels. */
object Channels {
    const val WATCHING = "watching"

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
    }
}
