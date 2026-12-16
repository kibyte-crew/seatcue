package app.seatcue.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.service.ServiceController
import app.seatcue.ui.setup.SetupChecks
import app.seatcue.ui.setup.SetupItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
 * What Home shows. [total] and [failing] are the numbers inside [subtitle] (the screen rolls them); [loading] is true until the
 * first database read has arrived (skeletons, not the empty state).
 */
data class HomeState(
    val spotlight: AlertView?, val others: List<AlertView>, val subtitle: String, val atRisk: Boolean,
    val loading: Boolean = false, val total: Int = 0, val failing: Int = 0,
) {
    companion object { val Loading = HomeState(null, emptyList(), "", false, loading = true) }
}

private val IST = ZoneId.of("Asia/Kolkata")

/** What the user should see for the alert: ended and paused override the watch's own status. */
fun AlertView.effectiveStatus(): AlertStatus = when {
    endedAt != null -> AlertStatus.ENDED
    paused -> AlertStatus.PAUSED
    else -> state?.status ?: AlertStatus.WAITING_FOR_SHOWS
}

private fun AlertView.matchedAt(): Long = state?.watchedShows?.mapNotNull { it.lastMatchAt }?.maxOrNull() ?: 0L

private fun AlertView.nextShow(now: Long): LocalDateTime? {
    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), IST)
    val starts = state?.watchedShows?.map { it.show.startsAt }.orEmpty() + listOfNotNull(spec.fixedShow?.startsAt)
    return starts.filter { it >= at }.minOrNull()
}

/**
 * Spotlight: the newest match; else a failing or stopped alert; else the alert whose next show is soonest; else the newest alert.
 * Ended and paused alerts are never "urgent" (they only win the last rule). The rest follow newest first.
 */
fun buildHomeState(alerts: List<AlertView>, atRisk: Boolean, now: Long): HomeState {
    val active = alerts.filter { it.effectiveStatus().let { s -> s != AlertStatus.ENDED && s != AlertStatus.PAUSED } }
    val spotlight = active.filter { it.effectiveStatus() == AlertStatus.MATCH_FOUND }.maxWithOrNull(compareBy({ it.matchedAt() }, { it.id }))
        ?: active.filter { it.effectiveStatus().let { s -> s == AlertStatus.FAILING || s == AlertStatus.STOPPED } }.maxByOrNull { it.id }
        ?: active.mapNotNull { a -> a.nextShow(now)?.let { a to it } }.minByOrNull { it.second }?.first
        ?: alerts.maxByOrNull { it.id }
    val failing = alerts.count { it.effectiveStatus() == AlertStatus.FAILING }
    val noun = if (alerts.size == 1) "alert" else "alerts"
    val subtitle = if (alerts.isEmpty()) "" else "${alerts.size} $noun · " + if (failing == 0) "all healthy" else "$failing failing"
    return HomeState(spotlight, alerts.filter { it !== spotlight }.sortedByDescending { it.id }, subtitle, atRisk, total = alerts.size, failing = failing)
}

class HomeViewModel(
    alerts: Flow<List<AlertView>>,
    /** The setup checklist, already off the main thread. */
    private val setupItems: suspend () -> List<SetupItem>,
    /** The poster URL of the alert's movie, or null. May throw (network): that means no poster. */
    private val posterFor: suspend (AlertSpec) -> String?,
    private val now: () -> Long,
    private val pauseAlert: suspend (Long, Boolean) -> Unit,
    private val deleteAlert: suspend (Long) -> Unit,
) : ViewModel() {
    private val atRisk = MutableStateFlow(false)
    private val requested = HashSet<String>()

    /** Poster URL by event code; a null value means "tried, none" (the tile draws its title card). Never blocks the state. */
    val posters = MutableStateFlow<Map<String, String?>>(emptyMap())

    val state: StateFlow<HomeState> =
        combine(alerts.onEach(::requestPosters), atRisk) { list, risk -> buildHomeState(list, risk, now()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState.Loading)

    init { refreshSetup() }

    /** Re-read the checklist (the user may have just come back from a system settings screen). */
    fun refreshSetup() {
        viewModelScope.launch { atRisk.value = setupItems().any { !it.ok && it.id in SetupChecks.CRITICAL } }
    }

    fun setPaused(id: Long, paused: Boolean) { viewModelScope.launch { pauseAlert(id, paused) } }
    fun delete(id: Long) { viewModelScope.launch { deleteAlert(id) } }

    private fun requestPosters(list: List<AlertView>) {
        for (a in list) {
            val code = a.spec.eventCode ?: continue
            if (!requested.add(code)) continue
            viewModelScope.launch {
                val url = try { posterFor(a.spec) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                posters.value = posters.value + (code to url)
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val graph = app.appGraph
                val checks = SetupChecks(app)
                HomeViewModel(
                    graph.repository.observeAlerts(),
                    setupItems = { withContext(Dispatchers.Default) { checks.items() } },
                    posterFor = { spec ->
                        spec.eventCode?.let { graph.lookupApi.movieDetails(City(spec.city, spec.city, spec.regionCode), it).posterUrl }
                    },
                    now = System::currentTimeMillis,
                    // Changing which alerts are active changes whether the watch service should run.
                    pauseAlert = { id, paused -> graph.repository.setPaused(id, paused); ServiceController.syncFromStore(app) },
                    deleteAlert = { id -> graph.repository.delete(id); ServiceController.syncFromStore(app) },
                )
            }
        }
    }
}
