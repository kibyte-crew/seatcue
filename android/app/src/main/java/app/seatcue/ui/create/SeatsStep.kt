package app.seatcue.ui.create

import app.seatcue.ui.kit.opticalCentred
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.icons.SymbolIcons
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.kit.MockChip
import app.seatcue.ui.kit.chipTextColor
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.delay

/** How long "Undo · cleared N" stays after a Clear (owner, 5.4.1). */
internal const val UNDO_MS = 5_000L

/** The mock's 15 dp of padding around the seat map. */
private val MapPad = SidePad

/**
 * Step 4 (mock "Seats"): the seat map when a show is fixed, then Seats needed, Together and the chips; without a map the same controls
 * without it. Tapping seats, dragging a block and the chips all edit one marked set; Seats needed follows it until the user touches the stepper.
 */
@Composable
fun SeatsStep(state: CreateState, vm: CreateViewModel) {
    val d = state.draft
    // "Undo · cleared N" in the legend lasts 5 s, or the longer time the user's accessibility settings ask for; a new Clear restarts it
    val timeout = LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(UNDO_MS, containsIcons = false, containsText = true, containsControls = true) ?: UNDO_MS
    LaunchedEffect(state.cleared) { if (state.cleared != null) { delay(timeout); vm.dismissUndo() } }
    val layout = state.layout
    val off = !d.watchSeats   // notify-only: the map and the seat options stay in view, dimmed and inert
    NotifyCard(off, vm)
    if (off) Text(
        "Seats aren't watched while this is on", Modifier.padding(start = SidePad, end = SidePad, bottom = 12.dp).testTag("seats-dim-reason"),
        color = Contrast.ensure(LocalSeatCueTokens.current.muted, LocalSeatCueTokens.current.bg), fontSize = 13.sp,
    )
    Dimmed(off) {
        if (d.fixedShow != null) when {
            state.layoutLoading -> SkeletonCard(Modifier.padding(horizontal = SidePad).testTag("skeleton"))
            layout != null -> {
                val show = d.fixedShow
                // Up to two lines: the theatre (ellipsized) over the time, so a long name never hides the time.
                Column(Modifier.fillMaxWidth().padding(start = SidePad + 4.dp, end = SidePad + 4.dp, bottom = 8.dp).testTag("seat-map-title")) {
                    val ink = Contrast.ensure(LocalSeatCueTokens.current.muted, LocalSeatCueTokens.current.bg)
                    Text(show.venueName, color = ink, fontSize = 12.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        show.startsAt.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)),
                        color = ink, fontSize = 12.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                SeatMap(
                layout, marked = d.pickedSeatIds, matched = emptySet(), onSeatTap = if (off) null else { s -> vm.toggleSeat(s.id) }, onRowTap = if (off) null else vm::toggleRow,
                onPaint = if (off) null else vm::paint, zoomable = !off, modifier = Modifier.padding(horizontal = MapPad).testTag("seat-map"), reveal = false,
                onClear = if (off) null else vm::clearMarks, cleared = state.cleared?.marks?.size, onUndo = vm::undoClear, readableLabels = true, zoomControls = true,
                )
            }
            state.layoutSoldOut -> Notice("BookMyShow marked this show as sold out, so the seat layout is unavailable right now.", Modifier.padding(horizontal = SidePad))
            state.layoutFailed -> Notice("Couldn't load the seat map. The controls below still work.", Modifier.padding(horizontal = SidePad))
        }
        Spacer(Modifier.height(12.dp))
        ControlCard("seats-card") {
            ControlRow("Seats needed", pad = 15.dp) {
                Stepper(d.seatsNow, d.seatsNow > 1, d.seatsNow < d.maxSeatsNeeded, { vm.setSeatsNeeded(d.seatsNow - 1) }, { vm.setSeatsNeeded(d.seatsNow + 1) })
            }
        }
        ControlCard("together-card") { SwitchRow("Together", d.together, { vm.toggleTogether() }, "together", pad = 15.dp) }
        Presets(state, vm)
        if (d.fixedShow == null) FreeTextCategory(d, vm)
        SwitchRow("Include wheelchair-accessible seats", d.includeAccessible, vm::setIncludeAccessible, "accessible")
    }
}

/** The notify-only choice as a card of its own above the map: a bell, the same words as before, and the switch. */
@Composable
private fun NotifyCard(on: Boolean, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    Box(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, top = 16.dp, bottom = 16.dp).testTag("notify-card").cardSurface(RoundedCornerShape(18.dp), edge = t.accent.copy(alpha = 0.10f))) {
        Box(Modifier.padding(vertical = 14.dp)) {
            SwitchRow(
                "Don't watch seats, just tell me when shows are listed", on, { vm.setWatchSeats(!it) }, "no-seat-watch", pad = 15.dp,
                leading = { Icon(SymbolIcons.Notifications, null, Modifier.padding(end = 12.dp).size(20.dp), tint = Contrast.ensure(t.text, t.bg)) },
            )
        }
    }
}

