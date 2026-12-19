package app.seatcue.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import app.seatcue.ui.kit.icons.SymbolIcons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.stateDescription
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import app.seatcue.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.Seat
import app.seatcue.data.SeatColours
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens

internal class SeatPalette(
    val outline: Color, val bookedFill: Color, val strike: Color, val wantedFill: Color, val wantedEdge: Color,
    val matchedFill: Color, val matchedEdge: Color, val glow: Color, val ink: Color, val highContrast: Boolean,
)

@Composable
internal fun rememberSeatPalette(): SeatPalette {
    val t = LocalSeatCueTokens.current
    val hc = LocalAppearance.current.seatColours == SeatColours.HIGH_CONTRAST
    return remember(t, hc) {
        if (hc) SeatPalette(t.text, t.text.copy(alpha = 0.22f), t.text, t.text, t.text, t.text, t.text, t.text, t.bg, true)
        else SeatPalette(t.accent.copy(alpha = 0.55f), t.text.copy(alpha = 0.13f), t.text.copy(alpha = 0.35f), t.accent.copy(alpha = 0.25f), t.accent,
            t.accent, t.accent, t.accent, t.onPrimary, false)
    }
}

/** The screen arc and its "SCREEN" label (mock: a 3 dp half-ellipse about 85% as wide as the map, glowing upward). */
@Composable
internal fun ScreenArc(accent: Color, muted: Color) {
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Screen" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(SeatDims.ArcH)) {
            val w = size.width * 0.85f
            val left = (size.width - w) / 2f
            val top = 6.dp.toPx()
            val oval = Size(w, 36.dp.toPx())
            // The mock's soft upward glow, as three widening, fainter strokes.
            drawArc(accent.copy(alpha = 0.07f), 180f, 180f, false, Offset(left, top), oval, style = Stroke(16.dp.toPx(), cap = StrokeCap.Round))
            drawArc(accent.copy(alpha = 0.10f), 180f, 180f, false, Offset(left, top), oval, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            drawArc(accent.copy(alpha = 0.16f), 180f, 180f, false, Offset(left, top), oval, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
            drawArc(accent, 180f, 180f, false, Offset(left, top), oval, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        Box(Modifier.height(SeatDims.ScreenLabelH), contentAlignment = Alignment.TopCenter) {
            Text("SCREEN", color = muted, fontSize = 10.7.sp, letterSpacing = 3.sp)
        }
    }
}

/**
 * "free / booked / wanted" under the map (mock: swatches 13.7 x 12.2 dp, 11.4 sp muted text, 12 dp apart). No "matched" item, centred.
 *
 * When the map can be cleared ([onClear]) the row is [ClearableLegend]: the legend at the start, and while [markedCount] seats are marked
 * "<N> marked · Clear" pinned to the end, an accent text button with a 48 dp touch target. After a Clear that button is "Undo · cleared <N>" (an undo icon
 * and accent text, same place and size) until the undo times out or is used.
 */
@Composable
internal fun SeatLegend(p: SeatPalette, markedCount: Int = 0, onClear: (() -> Unit)? = null, cleared: Int? = null, onUndo: (() -> Unit)? = null, accessible: Boolean = false) {
    if (onClear != null) { ClearableLegend(p, markedCount, onClear, cleared, onUndo, accessible); return }
    Row(
        Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) { LegendItems(p, accessible) }
}

@Composable
private fun LegendItems(p: SeatPalette, accessible: Boolean = false) {
    val t = LocalSeatCueTokens.current
    val freeEdge = if (p.highContrast) p.outline else t.accent
    val wantedFill = if (p.highContrast) p.wantedFill else t.accent.copy(alpha = 0.30f)
    (listOf("free", "booked", "wanted") + listOfNotNull("accessible".takeIf { accessible })).forEach { label ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(13.7.dp, 12.2.dp).testTag("legend-swatch-$label"), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = CornerRadius(3.dp.toPx())
                // The mock's legend swatches: free = a full-colour border (the seats' own is dimmer), wanted = a .30 fill (the seats' is .25).
                when (label) {
                    "free" -> drawRoundRect(freeEdge, cornerRadius = r, style = Stroke(1.5.dp.toPx()))
                    "booked" -> drawRoundRect(p.bookedFill, cornerRadius = r)
                    "accessible" -> drawRoundRect(freeEdge, cornerRadius = r, style = Stroke(1.5.dp.toPx()))
                    else -> { drawRoundRect(wantedFill, cornerRadius = r); drawRoundRect(p.wantedEdge, cornerRadius = r, style = Stroke(1.5.dp.toPx())) }
                }
            }
            // the state's own cue inside the swatch, so it is not told by colour alone
            when (label) {
                "wanted" -> Icon(SymbolIcons.Check, null, Modifier.size(10.dp), tint = Contrast.ensure(t.accent, t.bg))
                "accessible" -> Icon(SymbolIcons.Accessible, null, Modifier.size(11.dp), tint = Contrast.ensure(t.muted, t.bg))
            }
            }
            Spacer(Modifier.width(4.6.dp))
            Text(label, color = t.muted, fontSize = 11.4.sp)
        }
    }
}

