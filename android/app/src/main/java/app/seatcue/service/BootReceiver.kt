package app.seatcue.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot or an app update (which stops the service) the watch resumes without the app being opened. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        ServiceController.syncInBackground(context, goAsync())
    }
}