/** A full-width glass card with a control row inside (mock 18: label left, control right), the same style as the notify-only card, 12 dp below it. */
@Composable
private fun ControlCard(tag: String, content: @Composable () -> Unit) {
    val t = LocalSeatCueTokens.current
    Box(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 12.dp).testTag(tag).cardSurface(RoundedCornerShape(18.dp), edge = t.accent.copy(alpha = 0.10f))) { content() }
}

/** Dims [content] and makes it inert and invisible to screen readers while [off]; a drag still scrolls the page (only the touch-down is swallowed). */
@Composable
private fun Dimmed(off: Boolean, content: @Composable () -> Unit) {
    val mod = if (!off) Modifier else Modifier.alpha(0.4f).testTag("seats-dimmed").clearAndSetSemantics { }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToDown()) it.consume() }
        }
    }
    Column(mod) { content() }
}

/** The three groups of presets (owner pick B): what each shows in the panel under the switch. */
private enum class PresetGroup(val label: String, val tag: String) {
    AREA("Area", "segment-area"), ROWS("Rows", "segment-rows"), CATEGORY("Category", "segment-category");

    companion object {
        fun of(p: SeatPreset?) = when (p) {
            is SeatPreset.Rows -> ROWS
            is SeatPreset.Category -> CATEGORY
            else -> AREA
        }
    }
}

/**
 * Presets as a segmented "Area | Rows | Category" switch over one panel: Area has Centre and Any seat, Rows the two-handle row range, Category the hall's
 * categories in hall order with their seat counts. Switching only changes the panel; the marked set changes when a preset is tapped, and a Rows range
 * change applies at once. The switch opens on the group of the selected preset (Area when none), and has no Category without a seat layout.
 */
