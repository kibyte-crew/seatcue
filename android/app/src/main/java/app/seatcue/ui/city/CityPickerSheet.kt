package app.seatcue.ui.city

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.kit.icons.cityGlyph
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

/**
 * Full-height sheet of every BookMyShow city: search box on top, the current city ticked, Retry when the list could not load.
 * Drawn inside the caller's window (scrim + sliding panel, no new window) so opening it costs no window creation. Drag the top
 * area down, tap the scrim or press Back to close; [onPick] and [onDismiss] run once the close slide has finished.
 */
@Composable
fun CityPickerSheet(
    current: City?, state: CityListState, onRetry: () -> Unit, onPick: (City) -> Unit, onDismiss: () -> Unit,
    /** false keeps the sheet composed but off-screen and inert, so the next open is only a slide (no composition work). */
    visible: Boolean = true,
) {
    val t = LocalSeatCueTokens.current
    val scope = rememberCoroutineScope()
    // 0 = fully open, 1 = fully off the bottom; starts closed and slides up.
    val hidden = remember { Animatable(1f) }
    var heightPx by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(visible) {
        if (visible) { closing = false; query = ""; hidden.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) } else hidden.snapTo(1f)
    }
    fun close(after: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch { hidden.animateTo(1f, tween(250, easing = FastOutLinearInEasing)); after() }
    }
    BackHandler(enabled = visible) { close(onDismiss) }   // stays enabled (and consumes Back) during the close slide

    Box(Modifier.fillMaxSize().then(if (visible) Modifier else Modifier.clearAndSetSemantics { }.focusProperties { canFocus = false })) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = 1f - hidden.value }.background(Color.Black.copy(alpha = 0.32f))
                .then(if (visible) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close(onDismiss) } else Modifier),
        )
        Column(
            Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp)
                .onSizeChanged { heightPx = it.height.toFloat() }
                .graphicsLayer { translationY = hidden.value * size.height }
                .background(t.bg, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .then(if (visible) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)   // swallow taps so they do not reach the scrim
                .imePadding().navigationBarsPadding().then(if (visible) Modifier.testTag("city-sheet") else Modifier),
        ) {
            Column(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            if (!closing && heightPx > 0f) scope.launch { hidden.snapTo((hidden.value + dy / heightPx).coerceIn(0f, 1f)) }
                        },
                        onDragEnd = { if (hidden.value > 0.25f) close(onDismiss) else scope.launch { hidden.animateTo(0f, tween(200)) } },
                        onDragCancel = { scope.launch { hidden.animateTo(0f, tween(200)) } },
                    )
                },
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 4.dp).size(width = 32.dp, height = 4.dp).background(Contrast.ensure(t.muted, t.bg).copy(alpha = 0.5f), CircleShape))
                Text(
                    "Choose your city", color = t.text, fontFamily = t.titleFamily, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
                    modifier = Modifier.padding(start = 21.dp, end = 21.dp, top = 6.dp, bottom = 12.dp),
                )
            }
            CityBody(state, query, { query = it }, current, onRetry) { city -> close { onPick(city) } }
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
        Row(Modifier.height(52.dp).padding(horizontal = 21.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(
                cityGlyph(city.name).takeIf { it !== SymbolIcons.LocationOn } ?: cityGlyph(city.slug), contentDescription = null,
                tint = if (selected) t.text else Contrast.ensure(t.muted, t.bg), modifier = Modifier.size(22.dp).testTag("city-glyph-${city.slug}"),
            )
            Text(
                city.name, Modifier.weight(1f), color = if (selected) Contrast.ensure(t.accent, t.bg) else t.text, fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (selected) Text("✓", color = Contrast.ensure(t.accent, t.bg), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        }
        Box(Modifier.padding(horizontal = 21.dp).fillMaxWidth().height(1.dp).background(t.hairline))
    }
}
