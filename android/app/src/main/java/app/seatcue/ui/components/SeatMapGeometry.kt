package app.seatcue.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
    var ox by mutableFloatStateOf(0f)
    var oy by mutableFloatStateOf(0f)

    var viewW = 0f
    var contentW = 0f
    var contentH = 0f
    /** The tallest the viewport may grow while zoomed: it never has to be the whole screen, so the page can still be scrolled from the map's own edge. */
    var capH = 0f

    val fit get() = if (contentW > 0f && viewW > 0f) minOf(1f, viewW / contentW) else 1f
    val maxScale get() = maxOf(fit, SeatDims.MaxScale)

    fun scaleNow(zoomable: Boolean): Float = if (!zoomable || scale == 0f) fit else scale.coerceIn(fit, maxScale)

    /** At least the fitted map, growing with the zoom up to [capH]; beyond that the content pans inside it. */
    fun viewH(s: Float) = maxOf(contentH * fit, minOf(contentH * s, capH))

    private fun axis(v: Float, content: Float, view: Float, s: Float) =
        if (content * s <= view) (view - content * s) / 2f else v.coerceIn(view - content * s, 0f)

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
    fun fitToWidth() { scale = 0f; ox = 0f; oy = 0f }

    /** What the zoom buttons report: 100% is the fitted map. */
    fun zoomPercent() = (scaleNow(true) / fit * 100f).roundToInt()

    fun clampX(v: Float, s: Float) = axis(v, contentW, viewW, s)
    fun clampY(v: Float, s: Float) = axis(v, contentH, viewH(s), s)
}
