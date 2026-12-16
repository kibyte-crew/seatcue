package app.seatcue.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import app.seatcue.TAG
import app.seatcue.appGraph
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * The foreground service that does the watching (FGS type `specialUse`): one [WatchDriver] loop on the app scope, run for as
 * long as the service lives. [ServiceController] starts it (also to nudge a running one, which then looks again at once) and
 * the loop stops it when no alert is active.
 */
class WatchService : Service() {
    private lateinit var wake: WakeStrategy
    private val pokes = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    @Volatile private var lastStartId = 0
    @Volatile private var passStartId = 0
    @Volatile private var startCount: Int? = null
    @Volatile private var lastResult: LoopResult? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wake = WakeStrategy(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        intent?.getIntExtra(ServiceController.EXTRA_ACTIVE_COUNT, -1)?.takeIf { it >= 0 }?.let { startCount = it }
        try {
            goForeground()   // startForegroundService() requires this within a few seconds, on every start
        } catch (e: Exception) {
            // Android 12+ refuses it (ForegroundServiceStartNotAllowedException) when the system started us from a context
            // that is not allowed, e.g. restarting a killed service in the background. Stop cleanly rather than crash; the
            // next foreground visit, boot or alarm starts the watch again.
            Log.e(TAG, "WatchService: cannot go foreground, stopping", e)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        wake.passStarted()   // from now until the first pass takes over, e.g. after an alarm woke the phone
        if (job?.isActive != true) job = appGraph.appScope.launch { drive() } else pokes.trySend(Unit)   // a dead driver is replaced
        return START_STICKY   // if the system kills the process it brings the service back
    }

    override fun onDestroy() {
        job?.cancel()
        pokes.close()
        wake.close()
        super.onDestroy()
    }

    private suspend fun drive() {
        val graph = appGraph
        WatchDriver(
            runOnce = graph.loop::runOnce,
            now = graph.clock::millis,
            pokes = pokes,
            onPassStart = { safely("pass start") { passStartId = lastStartId; wake.passStarted() } },
            onPassEnd = { safely("pass end") { passEnded(it) } },
            log = { Log.w(TAG, it) },
        ).run()
    }

    private fun passEnded(result: LoopResult) {
        lastResult = result
        if (result.activeCount == 0) {
            wake.close()
            // By the id seen when the pass began: a start command that arrived since makes this a no-op, and the service
            // then carries on (that start poked the driver, so the next pass is already due). No stopForeground first, for
            // the same reason; a stopped service takes its notification with it.
            stopSelf(passStartId)
            return
        }
        wake.passFinished(result)
        goForeground()   // also refreshes the notification
    }

    private fun goForeground() {
        val last = lastResult
        val notification = OngoingNotification.build(
            this, last?.activeCount?.takeIf { it > 0 } ?: startCount, last?.failingCount ?: 0, last?.lastCheckAtMs,
            stoppedCount = last?.stoppedCount ?: 0,
        )
        ServiceCompat.startForeground(this, OngoingNotification.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    /** A failure here must not kill the loop (and with it the watching); report it and go on. */
    private fun safely(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.e(TAG, "WatchService: $what failed", e)
        }
    }
}
