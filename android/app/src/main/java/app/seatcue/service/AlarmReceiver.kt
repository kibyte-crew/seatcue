package app.seatcue.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The exact alarm [WakeStrategy] arms while only Stage 1 is running: it fires in Doze, when the service's own timer may not,
 * and it restarts the service if the system has killed it. An exact alarm is one of the contexts that may start a foreground service.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ServiceController.syncInBackground(context, goAsync())
    }
}
