package app.seatcue.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.core.bms.Movie
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import app.seatcue.ui.city.CityListHolder
import app.seatcue.ui.city.CityListState
import app.seatcue.data.AlertView
import app.seatcue.service.ServiceController
import app.seatcue.ui.setup.SetupChecks
import app.seatcue.ui.setup.SetupItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What Home shows. [total], [failing] and [stopped] are the numbers inside [subtitle] (the screen rolls them); [loading] is true until the
 * first database read has arrived (skeletons, not the empty state).
 */
data class HomeState(
    val spotlight: AlertView?, val others: List<AlertView>, val subtitle: String, val atRisk: Boolean,
    val loading: Boolean = false, val total: Int = 0, val failing: Int = 0, val stopped: Int = 0,
    /** One short label per failing critical setup item, most important first; empty when setup is fine. */
    val riskIssues: List<String> = emptyList(),
    /** Set when alerts exist but none is being watched (all paused or ended): Home shows a calm card instead of a spotlight. */
    val calm: CalmState? = null,
    /** The small label above the grid when there is no spotlight ("Ended", "Your alerts"); null otherwise. */
    val gridLabel: String? = null,
) {
    companion object { val Loading = HomeState(null, emptyList(), "", false, loading = true) }
}

/** The calm card's body line. */
data class CalmState(val body: String)

private val IST = ZoneId.of("Asia/Kolkata")

/** What the user should see for the alert: ended and paused override the watch's own status. */
fun AlertView.effectiveStatus(): AlertStatus = when {
    endedAt != null -> AlertStatus.ENDED
    paused -> AlertStatus.PAUSED
    else -> state?.status ?: AlertStatus.WAITING_FOR_SHOWS
}

internal fun AlertView.matchedAt(): Long = state?.watchedShows?.mapNotNull { it.lastMatchAt }?.maxOrNull() ?: 0L

private fun AlertView.nextShow(now: Long): LocalDateTime? {
    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), IST)
    val starts = state?.watchedShows?.map { it.show.startsAt }.orEmpty() + listOfNotNull(spec.fixedShow?.startsAt)
    return starts.filter { it >= at }.minOrNull()
}

/**
 * Spotlight: the newest match; else a failing or stopped alert; else the alert whose next show is soonest; else the newest active alert.
 * Ended and paused alerts are never featured: with none active there is no spotlight, the state is [HomeState.calm] and every alert is in the grid. The rest follow newest first.
 */
fun buildHomeState(alerts: List<AlertView>, atRisk: Boolean, now: Long, riskIssues: List<String> = emptyList()): HomeState {
    val active = alerts.filter { it.effectiveStatus().let { s -> s != AlertStatus.ENDED && s != AlertStatus.PAUSED } }
    val spotlight = active.filter { it.effectiveStatus() == AlertStatus.MATCH_FOUND }.maxWithOrNull(compareBy({ it.matchedAt() }, { it.id }))
        ?: active.filter { it.effectiveStatus().let { s -> s == AlertStatus.FAILING || s == AlertStatus.STOPPED } }.maxByOrNull { it.id }
        ?: active.mapNotNull { a -> a.nextShow(now)?.let { a to it } }.minByOrNull { it.second }?.first
        ?: active.maxByOrNull { it.id }
    val failing = alerts.count { it.effectiveStatus() == AlertStatus.FAILING }
    val stopped = alerts.count { it.effectiveStatus() == AlertStatus.STOPPED }
    val noun = if (alerts.size == 1) "alert" else "alerts"
    val issues = if (riskIssues.isNotEmpty()) riskIssues.size else if (atRisk) 1 else 0
    val problems = listOfNotNull(
        failing.takeIf { it > 0 }?.let { "$it failing" }, stopped.takeIf { it > 0 }?.let { "$it stopped" },
        issues.takeIf { it > 0 }?.let { "$it ${if (it == 1) "issue" else "issues"}" },
    )
    val calm = alerts.isNotEmpty() && active.isEmpty()
    val allEnded = alerts.all { it.effectiveStatus() == AlertStatus.ENDED }
    val ended = alerts.count { it.effectiveStatus() == AlertStatus.ENDED }
    val paused = alerts.count { it.effectiveStatus() == AlertStatus.PAUSED }
    // Failing and stopped alerts are listed as problems below, so they are not also "watching".
    val watching = active.count { it.effectiveStatus().let { s -> s != AlertStatus.FAILING && s != AlertStatus.STOPPED } }
    // With some alerts ended or paused, "all healthy" would count them as watched: say how many are actually watching instead.
    val mix = if (!calm && (ended > 0 || paused > 0)) listOfNotNull(watching.takeIf { it > 0 }?.let { "$it watching" }, paused.takeIf { it > 0 }?.let { "$it paused" }, ended.takeIf { it > 0 }?.let { "$it ended" }) else emptyList()
    val status = when {
        calm -> listOf("none watching") + problems
        mix.isNotEmpty() -> mix + problems
        problems.isEmpty() -> listOf("all healthy")
        else -> problems
    }
    val subtitle = if (alerts.isEmpty()) "" else "${alerts.size} $noun · " + status.joinToString(" · ")
    return HomeState(
        spotlight, alerts.filter { it !== spotlight }.sortedByDescending { it.id }, subtitle, atRisk, total = alerts.size, failing = failing, stopped = stopped, riskIssues = riskIssues,
        calm = if (!calm) null else CalmState(
            if (allEnded) "All your alerts have ended. Watch one again or create a new alert."
            else "Your alerts are paused or have ended. Resume one or create a new alert.",
        ),
        gridLabel = if (!calm) null else if (allEnded) "Ended" else "Your alerts",
    )
}

