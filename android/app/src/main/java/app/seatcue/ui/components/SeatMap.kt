package app.seatcue.ui.components

import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import app.seatcue.ui.theme.Contrast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.motion.rememberMotionEnabled
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlin.math.roundToInt

/** Test hook: called with "map" after every composition of [SeatMap] itself and "content" after every one of its content, so a test can prove a drag or pinch recomposes neither. */
@VisibleForTesting
internal var seatMapComposeProbe: ((String) -> Unit)? = null

/** [BOOKED_WANTED] is a booked seat the user marked: BookMyShow frees held seats at random, and those are the ones worth watching. */
internal enum class SeatState { FREE, BOOKED, WANTED, BOOKED_WANTED, MATCHED }

/** Matched beats everything; then a booked seat is booked, and booked and marked is [SeatState.BOOKED_WANTED]; then wanted; else free. */
internal fun seatState(seat: Seat, wanted: Set<String>, matched: Set<String>) = when {
    seat.id in matched -> SeatState.MATCHED
    !seat.available -> if (seat.id in wanted) SeatState.BOOKED_WANTED else SeatState.BOOKED
    seat.id in wanted -> SeatState.WANTED
    else -> SeatState.FREE
}

/** True for the states drawn with the wanted outline and tint. */
internal fun seatPaintsWantedLook(state: SeatState) = state == SeatState.WANTED || state == SeatState.BOOKED_WANTED

/** What screen readers and tests see: "G10 free|booked|wanted|matched", "G10 booked and wanted", or "G10 wheelchair" for a plain free wheelchair seat. */
internal fun seatDescription(seat: Seat, state: SeatState) = "${seat.id} " + when {
    state == SeatState.FREE && seat.accessible -> "wheelchair"
    state == SeatState.BOOKED_WANTED -> "booked and wanted"
    else -> state.name.lowercase()
}

internal sealed interface MapItem {
    data class Section(val name: String) : MapItem
    data class Row(val row: SeatRow) : MapItem
    data object Gap : MapItem
}

/**
 * Drawing order, top to bottom. The screen is beyond the LAST row in layout order (ruling R23), so rows are drawn in reverse:
 * the last data row sits right under the screen. A row with `spacerBefore` has the gap between it and the PREVIOUS row in
 * layout order; once reversed that neighbour is drawn after it, so the gap goes BELOW the flagged row (away from the screen).
 * Category names label the first row of each category run in drawing order.
 */
internal fun mapItems(layout: SeatLayout): List<MapItem> {
    val rows = layout.rows.asReversed()
    val items = ArrayList<MapItem>()
    rows.forEachIndexed { i, row ->
        if (i == 0 || row.category != rows[i - 1].category) layout.categoryNames[row.category]?.let { items += MapItem.Section(it.uppercase()) }
        items += MapItem.Row(row)
        if (row.spacerBefore && i < rows.lastIndex) items += MapItem.Gap
    }
    return items
}

/** What the map's pieces are measured in, as dp derived from the whole-pixel [MapMetrics]. */
private class DpDims(val cellW: Dp, val cellH: Dp, val labelW: Dp, val sectionH: Dp, val width: Dp, val labelSp: Float, val pills: Boolean, val pinned: Boolean = false)

/**
 * The mock's seat map (screens 4 and 7): the screen arc, rows beneath it in reverse layout order (see [mapItems]), the row's own letter on
 * both sides, 18.5 x 18.3 dp seats, and under it a legend. [marked] are the wanted seats; [matched] glow.
 *
 * Touch (the rule, see [seatMapGestures]): one finger that starts on a seat taps it, or drags a block that is marked ([onPaint] with true) or,
 * when the first seat was already marked, erased (false); a finger that starts anywhere else scrolls the page; two fingers pinch-zoom and pan
 * (when [zoomable]). A tap on a row letter calls [onRowTap] with the row's index in layout order. Taps and drags work at every zoom.
 * With [onClear] the legend row also offers "N marked · Clear" while seats are marked, and after a Clear (while [cleared] is the number of seats cleared) "Undo · cleared N", which calls [onUndo]. A drag shows a live rectangle that is drawn, not composed. The map opens fitted to the width (never above 1x) and zooms up to 2.5x.
 */
