package app.seatcue.ui.city

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.seatcue.AppGraph
import app.seatcue.core.bms.City
import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** The BookMyShow city list for a screen that opens [CityPickerSheet]; [load] fetches it (once it has loaded, reopening reuses it). */
@Stable
class CityListHolder(private val scope: CoroutineScope, private val fetch: suspend () -> List<City>) {
    var state by mutableStateOf<CityListState>(CityListState.Loading)
        private set

    fun load() {
        if (state is CityListState.Ready) return
        state = CityListState.Loading
        scope.launch {
            state = try {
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
fun rememberCityList(graph: AppGraph): CityListHolder {
    val scope = rememberCoroutineScope()
    return remember(graph) { CityListHolder(scope) { graph.lookupApi.cities() } }
}
