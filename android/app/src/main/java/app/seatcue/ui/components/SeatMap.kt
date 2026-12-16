package app.seatcue.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.data.SeatColours
import app.seatcue.ui.motion.rememberMotionEnabled
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlin.math.roundToInt

internal enum class SeatState { FREE, BOOKED, WANTED, MATCHED }

/** Matched beats everything; a seat that is booked shows booked even if wanted (it can no longer be had); then wanted; else free. */
internal fun seatState(seat: Seat, wanted: Set<String>, matched: Set<String>) = when {
    seat.id in matched -> SeatState.MATCHED
    !seat.available -> SeatState.BOOKED
    seat.id in wanted -> SeatState.WANTED
    else -> SeatState.FREE
}

/** What screen readers and tests see: "G10 free|booked|wanted|matched", or "G10 wheelchair" for a plain free wheelchair seat. */
internal fun seatDescription(seat: Seat, state: SeatState) =
    "${seat.id} " + if (state == SeatState.FREE && seat.accessible) "wheelchair" else state.name.lowercase()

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

private val Cell = 48.dp
private val LabelW = 32.dp
private val SeatW = 32.dp
private val SeatH = 28.dp
private const val MaxScale = 2f

private class SeatPalette(
    val outline: Color, val bookedFill: Color, val strike: Color, val wantedFill: Color, val wantedEdge: Color,
    val matchedFill: Color, val matchedEdge: Color, val glow: Color, val ink: Color, val highContrast: Boolean,
)

@Composable
private fun rememberSeatPalette(): SeatPalette {
    val t = LocalSeatCueTokens.current
    val hc = LocalAppearance.current.seatColours == SeatColours.HIGH_CONTRAST
    return remember(t, hc) {
        if (hc) SeatPalette(t.text, t.text.copy(alpha = 0.22f), t.text, t.text, t.text, t.text, t.text, t.text, t.bg, true)
        else SeatPalette(t.accent.copy(alpha = 0.55f), t.text.copy(alpha = 0.13f), t.text.copy(alpha = 0.35f), t.accent.copy(alpha = 0.25f), t.accent,
            t.accent, t.accent, t.accent, t.onPrimary, false)
    }
}

/**
 * Screen arc at the top, rows beneath it in reverse layout order (see [mapItems]), row labels on both sides, seats left to
 * right in data order. Seats are 48 dp cells; the whole map pinch-zooms (2 fingers) and pans (once zoomed). It opens fitted to
 * the width, never above 1x until the user zooms in.
 *
 * Tap approach: a seat is only tappable once the map is at >= 1x, where each cell is a full 48 dp on screen; zoomed out (a
 * 40-seat row on a phone) seats are look-only and the user pinches in. Row labels stay tappable at every zoom (a whole row is a
 * big target and the only practical way to pick a row on a zoomed-out map). Booked seats and gaps are never tappable.
 */
@Composable
fun SeatMap(
    layout: SeatLayout, wanted: Set<String>, matched: Set<String>,
    onSeatTap: ((Seat) -> Unit)? = null, onRowTap: ((SeatRow) -> Unit)? = null, modifier: Modifier = Modifier,
    reveal: Boolean = true, rippleFrom: Set<String> = matched,
) {
    val items = remember(layout) { mapItems(layout) }
    val cols = remember(layout) { layout.rows.maxOfOrNull { it.seats.size } ?: 0 }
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
    val density = LocalDensity.current
    val naturalW = LabelW * 2 + Cell * cols

    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds()) {
        val viewW = constraints.maxWidth
        val naturalPx = with(density) { naturalW.toPx() }
        val fit = if (naturalPx > 0f && viewW > 0) minOf(1f, viewW / naturalPx) else 1f
        var userScale by remember { mutableFloatStateOf(0f) }          // 0 = not zoomed yet: fitted
        var offset by remember { mutableStateOf(Offset.Zero) }
        val scale = (if (userScale == 0f) fit else userScale).coerceIn(fit, maxOf(MaxScale, fit))
        val tapEnabled = scale >= 0.999f
        val sizes = remember { floatArrayOf(0f, 0f, 0f) }                // content w, content h, view h (px)

        fun clamp(o: Offset, s: Float): Offset {
            fun axis(v: Float, content: Float, view: Float) = if (content * s <= view) (view - content * s) / 2f else v.coerceIn(view - content * s, 0f)
            return Offset(axis(o.x, sizes[0], viewW.toFloat()), axis(o.y, sizes[1], sizes[2]))
        }

        val state = rememberTransformableState { zoomChange, panChange, _ ->
            val next = (scale * zoomChange).coerceIn(fit, maxOf(MaxScale, fit))
            val centre = Offset(viewW / 2f, sizes[2] / 2f)
            offset = clamp((offset - centre) * (next / scale) + centre + panChange, next)
            userScale = next
        }
        Layout(
            content = { MapContent(items, naturalW.value, wanted, matched, rippleFrom, palette, colourBlind, glow.asState(), ripple.asState(), cascade.asState(), tapEnabled, onSeatTap, onRowTap) },
            modifier = Modifier.transformable(state, canPan = { scale > fit + 0.001f }),
        ) { measurables, c ->
            val p = measurables.single().measure(Constraints())
            val h = (p.height * scale).roundToInt().coerceAtMost(c.maxHeight)
            sizes[0] = p.width.toFloat(); sizes[1] = p.height.toFloat(); sizes[2] = h.toFloat()
            val o = clamp(offset, scale)
            layout(viewW, h) {
                p.placeWithLayer(o.x.roundToInt(), o.y.roundToInt()) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
            }
        }
    }
}

