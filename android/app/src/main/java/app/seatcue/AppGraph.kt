package app.seatcue

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import app.seatcue.alert.AlarmPlayer
import app.seatcue.alert.AlarmService
import app.seatcue.alert.NotifyingSink
import app.seatcue.alert.Notifier
import app.seatcue.alert.NtfyForwarder
import app.seatcue.alert.SystemRinger
import app.seatcue.core.bms.BmsHttp
import app.seatcue.core.bms.LookupApi
import app.seatcue.core.bms.RequestQueue
import app.seatcue.core.bms.SeatLayoutApi
import app.seatcue.core.bms.VenueShowsApi
import app.seatcue.core.bms.seatLayoutApi
import app.seatcue.core.bms.venueShowsApi
import app.seatcue.core.watch.WatchEngine
import app.seatcue.data.AlertRepository
import app.seatcue.data.Db
import app.seatcue.data.Intervals
import app.seatcue.data.Prefs
import app.seatcue.service.EventSink
import app.seatcue.ui.city.CityListHolder
import app.seatcue.service.RepositoryAlertStore
import app.seatcue.service.WatchLoop
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import okhttp3.OkHttpClient
import java.time.Clock

internal const val TAG = "SeatCue"
private const val PREFETCH_PX = 256

/** The app's singletons, wired by hand (no DI library). One per process, owned by [SeatCueApp]. */
class AppGraph(
    context: Context,
    /** Outlives every activity and service: the watch loop and the receivers' background work run here. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    db: Db = Db.create(context),
    /** Where the repository decodes the alerts it observes. */
    decodeOn: CoroutineContext = Dispatchers.Default,
) {
    private val app = context.applicationContext

    val repository = AlertRepository(db, log = { Log.w(TAG, it) }, decodeOn = decodeOn)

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
    val lookupApi = LookupApi(http, cacheDir = app.cacheDir, refreshScope = appScope, onPosters = { urls ->
        // Pull the first screen's posters into the image cache before the tiles draw.
        val loader = SingletonImageLoader.get(app)
        for (u in urls) loader.enqueue(ImageRequest.Builder(app).data(u).size(PREFETCH_PX).memoryCachePolicy(CachePolicy.DISABLED).build())
    })
    /** The city list for the pickers on Home, Settings and Setup: fetched once per process. */
    val cityList = CityListHolder(appScope) { lookupApi.cities() }
    /** For screens: a backed-off endpoint waits its backoff out instead of failing (the watch engine's own instances fail fast). */
    val uiVenueShowsApi: VenueShowsApi = venueShowsApi(http)
    val uiSeatLayoutApi: SeatLayoutApi = seatLayoutApi(http)

    val clock: Clock = Clock.systemUTC()

    val notifier = Notifier(app)

    /** Rings the seat alarm; [AlarmService] starts it and the 5-minute timeout leaves a quiet notification behind. */
    val alarmPlayer = AlarmPlayer(SystemRinger(app), appScope, log = { Log.w(TAG, it) }, onAutoStop = {
        // Through the service, which detaches its notification before re-posting it quietly (stopService alone would remove it).
        try {
            app.startService(Intent(app, AlarmService::class.java).setAction(AlarmService.ACTION_AUTO_STOP))
        } catch (e: Exception) {
            Log.w(TAG, "Auto-stop: cannot reach the alarm service (${e.message}); re-posting quietly", e)
            notifier.repostSilently()
            app.stopService(Intent(app, AlarmService::class.java))
        }
    })

    /** Where the watch loop's events go: notifications and, when enabled, ntfy. */
    val sink: EventSink = NotifyingSink(notifier, NtfyForwarder(OkHttpClient()), { prefs.ntfy.first() })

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