@Composable
private fun Presets(state: CreateState, vm: CreateViewModel) {
    val d = state.draft
    val layout = state.layout.takeIf { d.fixedShow != null }
    val selected = remember(layout, d.pickedSeatIds, d.centre, d.rows, d.category, d.fixedShow, d.includeAccessible, state.presetChosen) { state.selectedPreset() }
    val categories = remember(layout, d.includeAccessible) { layout?.let { SeatSelection.categoryChips(it, d.includeAccessible) }.orEmpty() }
    val groups = remember(categories.isNotEmpty()) { PresetGroup.entries.filter { it != PresetGroup.CATEGORY || categories.isNotEmpty() } }
    var open by remember { mutableStateOf(PresetGroup.of(selected)) }
    val shown = open.takeIf { it in groups } ?: PresetGroup.AREA
    var picked by remember(layout) { mutableStateOf<SeatPreset.Rows?>(null) }   // the last range chosen with the slider

    SegmentedSwitch(groups, shown, { open = it })
    PresetPanel {
        when (shown) {
            PresetGroup.AREA -> ChipRow {
                MockChip(
                    SeatSelection.label(SeatPreset.Centre), selected == SeatPreset.Centre,
                    { vm.applyPreset(if (selected == SeatPreset.Centre) SeatPreset.AnySeat else SeatPreset.Centre) }, modifier = Modifier.testTag("chip-centre"),
                )
                MockChip(SeatSelection.label(SeatPreset.AnySeat), selected == SeatPreset.AnySeat, { vm.applyPreset(SeatPreset.AnySeat) }, modifier = Modifier.testTag("chip-any"))
            }
            PresetGroup.ROWS -> {
                val rows = selected as? SeatPreset.Rows ?: picked ?: SeatSelection.suggestedRows(layout)
                RowRangePicker(
                    rows.from.firstOrNull() ?: 'A', rows.to.firstOrNull() ?: 'Z', { a, b -> SeatPreset.Rows("$a", "$b").let { picked = it; vm.applyPreset(it) } },
                    Modifier.testTag("rows-picker"), SeatSelection.rowLetters(layout), applied = selected is SeatPreset.Rows,
                    onTitleTap = { picked = rows; vm.applyPreset(rows) },
                )
            }
            PresetGroup.CATEGORY -> ChipRow {
                categories.forEach { c ->
                    val chip = SeatPreset.Category(c.name)
                    val isOn = selected == chip
                    val t = LocalSeatCueTokens.current
                    MockChip(
                        SeatSelection.label(chip), isOn, { vm.applyPreset(if (isOn) SeatPreset.AnySeat else chip) },
                        modifier = Modifier.testTag("chip-category-${c.name}"), accessibleName = "${SeatSelection.label(chip)}, ${c.seats} seats",
                        trailing = { Text("${c.seats}", color = chipTextColor(t, isOn).copy(alpha = 0.7f), fontSize = 11.sp) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { content() }

/**
 * The mock's switch: one rounded, hairline-bordered 40 dp box, the chosen segment tinted with accent text, and a plain swap with no animation. The touch
 * targets are a layer of their own, 48 dp tall (the same pattern as the Home banner and the stepper), one selectable group.
 */
@Composable
private fun SegmentedSwitch(groups: List<PresetGroup>, shown: PresetGroup, onSelect: (PresetGroup) -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(18.dp)
    val ink = t.mono && t.isGlass
    val tint = if (ink) t.primaryStops.first() else t.accent.copy(alpha = 0.16f)
    Box(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 5.dp).height(48.dp).testTag("preset-segments")) {
        Row(Modifier.align(Alignment.Center).fillMaxWidth().height(40.dp).clip(shape).border(1.dp, t.accent.copy(alpha = 0.2f), shape)) {
            groups.forEach { g -> Box(Modifier.weight(1f).fillMaxHeight().then(if (g == shown) Modifier.background(tint) else Modifier)) }
        }
        Row(Modifier.fillMaxSize().selectableGroup()) {
            groups.forEach { g ->
                val on = g == shown
                Box(Modifier.weight(1f).fillMaxHeight().testTag(g.tag).selectable(on, role = Role.Tab) { onSelect(g) }, contentAlignment = Alignment.Center) {
                    Text(
                        g.label, Modifier.opticalCentred(14.5.sp), color = if (on) (if (ink) t.onPrimary else Contrast.ensure(t.accent, tint.compositeOver(t.bg))) else chipTextColor(t, false), fontSize = 14.5.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The one panel under the switch: hairline card, 12 dp inside. */
@Composable
private fun PresetPanel(content: @Composable () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 15.dp).testTag("preset-panel")
            .background(t.text.copy(alpha = 0.03f), shape).border(1.dp, t.accent.copy(alpha = 0.12f), shape).padding(12.dp),
    ) { content() }
}

@Composable
private fun ControlRow(label: String, modifier: Modifier = Modifier, pad: Dp = SidePad, leading: (@Composable () -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(horizontal = pad).then(modifier).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        Text(label, Modifier.weight(1f).padding(end = 12.dp), color = t.text, fontSize = 15.3.sp)
        content()
    }
}

/** Material's switch track is 52 dp wide; scaled to 0.82 it matches the mock's 42.7 x 24.4 dp but leaves the layout box full size, so it is moved out to the row's edge. */
private const val SWITCH_SCALE = 0.82f
private val SwitchShift = 52.dp * (1 - SWITCH_SCALE) / 2

/**
 * The mock's Together toggle: an accent track with a dark knob when on, its right edge on the row's margin. For screen readers the whole row is the
 * one toggle ("Together, Off, switch"): the row carries the tag [tag] and the click, the drawn Switch (tag "[tag]-track") only shows the state.
 */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String, pad: Dp = SidePad, leading: (@Composable () -> Unit)? = null) {
    val t = LocalSeatCueTokens.current
    ControlRow(label, Modifier.testTag(tag).toggleable(checked, role = Role.Switch, onValueChange = onChange), pad, leading) {
        Switch(
            checked, null, Modifier.graphicsLayer { scaleX = SWITCH_SCALE; scaleY = SWITCH_SCALE; translationX = SwitchShift.toPx() }.testTag("$tag-track"),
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
        StepButton(SymbolIcons.Remove, "Fewer seats", canDec, onDec, "seats-minus")
        // The value is read as "Seats needed, 2" and can be changed from TalkBack's actions menu, like the two buttons beside it.
        Text(
            value.toString(),
            Modifier.padding(horizontal = 4.dp).testTag("seats-needed").semantics {
                contentDescription = "Seats needed, $value"
                customActions = listOfNotNull(
                    if (canInc) CustomAccessibilityAction("More seats") { onInc(); true } else null,
                    if (canDec) CustomAccessibilityAction("Fewer seats") { onDec(); true } else null,
                )
            },
            color = t.text, fontSize = 15.3.sp, fontWeight = FontWeight.Bold,
        )
        StepButton(SymbolIcons.Add, "More seats", canInc, onInc, "seats-plus")
    }
}

@Composable
private fun StepButton(icon: ImageVector, name: String, enabled: Boolean, onClick: () -> Unit, tag: String) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).testTag(tag)
            .clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.5.dp).border(1.5.dp, t.accent.copy(alpha = 0.3f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp).testTag("$tag-icon"), tint = Contrast.ensure(t.accent, t.bg))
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
