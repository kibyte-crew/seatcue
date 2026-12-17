package app.seatcue.ui.city

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.seatcue.AppGraph
import app.seatcue.core.bms.City
import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * The BookMyShow city list behind [CityPickerSheet]. One per process (see [AppGraph.cityList]) so the list is fetched once and every
 * screen (Home, Settings, Setup) shows the same state; [fetch] throws [TransientBmsException] / [FatalBmsException] when it cannot load.
 */
class CityListHolder(private val scope: CoroutineScope, private val fetch: suspend () -> List<City>) {
    private val _state = MutableStateFlow<CityListState>(CityListState.Loading)
    val state: StateFlow<CityListState> = _state
    private var job: Job? = null

    /** Fetches the list unless it is already there or a fetch is running; after a failure it tries again (Retry). */
    fun load() {
        if (_state.value is CityListState.Ready || job?.isActive == true) return
        _state.value = CityListState.Loading
        job = scope.launch {
            _state.value = try {
                CityListState.Ready(fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (e: TransientBmsException) {
                CityListState.Failed("Couldn't load cities. Check your connection and try again.")
            } catch (e: FatalBmsException) {
                CityListState.Failed(e.message ?: "Couldn't read the city list.")
            } catch (e: Exception) {
                CityListState.Failed("Couldn't load cities. Try again.")
            }
        }
    }
}

@Composable
fun rememberCityList(graph: AppGraph): CityListHolder = remember(graph) { graph.cityList }
