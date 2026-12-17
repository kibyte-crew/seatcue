package app.seatcue.ui.create

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.kit.MockChip
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** The mock's 15 dp of padding around the seat map. */
private val MapPad = 15.dp

/**
 * Step 4 (mock "Seats"): the seat map when a show is fixed, then Seats needed, Together and the chips; without a map the same controls
 * without it. Tapping seats, dragging a block and the chips all edit one marked set; Seats needed follows it until the user touches the stepper.
 */
@Composable
fun SeatsStep(state: CreateState, vm: CreateViewModel) {
    val d = state.draft
    val layout = state.layout
    if (d.watchSeats && d.fixedShow != null) when {
        state.layoutLoading -> SkeletonCard(Modifier.padding(horizontal = SidePad).testTag("skeleton"))
        layout != null -> SeatMap(
            layout, marked = d.pickedSeatIds, matched = emptySet(), onSeatTap = { vm.toggleSeat(it.id) }, onRowTap = vm::toggleRow, onPaint = vm::paint,
            modifier = Modifier.padding(horizontal = MapPad).testTag("seat-map"), reveal = false,
        )
        state.layoutFailed -> Notice("Couldn't load the seat map. The controls below still work.", Modifier.padding(horizontal = SidePad))
    }
    if (d.watchSeats) {
        ControlRow("Seats needed") {
            Stepper(d.seatsNow, d.seatsNow > 1, d.seatsNow < d.maxSeatsNeeded, { vm.setSeatsNeeded(d.seatsNow - 1) }, { vm.setSeatsNeeded(d.seatsNow + 1) })
        }
        SwitchRow("Together", d.together, { vm.toggleTogether() }, "together")
        Chips(state, vm)
        if (d.fixedShow == null) FreeTextCategory(d, vm)
        SwitchRow("Include wheelchair-accessible seats", d.includeAccessible, vm::setIncludeAccessible, "accessible")
    }
    SwitchRow("Don't watch seats, just tell me when shows are listed", !d.watchSeats, { vm.setWatchSeats(!it) }, "no-seat-watch")
}

/** Centre / Rows X–Y / the layout's categories / Any seat. Each replaces the marked area (or sets the flags without a map); the selected one is the chip whose area is marked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(state: CreateState, vm: CreateViewModel) {
    val d = state.draft
    val layout = state.layout.takeIf { d.fixedShow != null }
    val selected = remember(layout, d.pickedSeatIds, d.centre, d.rows, d.category, d.fixedShow, state.presetChosen) { state.selectedPreset() }
    val chips = remember(layout) { SeatSelection.chips(layout) }
    var picked by remember(layout) { mutableStateOf<SeatPreset.Rows?>(null) }   // the last range chosen with the picker
    FlowRow(
        Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, top = 2.dp, bottom = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        chips.forEach { chip ->
            when (chip) {
                is SeatPreset.Rows -> {
                    val shown = selected as? SeatPreset.Rows ?: picked ?: chip
                    MockChip(
                        SeatSelection.label(shown), selected is SeatPreset.Rows,
                        { if (selected is SeatPreset.Rows) vm.applyPreset(SeatPreset.AnySeat) else { picked = shown; vm.applyPreset(shown) } },
                        modifier = Modifier.testTag("chip-rows"),
                    )
                }
                SeatPreset.AnySeat -> MockChip(SeatSelection.label(chip), selected == chip, { vm.applyPreset(chip) }, modifier = Modifier.testTag("chip-any"))
                else -> MockChip(
                    SeatSelection.label(chip), selected == chip, { vm.applyPreset(if (selected == chip) SeatPreset.AnySeat else chip) },
                    modifier = Modifier.testTag(if (chip is SeatPreset.Category) "chip-category-${chip.name}" else "chip-centre"),
                )
            }
        }
    }
    if (selected is SeatPreset.Rows) {
        val letters = remember(layout) {
            if (layout == null) ('A'..'Z').toList()
            else layout.rows.mapNotNull { SeatSelection.rowLabel(it)?.singleOrNull() }.distinct().sorted()
        }
        RowRangePicker(
            selected.from.firstOrNull() ?: 'A', selected.to.firstOrNull() ?: 'Z', { a, b -> SeatPreset.Rows("$a", "$b").let { picked = it; vm.applyPreset(it) } },
            Modifier.padding(start = SidePad, end = SidePad, bottom = 15.dp).testTag("rows-picker"), letters,
        )
    }
}

@Composable
private fun ControlRow(label: String, content: @Composable RowScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(horizontal = SidePad).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), color = t.text, fontSize = 15.3.sp)
        content()
    }
}

/** Material's switch track is 52 dp wide; scaled to 0.82 it matches the mock's 42.7 x 24.4 dp but leaves the layout box full size, so it is moved out to the row's edge. */
private const val SWITCH_SCALE = 0.82f
private val SwitchShift = 52.dp * (1 - SWITCH_SCALE) / 2

/** The mock's Together toggle: an accent track with a dark knob when on, its right edge on the row's margin. */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    val t = LocalSeatCueTokens.current
    ControlRow(label) {
        Switch(
            checked, onChange, Modifier.graphicsLayer { scaleX = SWITCH_SCALE; scaleY = SWITCH_SCALE; translationX = SwitchShift.toPx() }.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = t.onPrimary, checkedTrackColor = t.accent, checkedBorderColor = t.accent,
                uncheckedThumbColor = Contrast.ensure(t.muted, t.bg), uncheckedTrackColor = Color.Transparent, uncheckedBorderColor = t.accent.copy(alpha = 0.3f),
            ),
        )
    }
}

/** "−  2  +": 30.5 dp ring buttons with a 48 dp touch area, the value in between. */
@Composable
private fun Stepper(value: Int, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Fewer seats", canDec, onDec, "seats-minus")
        Text(value.toString(), Modifier.padding(horizontal = 4.dp).testTag("seats-needed"), color = t.text, fontSize = 15.3.sp, fontWeight = FontWeight.Bold)
        StepButton("+", "More seats", canInc, onInc, "seats-plus")
    }
}

@Composable
private fun StepButton(glyph: String, name: String, enabled: Boolean, onClick: () -> Unit, tag: String) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).testTag(tag)
            .clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.5.dp).border(1.5.dp, t.accent.copy(alpha = 0.3f), CircleShape), contentAlignment = Alignment.Center) {
            Text(glyph, color = Contrast.ensure(t.accent, t.bg), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** "Any matching show" has no layout to take categories from, so the category is typed. Follows the draft when a chip clears it. */
@Composable
private fun FreeTextCategory(d: Draft, vm: CreateViewModel) {
    var text by remember { mutableStateOf(d.category.orEmpty()) }
    LaunchedEffect(d.category) { if (d.category.orEmpty().trim() != text.trim()) text = d.category.orEmpty() }
    OutlinedTextField(
        text, { text = it; vm.setCategory(it) }, Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 9.dp).testTag("category"), singleLine = true,
        label = { Text("Category, e.g. Recliner (optional)") },
    )
}