/** One short label per failing critical setup item, most important first ("Battery restricted", "Notifications off", ...). */
fun riskLabels(items: List<SetupItem>): List<String> =
    listOf("battery" to "Battery restricted", "notifications" to "Notifications off", "fullScreen" to "Alarm over lock screen off")
        .filter { (id, _) -> items.any { it.id == id && !it.ok } }.map { it.second }

class HomeViewModel(
    alerts: Flow<List<AlertView>>,
    /** The setup checklist, already off the main thread. */
    private val setupItems: suspend () -> List<SetupItem>,
    /** The art (banner and portrait URLs) of the alert's movie, or null. May throw (network): that means no poster. */
    private val posterFor: suspend (AlertSpec) -> PosterArt?,
    private val now: () -> Long,
    private val pauseAlert: suspend (Long, Boolean) -> Unit,
    private val deleteAlert: suspend (Long) -> Unit,
    /** Every BookMyShow city; throws [TransientBmsException] / [FatalBmsException] when the list cannot be loaded. */
    private val loadCities: suspend () -> List<City> = { emptyList() },
    private val setDefaultCity: suspend (City) -> Unit = {},
    /** The city's now-showing movies, for the first-run collage; may throw (network): that means no collage posters. */
    private val fetchNowShowing: suspend (City) -> List<Movie> = { emptyList() },
    /** The process-wide city list (the app passes the graph's); a ViewModel built without one keeps its own, filled by [loadCities]. */
    cityHolder: CityListHolder? = null,
    /** Outlives this ViewModel: commits a pending delete if the screen goes away inside the undo window. */
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** The poster URL of one now-showing movie, for collage tiles whose list entry had none (nothing cached yet); may throw: that tile stays a monogram. */
    private val fetchPoster: suspend (City, Movie) -> String? = { _, _ -> null },
) : ViewModel() {
    private val atRisk = MutableStateFlow<List<String>>(emptyList())
    private val requested = HashSet<String>()
    private val posterFailedAt = HashMap<String, Long>()
    private var lastAlerts: List<AlertView> = emptyList()

    /** Alerts the user deleted that are still within the undo window: hidden, not yet removed from the database. */
    private val pendingDeletes = MutableStateFlow<Set<Long>>(emptySet())
    private val deleteJobs = HashMap<Long, Job>()
    private val wasPausedBeforeDelete = HashMap<Long, Boolean>()

    /** Poster URL by event code; a null value means "looked, none"; failed lookups are absent and retried (the tile draws its title card). Never blocks the state. */
    val posters = MutableStateFlow<Map<String, PosterArt?>>(emptyMap())

    /** Now-showing movies for the empty state's collage; stays empty until loaded (or if loading fails). */
    val nowShowing = MutableStateFlow<List<Movie>>(emptyList())
    private var nowShowingCity: City? = null
    private var nowShowingJob: Job? = null

    /** Loads the collage movies once per city, and only while there are no alerts; a failed load is retried on the next call. */
    fun loadNowShowing(city: City) {
        if (nowShowingCity == city || lastAlerts.isNotEmpty()) return
        nowShowingCity = city
        nowShowingJob?.cancel()   // the list load and poster lookups of the city just left
        nowShowingJob = viewModelScope.launch {
            try {
                val movies = fetchNowShowing(city)
                // A slow answer for a city the user has since left must not replace the current city's list.
                if (nowShowingCity == city) nowShowing.value = movies
                // A cold cache lists movies with no poster URL. The collage shows the movies that have a poster first, then the first
                // ones without, so look up only as many of those as it takes to reach three posters (a failed lookup leaves the monogram).
                // One after another: a movie page also lists other movies' posters, so the later lookups are often answered from the cache the first one filled.
                val missing = COLLAGE_TILES - movies.count { it.posterUrl != null }
                launch {
                    for (m in movies.filter { it.posterUrl == null }.take(missing.coerceAtLeast(0))) {
                        if (nowShowingCity != city) return@launch
                        val url = try { fetchPoster(city, m) } catch (e: CancellationException) { throw e } catch (e: Exception) { null } ?: continue
                        if (nowShowingCity != city) return@launch
                        nowShowing.value = nowShowing.value.map { if (it.eventCode == m.eventCode) it.copy(posterUrl = url) else it }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (nowShowingCity == city) nowShowingCity = null
            }
        }
    }

    val state: StateFlow<HomeState> =
        combine(alerts.onEach { lastAlerts = it; requestPosters(it) }, atRisk, pendingDeletes) { list, risk, hidden ->
            buildHomeState(list.filter { it.id !in hidden }, risk.isNotEmpty(), now(), risk)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState.Loading)

    private val cities = cityHolder ?: CityListHolder(viewModelScope, loadCities)

    /** What the city sheet shows. */
    val cityList: StateFlow<CityListState> = cities.state

    init { refreshSetup() }

    fun loadCities() = cities.load()

    /** The new default city; Home's chip follows it through the preference. */
    fun pickCity(city: City) { viewModelScope.launch { setDefaultCity(city) } }

    /** Re-read the checklist (the user may have just come back from a system settings screen). */
    fun refreshSetup() {
        viewModelScope.launch { atRisk.value = riskLabels(setupItems()) }
    }

    fun setPaused(id: Long, paused: Boolean) { viewModelScope.launch { pauseAlert(id, paused) } }

    /**
     * Hides the alert and pauses it at once (so the watch cannot ring for something the user just deleted), then removes it for
     * good after [UNDO_MS] unless [undoDelete] comes first.
     */
    fun delete(id: Long) {
        if (id in deleteJobs) return
        wasPausedBeforeDelete[id] = lastAlerts.firstOrNull { it.id == id }?.paused ?: false
        pendingDeletes.value += id
        deleteJobs[id] = viewModelScope.launch {
            withContext(NonCancellable) { pauseAlert(id, true) }
            delay(UNDO_MS)
            withContext(NonCancellable) { deleteAlert(id) }
            pendingDeletes.value -= id
            deleteJobs.remove(id)
            wasPausedBeforeDelete.remove(id)
        }
    }

    /** Brings the alert back as it was: running again unless it was already paused before the delete. */
    fun undoDelete(id: Long) {
        val job = deleteJobs.remove(id) ?: return
        val wasPaused = wasPausedBeforeDelete.remove(id) ?: false
        viewModelScope.launch {
            job.cancelAndJoin()
            if (!wasPaused) pauseAlert(id, false)
            pendingDeletes.value -= id
        }
    }

    override fun onCleared() {
        // Leaving inside the undo window: finish the delete now rather than let the alert come back.
        for (id in deleteJobs.keys.toList()) appScope.launch { deleteAlert(id) }
    }

    /** The screen came back to the foreground: re-read the checklist and retry posters that failed earlier. */
    fun onResume() { refreshSetup(); requestPosters(lastAlerts) }

    private fun requestPosters(list: List<AlertView>) {
        for (a in list) {
            val code = a.spec.eventCode ?: continue
            if (code in requested) continue
            // A failed lookup is retried on a later list change or resume, but not in a loop while offline.
            if (now() - (posterFailedAt[code] ?: Long.MIN_VALUE / 2) < POSTER_RETRY_MS) continue
            requested += code
            viewModelScope.launch {
                try {
                    // Fetch first, then merge into the CURRENT map: reading the map before the (suspending) fetch let concurrent lookups overwrite each other.
                    val art = posterFor(a.spec)
                    posters.update { it + (code to art) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    requested -= code
                    posterFailedAt[code] = now()
                }
            }
        }
    }

    companion object {
        const val UNDO_MS = 5_000L
        const val POSTER_RETRY_MS = 60_000L
        private const val COLLAGE_TILES = 3

        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val graph = app.appGraph
                val checks = SetupChecks(app)
                HomeViewModel(
                    graph.repository.observeAlerts(),
                    setupItems = { withContext(Dispatchers.Default) { checks.items() } },
                    posterFor = { spec ->
                        spec.eventCode?.let { graph.lookupApi.movieDetails(City(spec.city, spec.city, spec.regionCode), it).art() }
                    },
                    now = System::currentTimeMillis,
                    // Changing which alerts are active changes whether the watch service should run.
                    pauseAlert = { id, paused -> graph.repository.setPaused(id, paused); ServiceController.syncFromStore(app) },
                    deleteAlert = { id -> graph.repository.delete(id); ServiceController.syncFromStore(app) },
                    loadCities = { graph.lookupApi.cities() },
                    setDefaultCity = { graph.prefs.setDefaultCity(it) },
                    fetchNowShowing = { graph.lookupApi.listings(it)?.nowShowing.orEmpty() },
                    fetchPoster = { city, movie -> graph.lookupApi.posterUrl(city, movie.eventCode) },
                    cityHolder = graph.cityList,
                    appScope = graph.appScope,
                )
            }
        }
    }
}
