package app.seatcue.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.ui.create.SeatSelection
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Mock spec "Seat map" sizes. A cell is a seat plus its share of the gaps: 18.5 + 3 dp wide, 18.3 + 3.8 dp tall. */
internal object SeatDims {
    val SeatW = 18.5.dp
    val SeatH = 18.3.dp
    val CellW = 21.5.dp
    val CellH = 22.1.dp
    /** The 12.7 dp row letter plus the 1.5 dp that completes the 3 dp gap to the seats. */
    val LabelW = 14.2.dp
    val SectionH = 18.dp
    val ArcH = 27.dp
    val ScreenLabelH = 18.dp
    const val MaxScale = 2.5f
}

/** The sizes in whole pixels: layout and hit-testing both use these, so a touch lands on the seat that is drawn there. */
internal class MapMetrics(d: Density, labelW0: Dp = SeatDims.LabelW, sectionH0: Dp = SeatDims.SectionH) {
    val cellW = with(d) { SeatDims.CellW.roundToPx() }
    val cellH = with(d) { SeatDims.CellH.roundToPx() }
    val labelW = with(d) { labelW0.roundToPx() }
    val sectionH = with(d) { sectionH0.roundToPx() }
    val arcBlockH = with(d) { SeatDims.ArcH.roundToPx() + SeatDims.ScreenLabelH.roundToPx() }
}

/** What a touch lands on, in content pixels. */
internal sealed interface Hit {
    /** A real seat: [box] is its row, [col] its index in the row. */
    data class OnSeat(val box: RowBox, val col: Int) : Hit
    data class OnLabel(val box: RowBox) : Hit
    data object Miss : Hit
}

