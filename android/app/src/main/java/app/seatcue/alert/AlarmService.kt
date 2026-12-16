package app.seatcue.alert

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import app.seatcue.TAG
import app.seatcue.appGraph

/**
 * Keeps the process alive and promoted while the alarm rings, and starts the sound. Its own foreground service rather than
 * the watch service: the watch service stops itself as soon as no alert is active (an alarm can be the last thing an alert does),
 * and the ring has to outlive that. Type `specialUse`, like the watch service, so no extra permission class is needed.
 */
class AlarmService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            dismiss(this)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_AUTO_STOP) {
            // The ring timed out. Detach first: stopping a foreground service would take its notification with it, and the
            // quiet re-post below has to survive. Same notification id, so it replaces the loud one.
            appGraph.alarmPlayer.stop()
            stopForeground(STOP_FOREGROUND_DETACH)
            appGraph.notifier.repostSilently()
            stopSelf()
            return START_NOT_STICKY
        }
        val content = AlarmContent.from(intent)
        if (content == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            // Same id as the notification Notifier posted, so this is the one notification (a second alarm updates its text).
            ServiceCompat.startForeground(this, Notifier.ALARM_ID, Notifier.alarmNotification(this, content, fullScreen = false, silent = false), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) {
            Log.e(TAG, "AlarmService: cannot go foreground; ringing from the process anyway", e)
        }
        try {
            appGraph.alarmPlayer.start()   // a no-op when it is already ringing
        } catch (e: Exception) {
            Log.e(TAG, "AlarmService: cannot start the ring", e)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        appGraph.alarmPlayer.stop()
        // Keep the notification: after the 5-minute auto-stop it is re-posted quietly and has to stay; a dismiss cancels it itself.
        stopForeground(STOP_FOREGROUND_DETACH)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.seatcue.alarm.STOP"
        const val ACTION_AUTO_STOP = "app.seatcue.alarm.AUTO_STOP"

        /** Stops the sound and vibration, ends the service and removes the alarm notification. */
        fun dismiss(context: Context) {
            context.appGraph.alarmPlayer.stop()
            context.appGraph.notifier.alarmEnded()
            context.stopService(Intent(context, AlarmService::class.java))
            context.getSystemService(NotificationManager::class.java).cancel(Notifier.ALARM_ID)
        }
    }
}