@Composable
fun SeatMap(
    layout: SeatLayout, marked: Set<String>, matched: Set<String>,
    onSeatTap: ((Seat) -> Unit)? = null, onRowTap: ((Int) -> Unit)? = null, onPaint: ((Set<String>, Boolean) -> Unit)? = null,
    zoomable: Boolean = true, modifier: Modifier = Modifier,
    reveal: Boolean = true, rippleFrom: Set<String> = matched, legend: Boolean = true, onClear: (() -> Unit)? = null,
    cleared: Int? = null, onUndo: (() -> Unit)? = null, readableLabels: Boolean = false, zoomControls: Boolean = false,
) {
    SideEffect { seatMapComposeProbe?.invoke("map") }
    val density = LocalDensity.current
    val items = remember(layout) { mapItems(layout) }
    val cols = remember(layout) { layout.rows.maxOfOrNull { it.seats.size } ?: 0 }
    // Readable labels: the map is drawn fitted (scaled down) to the screen, so the label size and room are worked out in content units to come out >= 10 sp on screen.
    val availDp = LocalConfiguration.current.screenWidthDp - 2 * app.seatcue.ui.kit.SidePad.value
    // Wide-hall mode (Create step 4): row letters are one pinned column outside the scaled map, the map opens at a readable zoom, zoom controls float over it.
    val wide = readableLabels && zoomControls
    val labelSp = remember(cols, availDp, readableLabels, wide) {
        when {
            wide -> maxOf(10.7f, 9f / openingScale(cols * SeatDims.CellW.value, availDp - WideCardPad.value * 2 - SeatDims.LabelW.value, SeatDims.CellH.value, WideMap.ReadablePitchDp, SeatDims.MaxScale))
            readableLabels -> readableLabelSp(cols, availDp)
            else -> 10.7f
        }
    }
    val metrics = remember(density, labelSp, readableLabels, wide) {
        when {
            wide -> MapMetrics(density, 0.dp, (labelSp * 1.2f + 10f).dp)
            readableLabels -> MapMetrics(density, maxOf(SeatDims.LabelW, (labelSp * 1.3f).dp), maxOf(SeatDims.SectionH, (labelSp * 1.2f + 10f).dp))
            else -> MapMetrics(density)
        }
    }
    val geo = remember(items, cols, metrics) { MapGeometry(items, cols, metrics, layout.rows.size) }
    val dims = remember(geo) { with(density) { DpDims(metrics.cellW.toDp(), metrics.cellH.toDp(), metrics.labelW.toDp(), metrics.sectionH.toDp(), geo.width.toDp(), labelSp, readableLabels, wide) } }
    val palette = rememberSeatPalette()
    val colourBlind = LocalAppearance.current.colourBlindSafe
    val glow = remember { Animatable(0.45f) }
    val motion = rememberMotionEnabled()
    val anyMatched = matched.isNotEmpty()
    LaunchedEffect(anyMatched, motion) {
        if (anyMatched && motion) glow.animateTo(0.45f, keyframes { durationMillis = 1500; 0.45f at 0; 1f at 600; 0.45f at 1500 })
    }
    // Rows cascade in once on first show: one clock for the whole map, each row derives its own progress from it in graphicsLayer.
    val revealing = reveal && motion
    val cascade = remember { Animatable(if (revealing) 0f else 1f) }
    LaunchedEffect(Unit) { if (revealing) cascade.animateTo(1f, tween(RevealMs, easing = LinearEasing)) }
    // Ripple from the matched seats, once per change of [rippleFrom]; rests at 1 (nothing drawn).
    val ripple = remember { Animatable(1f) }
    LaunchedEffect(rippleFrom, motion) {
        if (rippleFrom.isNotEmpty() && motion) { ripple.snapTo(0f); ripple.animateTo(1f, tween(RippleMs, easing = FastOutSlowInEasing)) }
    }

    // Zoom, pan and the drag rectangle are snapshot state read in layout / layer / draw only: a pinch or a drag never recomposes the map.
    val view = remember(layout) {
        MapView().also { v ->
            if (!wide) return@also
            v.openPitch = WideMap.ReadablePitchDp * density.density; v.cellH = geo.m.cellH.toFloat()
            // Open centred on the seats already wanted, else on the middle of the hall.
            var sum = 0f; var n = 0
            for (box in geo.boxes) box.row.seats.forEachIndexed { col, seat -> if (!seat.isGap && seat.id in marked) { sum += geo.seatsLeft(box) + col * geo.m.cellW + geo.m.cellW / 2f; n++ } }
            if (n > 0) v.focusX = sum / n
        }
    }
    val drag = remember { mutableStateOf<DragPreview?>(null) }
    val seatTap = rememberUpdatedState(onSeatTap); val rowTap = rememberUpdatedState(onRowTap)
    val paint = rememberUpdatedState(onPaint); val markedNow = rememberUpdatedState(marked)
    val callbacks = remember { MapCallbacks(seatTap, rowTap, paint, markedNow) }
    val interactive = zoomable || onSeatTap != null || onRowTap != null || onPaint != null
    val capPx = with(density) { (LocalConfiguration.current.screenHeightDp * 0.6f).dp.toPx() }

    val viewport: @Composable () -> Unit = {
        Layout(
            content = {
                Box {
                    MapContent(items, geo, dims, marked, matched, rippleFrom, palette, colourBlind, glow.asState(), ripple.asState(), cascade.asState(), onSeatTap, onRowTap)
                    DragOverlay(drag, Modifier.matchParentSize())
                }
            },
            modifier = Modifier.fillMaxWidth().clipToBounds()
                .then(if (interactive) Modifier.pointerInput(geo, zoomable, layout) { seatMapGestures(view, geo, layout, callbacks, zoomable, drag, edgeScroll = wide) } else Modifier),
        ) { measurables, c ->
            val p = measurables.single().measure(Constraints())
            val vw = (if (c.hasBoundedWidth) c.maxWidth else p.width).toFloat()
            val sizeChanged = vw != view.viewW || p.width.toFloat() != view.contentW
            view.viewW = vw
            view.contentW = p.width.toFloat(); view.contentH = p.height.toFloat(); view.capH = capPx
            if (wide && sizeChanged) view.sizesChanged()
            val s = view.scaleNow(zoomable)
            layout(view.viewW.roundToInt(), view.viewH(s).roundToInt()) {
                p.placeWithLayer(0, 0) {
                    scaleX = s; scaleY = s; transformOrigin = TransformOrigin(0f, 0f)
                    translationX = view.clampX(view.ox, s); translationY = view.clampY(view.oy, s)
                }
            }
        }
    }
    val legendLine: @Composable () -> Unit = {
        if (legend) SeatLegend(palette, marked.size, onClear, cleared, onUndo, accessible = remember(layout) { layout.rows.any { r -> r.seats.any { it.accessible } } })
    }
    Column(modifier.fillMaxWidth()) {
        if (wide) {
            WideMapCard(view, geo, zoomable, onRowTap, viewport)
            legendLine()
        } else {
            if (zoomControls && zoomable) ZoomBar(view)
            viewport()
            legendLine()
        }
    }
}

