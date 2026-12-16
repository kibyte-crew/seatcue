package app.seatcue.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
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
) {
    val items = remember(layout) { mapItems(layout) }
    val cols = remember(layout) { layout.rows.maxOfOrNull { it.seats.size } ?: 0 }
    val palette = rememberSeatPalette()
    val colourBlind = LocalAppearance.current.colourBlindSafe
    val glow = remember { Animatable(0.45f) }
    val pulse = rememberMotionAllowed()
    val anyMatched = matched.isNotEmpty()
    LaunchedEffect(anyMatched, pulse) {
        if (anyMatched && pulse) glow.animateTo(0.45f, keyframes { durationMillis = 1500; 0.45f at 0; 1f at 600; 0.45f at 1500 })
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
            content = { MapContent(items, naturalW.value, wanted, matched, palette, colourBlind, glow.asState(), tapEnabled, onSeatTap, onRowTap) },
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
    items: List<MapItem>, naturalWidthDp: Float, wanted: Set<String>, matched: Set<String>, palette: SeatPalette, colourBlind: Boolean,
    glow: State<Float>, tapEnabled: Boolean, onSeatTap: ((Seat) -> Unit)?, onRowTap: ((SeatRow) -> Unit)?,
) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.width(naturalWidthDp.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenArc(t.accent, t.muted)
        items.forEach { item ->
            when (item) {
                is MapItem.Section -> Text(
                    item.name, color = t.muted, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.height(28.dp), textAlign = TextAlign.Center,
                )
                MapItem.Gap -> Spacer(Modifier.height(Cell / 2))
                is MapItem.Row -> SeatRowView(item.row, naturalWidthDp, wanted, matched, palette, colourBlind, glow, tapEnabled, onSeatTap, onRowTap)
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
    row: SeatRow, naturalWidthDp: Float, wanted: Set<String>, matched: Set<String>, palette: SeatPalette, colourBlind: Boolean,
    glow: State<Float>, tapEnabled: Boolean, onSeatTap: ((Seat) -> Unit)?, onRowTap: ((SeatRow) -> Unit)?,
) {
    val none = remember { MutableInteractionSource() }
    val t = LocalSeatCueTokens.current
    @Composable fun label(exposed: Boolean) = Box(
        Modifier.size(LabelW, Cell)
            .let { if (onRowTap != null) it.clickable(none, null) { onRowTap(row) } else it }
            .let { if (exposed) it.semantics { contentDescription = "row ${row.code}" } else it.clearAndSetSemantics { } },
        contentAlignment = Alignment.Center,
    ) { Text(row.code, color = t.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
    Row(Modifier.width(naturalWidthDp.dp), verticalAlignment = Alignment.CenterVertically) {
        label(true)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
            row.seats.forEach { seat ->
                if (seat.isGap) { Spacer(Modifier.size(Cell)); return@forEach }
                val state = seatState(seat, wanted, matched)
                val tappable = tapEnabled && onSeatTap != null && seat.available
                Box(
                    Modifier.size(Cell)
                        .semantics { contentDescription = seatDescription(seat, state) }
                        .let { if (tappable) it.clickable(none, null) { onSeatTap?.invoke(seat) } else it }
                        .drawBehind { drawSeat(seat, state, palette, colourBlind, glow.value) },
                )
            }
        }
        label(false)
    }
}

private fun DrawScope.drawSeat(seat: Seat, state: SeatState, p: SeatPalette, colourBlind: Boolean, glow: Float) {
    val w = SeatW.toPx(); val h = SeatH.toPx()
    val tl = Offset((size.width - w) / 2f, (size.height - h) / 2f)
    val body = Path().apply {
        addRoundRect(RoundRect(tl.x, tl.y, tl.x + w, tl.y + h, CornerRadius(9.dp.toPx()), CornerRadius(9.dp.toPx()), CornerRadius(4.dp.toPx()), CornerRadius(4.dp.toPx())))
    }
    val stroke = Stroke(1.5.dp.toPx())
    when (state) {
        SeatState.FREE -> drawPath(body, p.outline, style = if (p.highContrast) Stroke(2.dp.toPx()) else stroke)
        SeatState.BOOKED -> {
            drawPath(body, p.bookedFill)
            val y = tl.y + h / 2f
            drawLine(p.strike, Offset(tl.x + 5.dp.toPx(), y), Offset(tl.x + w - 5.dp.toPx(), y), 2.dp.toPx(), StrokeCap.Round)
        }
        SeatState.WANTED -> {
            drawPath(body, p.wantedFill); drawPath(body, p.wantedEdge, style = stroke)
            if (colourBlind) drawCircle(if (p.highContrast) p.ink else p.wantedEdge, 4.dp.toPx(), Offset(tl.x + w / 2f, tl.y + h / 2f))
        }
        SeatState.MATCHED -> {
            val centre = Offset(tl.x + w / 2f, tl.y + h / 2f)
            drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.85f * glow), Color.Transparent), centre, 24.dp.toPx() * (0.7f + 0.3f * glow)), 24.dp.toPx(), centre)
            drawPath(body, p.matchedFill)
            if (colourBlind) drawCircle(p.ink, 8.dp.toPx(), centre, style = Stroke(2.dp.toPx()))
            else drawPath(body, p.matchedEdge, style = stroke)
        }
    }
    if (seat.accessible) drawWheelchair(Offset(tl.x + w / 2f, tl.y + h / 2f), if (state == SeatState.MATCHED || (state == SeatState.WANTED && p.highContrast)) p.ink else p.outline.copy(alpha = 1f))
}

/** A small wheelchair pictogram: head, back + seat, wheel arc. About 14 dp tall, centred on [c]. */
private fun DrawScope.drawWheelchair(c: Offset, color: Color) {
    val u = 1.dp.toPx(); val s = Stroke(1.6f * u, cap = StrokeCap.Round)
    drawCircle(color, 1.8f * u, Offset(c.x - 1.5f * u, c.y - 5.5f * u))
    val body = Path().apply {
        moveTo(c.x - 1.5f * u, c.y - 3f * u); lineTo(c.x - 1.5f * u, c.y + 1.5f * u); lineTo(c.x + 3.5f * u, c.y + 1.5f * u); lineTo(c.x + 4.5f * u, c.y + 5f * u)
    }
    drawPath(body, color, style = s)
    drawArc(color, 40f, 250f, false, Offset(c.x - 5.5f * u, c.y - 1.5f * u), Size(8f * u, 8f * u), style = s)
}
