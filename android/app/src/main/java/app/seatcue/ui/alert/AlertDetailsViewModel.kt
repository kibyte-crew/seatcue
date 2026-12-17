package app.seatcue.ui.alert

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.AlertSpec
import app.seatcue.data.AlertView
import app.seatcue.data.Intervals
import app.seatcue.service.ServiceController
import app.seatcue.ui.home.riskLabels
import app.seatcue.ui.setup.SetupChecks
import app.seatcue.ui.setup.SetupItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What Alert details shows. [alert] is null while [loading] and, once loaded, when the alert is gone (the screen then leaves).
 * [theatreNames] maps venue codes to names; [settingIssues] are the failing critical phone settings (the same labels as Home's setup pill).
 */
data class AlertDetailsState(
    val alert: AlertView?, val loading: Boolean = false, val theatreNames: Map<String, String> = emptyMap(),
    val settingIssues: List<String> = emptyList(), val intervals: Intervals = Intervals(),
) {
    companion object { val Loading = AlertDetailsState(null, loading = true) }
}

class AlertDetailsViewModel(
    private val alertId: Long,
    alertFlow: Flow<List<AlertView>>,
    /** The art (banner and portrait URLs) of the alert's movie, or null. May throw (network): that means the gradient hero. */
    private val posterFor: suspend (AlertSpec) -> PosterArt?,
    /** Venue code to theatre name for the alert's city. May throw (network): the names then come from the shows the alert has stored. */
    private val theatreNames: suspend (AlertSpec) -> Map<String, String>,
    private val setupItems: suspend () -> List<SetupItem>,
    private val intervals: () -> Intervals,
    private val pauseAlert: suspend (Long, Boolean) -> Unit,
) : ViewModel() {
    private val looked = MutableStateFlow<Map<String, String>>(emptyMap())
    private val issues = MutableStateFlow<List<String>>(emptyList())

    val poster = MutableStateFlow<PosterArt?>(null)

    val state: StateFlow<AlertDetailsState> =
        combine(alertFlow, looked, issues) { list, names, problems ->
            val a = list.firstOrNull { it.id == alertId }
            AlertDetailsState(a, false, a?.let { storedNames(it) + names }.orEmpty(), problems, intervals())
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AlertDetailsState.Loading)

    init {
        viewModelScope.launch {
            val a = alertFlow.first { l -> l.any { it.id == alertId } }.first { it.id == alertId }
            launch { try { poster.value = posterFor(a.spec) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* the gradient hero */ } }
            try { looked.value = theatreNames(a.spec) } catch (e: CancellationException) { throw e } catch (e: Exception) { /* stored names only */ }
        }
        refreshSetup()
    }

    /** The theatre names of the shows the alert has stored (watched, known and its fixed show): no network needed. */
    private fun storedNames(a: AlertView): Map<String, String> {
        val shows = a.state?.watchedShows?.map { it.show }.orEmpty() + a.state?.knownShows?.values?.flatten().orEmpty() + listOfNotNull(a.spec.fixedShow)
        return shows.associate { it.venueCode to it.venueName }
    }

    /** Re-read the phone-setting checklist (the user may have just come back from Setup). */
    fun refreshSetup() { viewModelScope.launch { issues.value = riskLabels(setupItems()) } }

    fun setPaused(paused: Boolean) { viewModelScope.launch { pauseAlert(alertId, paused) } }

    companion object {
        fun factory(context: Context, alertId: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                val graph = app.appGraph
                val checks = SetupChecks(app)
                AlertDetailsViewModel(
                    alertId, graph.repository.observeAlerts(),
                    posterFor = { spec -> spec.eventCode?.let { graph.lookupApi.movieDetails(City(spec.city, spec.city, spec.regionCode), it).art() } },
                    theatreNames = { spec -> graph.lookupApi.theatres(City(spec.city, spec.city, spec.regionCode)).theatres.associate { it.code to it.name } },
                    setupItems = { withContext(Dispatchers.Default) { checks.items() } },
                    intervals = { graph.intervals.value },
                    pauseAlert = { id, paused -> graph.repository.setPaused(id, paused); ServiceController.syncFromStore(app) },
                )
            }
        }
    }
}