/** Content-unit font size (sp) that is >= 10.5 sp once the fitted map is scaled to [availDp]; two passes because the label column grows with the font. */
internal fun readableLabelSp(cols: Int, availDp: Float): Float {
    var sp = 10.7f
    repeat(2) {
        val labelW = maxOf(SeatDims.LabelW.value, sp * 1.3f)
        val fit = minOf(1f, availDp / (2 * labelW + cols * SeatDims.CellW.value))
        sp = maxOf(10.7f, 10.5f / fit)
    }
    return sp
}

@Composable
private fun MapContent(
    items: List<MapItem>, geo: MapGeometry, dims: DpDims, marked: Set<String>, matched: Set<String>, rippleFrom: Set<String>, palette: SeatPalette, colourBlind: Boolean,
    glow: State<Float>, ripple: State<Float>, cascade: State<Float>, onSeatTap: ((Seat) -> Unit)?, onRowTap: ((Int) -> Unit)?,
) {
    SideEffect { seatMapComposeProbe?.invoke("content") }
    val t = LocalSeatCueTokens.current
    val rowCount = remember(items) { items.count { it is MapItem.Row } }
    // A row only recomposes when its own marked seats change: an unchanged row gets the very same set back.
    val rowMarks = remember(items) { HashMap<String, Set<String>>() }
    var ordinal = 0
    Column(Modifier.width(dims.width), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenArc(t.accent, t.muted)
        items.forEach { item ->
            when (item) {
                is MapItem.Section -> Box(Modifier.fillMaxWidth().height(dims.sectionH), contentAlignment = Alignment.Center) {
                    if (dims.pills) Text(
                        item.name, Modifier.background(t.text.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(horizontal = (dims.labelSp * 0.6f).dp, vertical = (dims.labelSp * 0.15f).dp),
                        color = Contrast.ensure(t.muted, t.bg), fontSize = dims.labelSp.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
                    )
                    else Text(item.name, color = t.muted, fontSize = 10.7.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                }
                MapItem.Gap -> Spacer(Modifier.height(dims.cellH))
                is MapItem.Row -> {
                    val box = geo.boxes[ordinal]
                    SeatRowView(box, ordinal++, rowCount, geo, dims, rowSubset(rowMarks, item.row, marked), matched, rippleFrom, palette, colourBlind, glow, ripple, cascade, onSeatTap, onRowTap)
                }
            }
        }
    }
}

private fun rowSubset(cache: HashMap<String, Set<String>>, row: SeatRow, marked: Set<String>): Set<String> {
    val now = if (marked.isEmpty()) emptySet() else row.seats.asSequence().map { it.id }.filter { it in marked }.toSet()
    val before = cache[row.name]
    if (before == now) return before
    cache[row.name] = now
    return now
}

@Composable
private fun SeatRowView(
    box: RowBox, index: Int, rowCount: Int, geo: MapGeometry, dims: DpDims, marked: Set<String>, matched: Set<String>, rippleFrom: Set<String>,
    palette: SeatPalette, colourBlind: Boolean, glow: State<Float>, ripple: State<Float>, cascade: State<Float>,
    onSeatTap: ((Seat) -> Unit)?, onRowTap: ((Int) -> Unit)?,
) {
    val t = LocalSeatCueTokens.current
    val row = box.row
    val label = SeatSelection.rowLabel(row)
    // The row is marked as a whole when every seat of it is (the view model's toggleRow then unmarks it).
    val wholeRowMarked = row.seats.any { !it.isGap } && row.seats.all { it.isGap || it.id in marked }
    @Composable fun letter() = Box(
        Modifier.size(dims.labelW, dims.cellH).let {
            if (label == null) it
            else it.semantics(mergeDescendants = true) {
                contentDescription = "row $label"
                if (onRowTap != null) onClick(label = if (wholeRowMarked) "Unmark row $label" else "Mark row $label") { onRowTap(box.layoutIndex); true }
            }
        },
        contentAlignment = Alignment.Center,
    ) { if (label != null) Text(label, color = t.muted, fontSize = dims.labelSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
    val rise = with(LocalDensity.current) { 28.dp.toPx() }
    // The whole row is one graphics layer: ~800 seats never animate individually.
    Row(
        Modifier.width(dims.width).height(dims.cellH).graphicsLayer {
            val p = rowReveal(cascade.value, index, rowCount)
            if (p < 1f) { alpha = p; translationY = -(1f - p) * rise }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!dims.pinned) letter()
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
            row.seats.forEach { seat ->
                if (seat.isGap) { Spacer(Modifier.size(dims.cellW, dims.cellH)); return@forEach }
                val state = seatState(seat, marked, matched)
                val desc = seatDescription(seat, state)
                // Touch is the map's one handler; this node is what TalkBack and tests see and can click.
                val sem = Modifier.semantics {
                    contentDescription = desc
                    // Booked seats too: marking one is the point (BookMyShow frees held seats at random).
                    if (onSeatTap != null) onClick(label = if (seat.id in marked) "Stop watching ${seat.id}" else "Watch ${seat.id}") { onSeatTap(seat); true }
                }
                // Only matched seats read the animated glow, so the pulse redraws just those.
                Box(Modifier.size(dims.cellW, dims.cellH).then(sem).seatDrawing(seat, state, palette, colourBlind, seatGlow(state, glow), if (seat.id in rippleFrom) ripple else null))
            }
        }
        if (!dims.pinned) letter()
    }
}

internal enum class Decoration { STRIKE, DOT, RING }

/** Shapes drawn on top of colour: booked always has its bar, also when marked; wanted gets a dot and matched a ring in colour-blind or high-contrast mode. */
internal fun seatDecorations(state: SeatState, colourBlind: Boolean, highContrast: Boolean): Set<Decoration> = when (state) {
    SeatState.BOOKED -> setOf(Decoration.STRIKE)
    SeatState.BOOKED_WANTED -> if (colourBlind || highContrast) setOf(Decoration.STRIKE, Decoration.DOT) else setOf(Decoration.STRIKE)
    SeatState.WANTED -> if (colourBlind || highContrast) setOf(Decoration.DOT) else emptySet()
    SeatState.MATCHED -> if (colourBlind || highContrast) setOf(Decoration.RING) else emptySet()
    SeatState.FREE -> emptySet()
}

/** The animated glow is handed only to matched seats; everyone else gets null and so never observes it. */
internal fun seatGlow(state: SeatState, glow: State<Float>): State<Float>? = if (state == SeatState.MATCHED) glow else null

internal const val RevealMs = 600
internal const val RevealRowMs = 250
internal const val RippleMs = 900

/**
 * Progress 0..1 of row [index] (0 = nearest the screen) when the whole cascade is at [t] (0..1 over [RevealMs]). Rows start
 * evenly spread so the last one begins at RevealMs - RevealRowMs and every row has finished exactly when the cascade ends.
 */
internal fun rowReveal(t: Float, index: Int, rowCount: Int): Float {
    val delay = if (rowCount <= 1) 0f else (RevealMs - RevealRowMs) * index.toFloat() / (rowCount - 1)
    return FastOutSlowInEasing.transform(((t * RevealMs - delay) / RevealRowMs).coerceIn(0f, 1f))
}
