package app.seatcue

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.seatcue.core.bms.BmsHttp
import app.seatcue.core.bms.LookupApi
import app.seatcue.core.bms.RequestQueue
import app.seatcue.core.bms.seatLayoutApi
import app.seatcue.core.bms.venueShowsApi
import app.seatcue.core.watch.WatchEngine
import app.seatcue.data.AlertRepository
import app.seatcue.data.Db
import app.seatcue.data.Intervals
import app.seatcue.data.Prefs
import app.seatcue.service.EventSink
import app.seatcue.service.RepositoryAlertStore
import app.seatcue.service.WatchLoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import java.time.Clock

internal const val TAG = "SeatCue"

/** The app's singletons, wired by hand (no DI library). One per process, owned by [SeatCueApp]. */
class AppGraph(
    context: Context,
    /** Outlives every activity and service: the watch loop and the receivers' background work run here. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    db: Db = Db.create(context),
) {
    private val app = context.applicationContext

    val repository = AlertRepository(db, log = { Log.w(TAG, it) })

    val prefs = Prefs(
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },   // an unreadable file means defaults, not a crash
            produceFile = { app.preferencesDataStoreFile("settings") },
        ),
    )
    /** The latest intervals; the engine reads them again on every tick, so a change applies from the next poll. */
    val intervals: StateFlow<Intervals> = prefs.intervals.stateIn(appScope, SharingStarted.Eagerly, Intervals())

    // BMS access: one queue paces every request (>= 1 s apart, 403 backoff).
    private val requestQueue = RequestQueue(clock = SystemClock::elapsedRealtime, sleeper = { delay(it) })
    val http = BmsHttp(OkHttpClient(), requestQueue)
    val lookupApi = LookupApi(http, cacheDir = app.cacheDir)

    val clock: Clock = Clock.systemUTC()

    /** Task 10 replaces this with the notifier; until then events only show up in logcat. */
    private val sink = EventSink { alert, events ->
        Log.i(TAG, "alert ${alert.id}: ${events.joinToString { it::class.java.simpleName }}")
    }

    private val engine = WatchEngine(
        // The engine never sleeps out a 403 backoff inside a pass (that would hold up the other endpoint's polls); a backed-off
        // endpoint just fails that poll, and the next pass tries again. Lookups and the UI keep waiting.
        venueShowsApi(http, waitForBackoff = false), seatLayoutApi(http, waitForBackoff = false), clock,
        seatBaseMs = { intervals.value.seatMs },
        stage1Ms = { intervals.value.stage1Ms },
        totalWatchedShows = { loop.totalWatchedShows },
    )

    val loop: WatchLoop = WatchLoop(
        RepositoryAlertStore(repository), engine, sink, clock,
        retryAfterMs = { intervals.value.stage1Ms }, log = { Log.w(TAG, it) },
    )
}

internal val Context.appGraph: AppGraph get() = (applicationContext as SeatCueApp).graph