private enum class LegendPart { Legend, Button, Widest, WidestUndo }

/**
 * The legend row of a map that can be cleared. The legend stays where it is whether or not seats are marked, and "Clear" is pinned to the end of the
 * row. Whether the button fits beside the legend is worked out for the widest label it can have (a 3-digit count) and never from the real count, so
 * the row is as tall with 1 mark as with 999 and the page below does not move as marks come and go. Beside the legend it is 48 dp tall; when it does
 * not fit (large text, a narrow screen) it goes on a line of its own under the legend, still at the end, and that line is kept (empty) while nothing is marked.
 */
@Composable
private fun ClearableLegend(p: SeatPalette, markedCount: Int, onClear: () -> Unit, cleared: Int?, onUndo: (() -> Unit)?, accessible: Boolean = false) {
    val widest = "9".repeat(maxOf(3, markedCount.toString().length))
    val widestCleared = "9".repeat(maxOf(3, cleared?.toString()?.length ?: 0))
    val context = LocalContext.current
    Layout(
        content = {
            Row(Modifier.layoutId(LegendPart.Legend), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { LegendItems(p, accessible) }
            // measured, never placed: only how wide the button can get
            Row(Modifier.layoutId(LegendPart.Widest).clearAndSetSemantics { }.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MarkedPrefix(widest); ClearWord()
            }
            Row(Modifier.layoutId(LegendPart.WidestUndo).clearAndSetSemantics { }.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) { UndoLabel(widestCleared) }
            if (cleared != null && onUndo != null) {
                val seats = "$cleared ${if (cleared == 1) "seat" else "seats"}"
                val undoFocus = remember { FocusRequester() }
                LaunchedEffect(cleared) { if (context.touchExplorationOn()) undoFocus.requestFocus() }
                Row(
                    // canFocus: a clickable takes focus only from a keyboard, and TalkBack is in touch mode
                    Modifier.layoutId(LegendPart.Button).heightIn(min = 48.dp).focusRequester(undoFocus).focusProperties { canFocus = true }
                        .clickable(role = Role.Button, onClick = onUndo).padding(start = 6.dp).testTag("legend-undo")
                        .semantics(mergeDescendants = true) { contentDescription = "Undo clearing $seats"; liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) { UndoLabel("$cleared") }
            } else if (markedCount > 0) {
                Row(
                    Modifier.layoutId(LegendPart.Button).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClear).padding(start = 6.dp).testTag("clear-marks")
                        .semantics(mergeDescendants = true) { contentDescription = "Clear $markedCount marked ${if (markedCount == 1) "seat" else "seats"}" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // "Clear" is measured first and whole; if the row were ever too narrow for all of it, the count is what gives
                    MarkedPrefix("$markedCount", Modifier.weight(1f, fill = false)); ClearWord()
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, c ->
        val w = c.maxWidth
        val gap = 8.dp.roundToPx(); val buttonH = 48.dp.roundToPx(); val top = 9.dp.roundToPx()
        val legend = measurables.first { it.layoutId == LegendPart.Legend }.measure(Constraints(maxWidth = w))
        // the room for the wider of the two labels, whichever is showing (or none), so the row is as tall before a Clear, during Undo and after it
        val widestW = maxOf(measurables.first { it.layoutId == LegendPart.Widest }.measure(Constraints()).width, measurables.first { it.layoutId == LegendPart.WidestUndo }.measure(Constraints()).width)
        val button = measurables.firstOrNull { it.layoutId == LegendPart.Button }?.measure(Constraints(maxWidth = w))
        val beside = legend.width + gap + widestW <= w
        val height = if (beside) maxOf(buttonH, legend.height) else top + legend.height + buttonH
        layout(w, height) {
            if (beside) {
                legend.placeRelative(0, (height - legend.height) / 2)
                button?.placeRelative(w - button.width, (height - button.height) / 2)
            } else {
                legend.placeRelative(0, top)
                button?.placeRelative(w - button.width, top + legend.height + (buttonH - button.height) / 2)
            }
        }
    }
}

@Composable
private fun MarkedPrefix(count: String, modifier: Modifier = Modifier) =
    Text("$count marked · ", modifier, color = LocalSeatCueTokens.current.muted, fontSize = 11.4.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** "Undo · cleared 14": the undo icon and the words, one line (a long count gives way before "Undo" does). */
@Composable
private fun UndoLabel(count: String) {
    val t = LocalSeatCueTokens.current
    val colour = Contrast.ensure(t.accent, t.bg)
    Icon(painterResource(R.drawable.ic_undo), null, Modifier.size(12.dp), tint = colour)
    Spacer(Modifier.width(3.dp))
    Text("Undo · cleared $count", color = colour, fontSize = 11.4.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** TalkBack, not just any accessibility service (a password manager or keyboard helper is "enabled" too and must not have the focus moved). */
private fun Context.touchExplorationOn() = (getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true

@Composable
private fun ClearWord() {
    val t = LocalSeatCueTokens.current
    Text("Clear", color = Contrast.ensure(t.accent, t.bg), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

/** The live rectangle while a block is dragged: tinted and solid to mark, outlined and dashed to erase. Read at draw time, so it follows the finger without recomposing. */
@Composable
internal fun DragOverlay(drag: State<DragPreview?>, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    Canvas(modifier) {
        val d = drag.value ?: return@Canvas
        val tl = Offset(d.left, d.top); val sz = Size(d.right - d.left, d.bottom - d.top)
        val r = CornerRadius(4.dp.toPx())
        if (d.mark) {
            drawRoundRect(t.accent.copy(alpha = 0.22f), tl, sz, r)
            drawRoundRect(t.accent, tl, sz, r, style = Stroke(2.dp.toPx()))
        } else {
            drawRoundRect(t.text.copy(alpha = 0.10f), tl, sz, r)
            drawRoundRect(t.text, tl, sz, r, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
        }
    }
}

/** The seat body and wheelchair paths are built once per size ([drawWithCache]); [glow] and [ripple] are read only by the seats given them, in the draw phase. */
internal fun Modifier.seatDrawing(seat: Seat, state: SeatState, p: SeatPalette, colourBlind: Boolean, glow: State<Float>?, ripple: State<Float>?) = drawWithCache {
    val w = SeatDims.SeatW.toPx(); val h = SeatDims.SeatH.toPx()
    val tl = Offset((size.width - w) / 2f, (size.height - h) / 2f)
    val centre = Offset(tl.x + w / 2f, tl.y + h / 2f)
    val top = CornerRadius(4.6.dp.toPx()); val bottom = CornerRadius(3.dp.toPx())
    val body = Path().apply { addRoundRect(RoundRect(tl.x, tl.y, tl.x + w, tl.y + h, top, top, bottom, bottom)) }
    val u = 1.dp.toPx()
    val chair = if (seat.accessible) Path().apply {
        moveTo(centre.x - 1.5f * u, centre.y - 3f * u); lineTo(centre.x - 1.5f * u, centre.y + 1.5f * u)
        lineTo(centre.x + 3.5f * u, centre.y + 1.5f * u); lineTo(centre.x + 4.5f * u, centre.y + 5f * u)
    } else null
    val chairColor = if (state == SeatState.MATCHED || (state == SeatState.WANTED && p.highContrast)) p.ink else p.outline.copy(alpha = 1f)
    val stroke = Stroke(1.5.dp.toPx()); val freeStroke = if (p.highContrast) Stroke(2.dp.toPx()) else stroke
    val ringStroke = Stroke(2.dp.toPx()); val chairStroke = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round)
    val deco = seatDecorations(state, colourBlind, p.highContrast)
    val glowR = 14.dp.toPx()
    val rippleStroke = Stroke(2.dp.toPx()); val rippleR0 = 6.dp.toPx(); val rippleR1 = 40.dp.toPx()
    val barInset = 3.dp.toPx(); val barTop = 6.dp.toPx(); val barH = 1.5.dp.toPx()
    onDrawBehind {
        when (state) {
            SeatState.FREE -> drawPath(body, p.outline, style = freeStroke)
            SeatState.BOOKED -> {
                drawPath(body, p.bookedFill)
                // The bar inside is the colour-independent cue: a free seat is an outline, a booked one is filled and barred.
                if (Decoration.STRIKE in deco) drawRect(p.strike, Offset(tl.x + barInset, tl.y + barTop), Size(w - 2 * barInset, barH))
            }
            SeatState.BOOKED_WANTED -> {
                // Marked and still booked: the booked fill and bar, under the wanted tint and outline, so it reads as watched.
                drawPath(body, p.bookedFill); drawPath(body, p.wantedFill); drawPath(body, p.wantedEdge, style = stroke)
                if (Decoration.STRIKE in deco) drawRect(if (p.highContrast) p.ink else p.strike, Offset(tl.x + barInset, tl.y + barTop), Size(w - 2 * barInset, barH))
                if (Decoration.DOT in deco) drawCircle(if (p.highContrast) p.ink else p.wantedEdge, 2.5.dp.toPx(), Offset(centre.x, centre.y + 3.dp.toPx()))
            }
            SeatState.WANTED -> {
                drawPath(body, p.wantedFill); drawPath(body, p.wantedEdge, style = stroke)
                if (Decoration.DOT in deco) drawCircle(if (p.highContrast) p.ink else p.wantedEdge, 3.dp.toPx(), centre)
            }
            SeatState.MATCHED -> {
                val g = glow?.value ?: 0.45f
                drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.85f * g), Color.Transparent), centre, glowR * (0.7f + 0.3f * g)), glowR, centre)
                drawPath(body, p.matchedFill)
                if (Decoration.RING in deco) drawCircle(p.ink, 5.5.dp.toPx(), centre, style = ringStroke) else drawPath(body, p.matchedEdge, style = stroke)
            }
        }
        if (chair != null) {
            drawCircle(chairColor, 1.4f * u, Offset(centre.x - 1.5f * u, centre.y - 5f * u))
            drawPath(chair, chairColor, style = chairStroke)
            drawArc(chairColor, 40f, 250f, false, Offset(centre.x - 5f * u, centre.y - 1.5f * u), Size(7f * u, 7f * u), style = chairStroke)
        }
        val r = ripple?.value ?: 1f
        if (r < 1f) drawCircle(p.glow.copy(alpha = 0.7f * (1f - r)), rippleR0 + (rippleR1 - rippleR0) * r, centre, style = rippleStroke)
    }
}

/**
 * "−  +  Fit" above the map (pinch still works): 48 dp touch targets with 18 dp icons. The zoom is reported to screen readers (and tests) as "Zoom 125%"
 * (100% = fitted), read when the semantics are built, so a zoom never recomposes the bar.
 */
@Composable
internal fun ZoomBar(view: MapView) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("zoom-bar").semantics(mergeDescendants = false) { stateDescription = "Zoom ${view.zoomPercent()}%" },
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable fun button(tag: String, name: String, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
            Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).testTag(tag).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) { content() }
        button("zoom-out", "Zoom out", { view.zoomBy(1 / 1.25f) }) { Icon(SymbolIcons.Remove, null, Modifier.size(18.dp), tint = ink) }
        button("zoom-in", "Zoom in", { view.zoomBy(1.25f) }) { Icon(SymbolIcons.Add, null, Modifier.size(18.dp), tint = ink) }
        button("zoom-fit", "Fit the map to the screen", { view.fitToWidth() }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(SymbolIcons.FitScreen, null, Modifier.size(18.dp), tint = ink)
                Text("Fit", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