/** A drag's seat ids and the content-pixel rectangle around them. */
internal class Block(val ids: Set<String>, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** A drawn row: [ordinal] counts rows top to bottom as drawn, [layoutIndex] is its place in layout order (drawing is reversed, R23). */
internal class RowBox(val ordinal: Int, val layoutIndex: Int, val row: SeatRow, val top: Int)

/** Where everything sits in content pixels (top-left origin, unscaled), for hit-testing and the drag preview. */
internal class MapGeometry(items: List<MapItem>, val cols: Int, val m: MapMetrics, rowCount: Int) {
    val width = 2 * m.labelW + cols * m.cellW
    val boxes: List<RowBox>
    val height: Int

    init {
        var y = m.arcBlockH
        val out = ArrayList<RowBox>()
        for (item in items) when (item) {
            is MapItem.Section -> y += m.sectionH
            MapItem.Gap -> y += m.cellH
            is MapItem.Row -> { out += RowBox(out.size, rowCount - 1 - out.size, item.row, y); y += m.cellH }
        }
        boxes = out
        height = y
    }

    /** Where row [box]'s first seat starts: rows shorter than the widest are centred, as they are drawn. */
    fun seatsLeft(box: RowBox) = m.labelW + ((cols - box.row.seats.size) * m.cellW) / 2

    fun hit(x: Float, y: Float): Hit {
        val box = boxes.firstOrNull { y >= it.top && y < it.top + m.cellH } ?: return Hit.Miss
        if (x < 0f || x >= width) return Hit.Miss
        if (x < m.labelW || x >= width - m.labelW) return Hit.OnLabel(box)
        val col = floor((x - seatsLeft(box)) / m.cellW).toInt()
        val seat = box.row.seats.getOrNull(col) ?: return Hit.Miss
        return if (seat.isGap) Hit.Miss else Hit.OnSeat(box, col)
    }

    /** The cell a drag has reached: the row nearest [y] and, in it, the real seat nearest [x] (an aisle snaps to its closest seat). Null if the row has none. */
    fun cellNear(x: Float, y: Float): Hit.OnSeat? {
        val box = boxes.minByOrNull { b -> if (y < b.top) b.top - y else if (y >= b.top + m.cellH) y - (b.top + m.cellH) else 0f } ?: return null
        val col = floor((x - seatsLeft(box)) / m.cellW).toInt().coerceIn(0, box.row.seats.lastIndex)
        val seats = box.row.seats
        val nearest = seats.indices.filter { !seats[it].isGap }.minByOrNull { abs(it - col) } ?: return null
        return Hit.OnSeat(box, nearest)
    }

    fun seat(h: Hit.OnSeat): Seat = h.box.row.seats[h.col]

    /**
     * What a drag from [a] to [b] marks, and the rectangle that shows it. The seats come from [SeatSelection.rect] (by slot); the rectangle is the
     * bounding box of exactly those seats' cells, so the preview and the commit cannot disagree, whatever the slot numbers of a hall are.
     */
    fun block(layout: SeatLayout, a: Hit.OnSeat, b: Hit.OnSeat): Block {
        val ids = SeatSelection.rect(layout, seat(a), seat(b))
        var left = Int.MAX_VALUE; var right = Int.MIN_VALUE; var top = Int.MAX_VALUE; var bottom = Int.MIN_VALUE
        for (box in boxes) {
            if (box.layoutIndex !in minOf(a.box.layoutIndex, b.box.layoutIndex)..maxOf(a.box.layoutIndex, b.box.layoutIndex)) continue
            box.row.seats.forEachIndexed { col, seat ->
                if (!seat.isGap && seat.id in ids) {
                    val x = seatsLeft(box) + col * m.cellW
                    left = minOf(left, x); right = maxOf(right, x + m.cellW); top = minOf(top, box.top); bottom = maxOf(bottom, box.top + m.cellH)
                }
            }
        }
        if (ids.isEmpty()) return Block(ids, seatsLeft(a.box) + a.col * m.cellW, a.box.top, seatsLeft(a.box) + (a.col + 1) * m.cellW, a.box.top + m.cellH)
        return Block(ids, left, top, right, bottom)
    }
}

/**
 * Zoom and pan of one map. [scale] 0 means "not zoomed yet": fitted to the width (never above 1x). The gesture writes [scale] and the
 * offsets; layout and the layer block read them, so a pinch or pan never recomposes anything. The plain fields are set during measure.
 */
internal class MapView {
    var scale by mutableFloatStateOf(0f)
    var ox by mutableFloatStateOf(Float.NaN)
    var oy by mutableFloatStateOf(0f)

    var viewW = 0f
    var contentW = 0f
    var contentH = 0f
    /** The tallest the viewport may grow while zoomed: it never has to be the whole screen, so the page can still be scrolled from the map's own edge. */
    var capH = 0f

    val fit get() = if (contentW > 0f && viewW > 0f) minOf(1f, viewW / contentW) else 1f
    val maxScale get() = maxOf(fit, SeatDims.MaxScale)

    /** Wide-hall mode (Create step 4): the pitch in px the map opens at, the row pitch in px at scale 1, and the content x the opening view centres on (NaN = the middle). 0 = off. */
    var openPitch = 0f
    var cellH = 0f
    var focusX = Float.NaN
    /** Bumped when the measured sizes change, so the small composables that read them (zoom controls, pan pill) recompose once; a pan or pinch never bumps it. */
    var sizeVersion by mutableIntStateOf(0)
    private var versionCounter = 0
    fun sizesChanged() { sizeVersion = ++versionCounter }

    /** The view the map opens in: fitted, or in wide-hall mode the readable zoom when the fit would crowd the row labels. */
    fun home(): Float = if (openPitch > 0f && cellH > 0f && contentW > 0f) openingScale(contentW, viewW, cellH, openPitch, maxScale).coerceIn(fit, maxScale) else fit

    /** [scale] 0 = not touched yet (the [home] view), negative = Fit pressed, else the zoom. */
    fun scaleNow(zoomable: Boolean): Float = when {
        !zoomable -> fit
        scale == 0f -> home()
        scale < 0f -> fit
        else -> scale.coerceIn(fit, maxScale)
    }

    val atFit get() = scaleNow(true) <= fit * 1.001f

    /** At least the fitted map, growing with the zoom up to [capH]; beyond that the content pans inside it. */
    fun viewH(s: Float) = maxOf(contentH * fit, minOf(contentH * s, capH))

    private fun axis(v: Float, content: Float, view: Float, s: Float) =
        if (content * s <= view) (view - content * s) / 2f else v.coerceIn(view - content * s, 0f)

    /** The horizontal offset: until the user pans it is NaN and the view is centred on [focusX] (default the hall's middle). */
    private fun axisX(v: Float, s: Float) = axis(if (v.isNaN()) viewW / 2f - (if (focusX.isNaN()) contentW / 2f else focusX) * s else v, contentW, viewW, s)

    /** Zoom by [factor] about the middle of the view (the +/- buttons); the same maths as a pinch, with no pan. */
    fun zoomBy(factor: Float) {
        val s = scaleNow(true)
        val next = (s * factor).coerceIn(fit, maxScale)
        val k = next / s
        val cx = viewW / 2f; val cy = viewH(s) / 2f
        val x0 = clampX(ox, s); val y0 = clampY(oy, s)
        scale = next
        ox = clampX((x0 - cx) * k + cx, next); oy = clampY((y0 - cy) * k + cy, next)
    }

    /** Back to the fitted map. */
    fun fitToWidth() { scale = -1f; ox = 0f; oy = 0f }

    /** What the zoom buttons report: 100% is the fitted map. */
    fun zoomPercent() = (scaleNow(true) / fit * 100f).roundToInt()

    fun clampX(v: Float, s: Float) = axisX(v, s)
    fun clampY(v: Float, s: Float) = axis(v, contentH, viewH(s), s)
}

/** Wide halls (Create step 4): the row pitch the map opens at, and the label height that no two shown row labels may be closer than, both in dp. */
internal object WideMap {
    const val ReadablePitchDp = 12f
    const val LabelHeightDp = 11f
    /** The height of a row letter's tap area, shared with its neighbours (the nearest letter wins). */
    const val LabelTouchDp = 48f
}

/** The scale the map opens at: fitted when that already gives a row pitch of at least [minPitch], else the zoom that gives exactly [minPitch] (all in the same unit). */
internal fun openingScale(contentW: Float, viewW: Float, cellH: Float, minPitch: Float, maxScale: Float): Float {
    val fit = minOf(1f, viewW / contentW)
    return if (fit * cellH >= minPitch) fit else minOf(maxScale, minPitch / cellH)
}

/** Which of the rows (their on-screen y, top to bottom) get a label: the first, then each that is at least [minGap] below the last shown one, and the last row always. */
internal fun visibleLabelIndices(ys: List<Float>, minGap: Float): List<Int> {
    if (ys.isEmpty()) return emptyList()
    val out = arrayListOf(0)
    for (i in 1 until ys.size) if (ys[i] - ys[out.last()] >= minGap) out += i
    val last = ys.lastIndex
    if (out.last() != last) { if (out.size > 1) out[out.lastIndex] = last else out += last.takeIf { ys[it] - ys[0] >= minGap } ?: return out }
    return out
}

/** The thumb of the pan pill: [left] and [width] inside a track [trackW] wide, or null when the whole hall is visible. [ox] is the clamped (<= 0) pan offset. */
internal class Pill(val left: Float, val width: Float)

internal fun scrollPill(trackW: Float, viewW: Float, contentScaledW: Float, ox: Float, minW: Float): Pill? {
    if (contentScaledW <= viewW + 0.5f) return null
    val w = maxOf(minW, trackW * viewW / contentScaledW).coerceAtMost(trackW)
    val range = contentScaledW - viewW
    return Pill((-ox).coerceIn(0f, range) / range * (trackW - w), w)
}

/** Sideways scroll speed (px per frame, negative = left) when a block drag is within [edge] px of the viewport's left or right side; 0 elsewhere. */
internal fun edgeScrollSpeed(x: Float, viewW: Float, edge: Float, maxSpeed: Float): Float = when {
    x < edge -> -maxSpeed * ((edge - x) / edge).coerceIn(0f, 1f)
    x > viewW - edge -> maxSpeed * ((x - (viewW - edge)) / edge).coerceIn(0f, 1f)
    else -> 0f
}

/** The letter a tap at [y] belongs to: the one whose centre ([ys], top to bottom) is nearest, if within half of [touch] of it; null otherwise. */
internal fun nearestLabel(ys: List<Float>, y: Float, touch: Float): Int? =
    ys.indices.minByOrNull { kotlin.math.abs(ys[it] - y) }?.takeIf { kotlin.math.abs(ys[it] - y) <= touch / 2f }