@Composable
private fun MapContent(
    items: List<MapItem>, naturalWidthDp: Float, wanted: Set<String>, matched: Set<String>, rippleFrom: Set<String>, palette: SeatPalette, colourBlind: Boolean,
    glow: State<Float>, ripple: State<Float>, cascade: State<Float>, tapEnabled: Boolean, onSeatTap: ((Seat) -> Unit)?, onRowTap: ((SeatRow) -> Unit)?,
) {
    val t = LocalSeatCueTokens.current
    val rowCount = remember(items) { items.count { it is MapItem.Row } }
    var rowIndex = 0
    Column(Modifier.width(naturalWidthDp.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenArc(t.accent, t.muted)
        items.forEach { item ->
            when (item) {
                is MapItem.Section -> Text(
                    item.name, color = t.muted, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.height(28.dp), textAlign = TextAlign.Center,
                )
                MapItem.Gap -> Spacer(Modifier.height(Cell / 2))
                is MapItem.Row -> SeatRowView(item.row, rowIndex++, rowCount, naturalWidthDp, wanted, matched, rippleFrom, palette, colourBlind, glow, ripple, cascade, tapEnabled, onSeatTap, onRowTap)
            }
        }
    }
}

@Composable
private fun ScreenArc(accent: Color, muted: Color) {
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Screen" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            val inset = 24.dp.toPx()
            val w = size.width - 2 * inset
            val path = Path().apply {
                moveTo(inset, size.height - 4.dp.toPx())
                quadraticTo(size.width / 2f, -size.height * 0.35f, inset + w, size.height - 4.dp.toPx())
            }
            drawPath(path, accent.copy(alpha = 0.25f), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            drawPath(path, accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        Text("SCREEN", color = muted, fontSize = 10.sp, letterSpacing = 3.sp, modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun SeatRowView(
    row: SeatRow, index: Int, rowCount: Int, naturalWidthDp: Float, wanted: Set<String>, matched: Set<String>, rippleFrom: Set<String>,
    palette: SeatPalette, colourBlind: Boolean, glow: State<Float>, ripple: State<Float>, cascade: State<Float>,
    tapEnabled: Boolean, onSeatTap: ((Seat) -> Unit)?, onRowTap: ((SeatRow) -> Unit)?,
) {
    val none = remember { MutableInteractionSource() }
    val t = LocalSeatCueTokens.current
    @Composable fun label(exposed: Boolean) = Box(
        Modifier.size(LabelW, Cell)
            .let { if (onRowTap != null) it.clickable(none, null) { onRowTap(row) } else it }
            .let { if (exposed) it.semantics { contentDescription = "row ${row.code}" } else it.clearAndSetSemantics { } },
        contentAlignment = Alignment.Center,
    ) { Text(row.code, color = t.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
    val rise = with(LocalDensity.current) { 28.dp.toPx() }
    // The whole row is one graphics layer: ~800 seats never animate individually.
    Row(
        Modifier.width(naturalWidthDp.dp).graphicsLayer {
            val p = rowReveal(cascade.value, index, rowCount)
            if (p < 1f) { alpha = p; translationY = -(1f - p) * rise }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        label(true)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
            row.seats.forEach { seat ->
                if (seat.isGap) { Spacer(Modifier.size(Cell)); return@forEach }
                val state = seatState(seat, wanted, matched)
                val selectable = onSeatTap != null && seat.available
                val desc = seatDescription(seat, state)
                val base = Modifier.size(Cell).semantics { contentDescription = desc }
                // Touch is gated by zoom; the semantics click (TalkBack, tests) works at any zoom.
                val interact = when {
                    !selectable -> base
                    tapEnabled -> base.clickable(none, null, onClickLabel = "Select ${seat.id}") { onSeatTap?.invoke(seat) }
                    else -> base.semantics { onClick(label = "Select ${seat.id}") { onSeatTap?.invoke(seat); true } }
                }
                // Only matched seats read the animated glow, so the pulse redraws just those.
                Box(interact.seatDrawing(seat, state, palette, colourBlind, seatGlow(state, glow), if (seat.id in rippleFrom) ripple else null))
            }
        }
        label(false)
    }
}

internal enum class Decoration { STRIKE, DOT, RING }

/** Shapes drawn on top of colour: booked always strikes; wanted gets a dot and matched a ring in colour-blind or high-contrast mode. */
internal fun seatDecorations(state: SeatState, colourBlind: Boolean, highContrast: Boolean): Set<Decoration> = when (state) {
    SeatState.BOOKED -> setOf(Decoration.STRIKE)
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

/** The seat body and wheelchair paths are built once per size ([drawWithCache]); [glow] and [ripple] are read only by the seats given them, in the draw phase. */
private fun Modifier.seatDrawing(seat: Seat, state: SeatState, p: SeatPalette, colourBlind: Boolean, glow: State<Float>?, ripple: State<Float>?) = drawWithCache {
    val w = SeatW.toPx(); val h = SeatH.toPx()
    val tl = Offset((size.width - w) / 2f, (size.height - h) / 2f)
    val centre = Offset(tl.x + w / 2f, tl.y + h / 2f)
    val body = Path().apply {
        addRoundRect(RoundRect(tl.x, tl.y, tl.x + w, tl.y + h, CornerRadius(9.dp.toPx()), CornerRadius(9.dp.toPx()), CornerRadius(4.dp.toPx()), CornerRadius(4.dp.toPx())))
    }
    val u = 1.dp.toPx()
    val chair = if (seat.accessible) Path().apply {
        moveTo(centre.x - 1.5f * u, centre.y - 3f * u); lineTo(centre.x - 1.5f * u, centre.y + 1.5f * u)
        lineTo(centre.x + 3.5f * u, centre.y + 1.5f * u); lineTo(centre.x + 4.5f * u, centre.y + 5f * u)
    } else null
    val chairColor = if (state == SeatState.MATCHED || (state == SeatState.WANTED && p.highContrast)) p.ink else p.outline.copy(alpha = 1f)
    val stroke = Stroke(1.5.dp.toPx()); val freeStroke = if (p.highContrast) Stroke(2.dp.toPx()) else stroke
    val ringStroke = Stroke(2.dp.toPx()); val chairStroke = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
    val deco = seatDecorations(state, colourBlind, p.highContrast)
    val glowR = 24.dp.toPx()
    val rippleStroke = Stroke(2.dp.toPx()); val rippleR0 = 8.dp.toPx(); val rippleR1 = 64.dp.toPx()
    onDrawBehind {
        when (state) {
            SeatState.FREE -> drawPath(body, p.outline, style = freeStroke)
            SeatState.BOOKED -> {
                drawPath(body, p.bookedFill)
                drawLine(p.strike, Offset(tl.x + 5.dp.toPx(), centre.y), Offset(tl.x + w - 5.dp.toPx(), centre.y), 2.dp.toPx(), StrokeCap.Round)
            }
            SeatState.WANTED -> {
                drawPath(body, p.wantedFill); drawPath(body, p.wantedEdge, style = stroke)
                if (Decoration.DOT in deco) drawCircle(if (p.highContrast) p.ink else p.wantedEdge, 4.dp.toPx(), centre)
            }
            SeatState.MATCHED -> {
                val g = glow?.value ?: 0.45f
                drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.85f * g), Color.Transparent), centre, glowR * (0.7f + 0.3f * g)), glowR, centre)
                drawPath(body, p.matchedFill)
                if (Decoration.RING in deco) drawCircle(p.ink, 8.dp.toPx(), centre, style = ringStroke) else drawPath(body, p.matchedEdge, style = stroke)
            }
        }
        if (chair != null) {
            drawCircle(chairColor, 1.8f * u, Offset(centre.x - 1.5f * u, centre.y - 5.5f * u))
            drawPath(chair, chairColor, style = chairStroke)
            drawArc(chairColor, 40f, 250f, false, Offset(centre.x - 5.5f * u, centre.y - 1.5f * u), Size(8f * u, 8f * u), style = chairStroke)
        }
        val r = ripple?.value ?: 1f
        if (r < 1f) drawCircle(p.glow.copy(alpha = 0.7f * (1f - r)), rippleR0 + (rippleR1 - rippleR0) * r, centre, style = rippleStroke)
    }
}
