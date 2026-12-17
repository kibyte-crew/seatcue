package app.seatcue.ui.city

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.City
import app.seatcue.ui.kit.SearchField
import app.seatcue.ui.kit.SecondaryCta
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.text.Normalizer

/** What the city sheet shows: the list is fetched when the sheet opens, so it can still be loading or have failed. */
sealed interface CityListState {
    data object Loading : CityListState
    data class Ready(val cities: List<City>) : CityListState
    data class Failed(val message: String) : CityListState
}

private val Marks = Regex("\\p{Mn}+")

/** Lower-case, accents stripped: "Hyderābād" and "HYDERABAD" both become "hyderabad". */
internal fun foldForSearch(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Marks, "").lowercase()

/** Full-height sheet of every BookMyShow city: search box on top, the current city ticked, Retry when the list could not load. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CityPickerSheet(current: City?, state: CityListState, onRetry: () -> Unit, onPick: (City) -> Unit, onDismiss: () -> Unit) {
    val t = LocalSeatCueTokens.current
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.bg, contentColor = t.text, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        var query by remember { mutableStateOf("") }
        Column(Modifier.fillMaxHeight().imePadding().navigationBarsPadding().testTag("city-sheet")) {
            Text(
                "Choose your city", color = t.text, fontFamily = t.titleFamily, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
                modifier = Modifier.padding(start = 21.dp, end = 21.dp, top = 6.dp, bottom = 12.dp),
            )
            CityBody(state, query, { query = it }, current, onRetry, onPick)
        }
    }
}

@Composable
private fun ColumnScope.CityBody(state: CityListState, query: String, onQuery: (String) -> Unit, current: City?, onRetry: () -> Unit, onPick: (City) -> Unit) {
    when (state) {
        CityListState.Loading -> Message("Loading cities…", Modifier.testTag("city-loading"))
        is CityListState.Failed -> Column {
            Message(state.message)
            Box(Modifier.padding(horizontal = 21.dp)) { SecondaryCta("Retry", onRetry) }
        }
        is CityListState.Ready -> {
            SearchField(query, "Search cities", onQuery)
            val q = foldForSearch(query.trim())
            val shown = remember(state.cities, q) { if (q.isEmpty()) state.cities else state.cities.filter { q in foldForSearch(it.name) } }
            if (shown.isEmpty()) Message(if (q.isEmpty()) "No cities to show" else "No cities match \"${query.trim()}\"", Modifier.testTag("city-empty"))
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.slug }) { CityRow(it, selected = it.slug == current?.slug, onClick = { onPick(it) }) }
            }
        }
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Text(text, modifier.padding(horizontal = 21.dp, vertical = 12.dp), color = Contrast.ensure(t.muted, t.bg), fontSize = 16.sp)
}

@Composable
private fun CityRow(city: City, selected: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).semantics { this.selected = selected }
            .then(if (selected) Modifier.testTag("city-current") else Modifier),
    ) {
        Row(Modifier.height(52.dp).padding(horizontal = 21.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                city.name, Modifier.weight(1f), color = if (selected) Contrast.ensure(t.accent, t.bg) else t.text, fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (selected) Text("✓", color = Contrast.ensure(t.accent, t.bg), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
        Box(Modifier.padding(horizontal = 21.dp).fillMaxWidth().height(1.dp).background(t.hairline))
    }
}
