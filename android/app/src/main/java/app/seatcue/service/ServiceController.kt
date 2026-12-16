package app.seatcue.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import app.seatcue.TAG
import app.seatcue.appGraph
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Keeps the foreground watch service in step with the alerts: running while at least one alert is active (not paused, ended
 * or deleted), stopped otherwise. Whoever changes the alerts, or finds itself in a context that may start a foreground
 * service (the app in the foreground, boot, an exact alarm), calls [sync].
 */
object ServiceController {
    /** How many alerts were active when the service was started, so its notification can say so before the first pass. */
    const val EXTRA_ACTIVE_COUNT = "activeCount"

    fun sync(context: Context, activeAlertCount: Int) {
        val intent = Intent(context, WatchService::class.java)
        if (activeAlertCount <= 0) {
            context.stopService(intent)
            return
        }
        try {
            ContextCompat.startForegroundService(context, intent.putExtra(EXTRA_ACTIVE_COUNT, activeAlertCount))
        } catch (e: IllegalStateException) {
            // Android 12+: ForegroundServiceStartNotAllowedException when the app may not start one right now. The next
            // foreground visit, boot or alarm tries again; crashing a receiver over it would not help.
            Log.e(TAG, "Not allowed to start the watch service from here", e)
        }
    }

    /** [sync] with the active alert count read from the database. */
    suspend fun syncFromStore(context: Context) {
        sync(context, context.appGraph.repository.activeAlerts().size)
    }

    /**
     * [syncFromStore] off the main thread, for callers that cannot suspend. A broadcast receiver passes its `goAsync()` result as
     * [pending] so the process stays alive until the sync is done. Failures are logged, never thrown into the caller.
     */
    fun syncInBackground(context: Context, pending: BroadcastReceiver.PendingResult? = null) {
        val app = context.applicationContext
        app.appGraph.appScope.launch {
            try {
                syncFromStore(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not read the alerts to sync the watch service", e)
            } finally {
                pending?.finish()
            }
        }
    }
}
