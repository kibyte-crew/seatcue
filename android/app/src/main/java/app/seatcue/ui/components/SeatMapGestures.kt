package app.seatcue.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.State
import androidx.compose.runtime.MutableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.ui.create.SeatSelection

/** The rectangle being dragged, in content pixels, and whether releasing marks it or erases it. A new value only when the finger enters another cell. */
internal class DragPreview(val left: Float, val top: Float, val right: Float, val bottom: Float, val mark: Boolean)

/** What the touch handler calls out to; read at touch time, so a new lambda or marked set never restarts the gesture. */
internal class MapCallbacks(
    val onSeatTap: State<((Seat) -> Unit)?>,
    val onRowTap: State<((Int) -> Unit)?>,
    val onPaint: State<((Set<String>, Boolean) -> Unit)?>,
    val marked: State<Set<String>>,
)

private enum class Mode { PENDING, DRAGGING, TRANSFORMING, IGNORED }

/**
 * The map's one touch handler. The rule:
 *  - One finger that starts on a seat and moves past touch slop paints a block (erases when the first seat was marked), shown as a live
 *    preview rectangle and committed on release. Without movement it is a tap: on a seat, or on a row letter.
 *  - One finger that starts anywhere else (an aisle, a letter, the screen arc, a section name) is left alone, so the page scrolls.
 *  - Two fingers pinch-zoom and pan, wherever they start; a pinch cancels a drag in progress and the fingers left over do nothing until all are up.
 * Everything that changes per frame lives in snapshot state read at layout / draw time: no recomposition.
 */
internal suspend fun PointerInputScope.seatMapGestures(
    view: MapView, geo: MapGeometry, layout: SeatLayout, cb: MapCallbacks, zoomable: Boolean, drag: MutableState<DragPreview?>,
) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        try {
            val down = awaitFirstDown(requireUnconsumed = false)
            val s0 = view.scaleNow(zoomable)
            val start = geo.hit((down.position.x - view.clampX(view.ox, s0)) / s0, (down.position.y - view.clampY(view.oy, s0)) / s0)
            var mode = Mode.PENDING
            var travelled = Offset.Zero
            var mark = true
            var end: Hit.OnSeat? = null

            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.none { it.pressed }) {
                    when (mode) {
                        Mode.PENDING -> when (start) {
                            is Hit.OnSeat -> geo.seat(start).let { seat -> if (seat.available) cb.onSeatTap.value?.invoke(seat) }
                            is Hit.OnLabel -> cb.onRowTap.value?.invoke(start.box.layoutIndex)
                            Hit.Miss -> {}
                        }
                        Mode.DRAGGING -> end?.let { e ->
                            val ids = SeatSelection.rect(layout, geo.seat(start as Hit.OnSeat), geo.seat(e))
                            if (ids.isNotEmpty()) cb.onPaint.value?.invoke(ids, mark)
                        }
                        else -> {}
                    }
                    break
                }
                if (zoomable && event.changes.count { it.pressed } >= 2) {
                    if (mode == Mode.DRAGGING) { drag.value = null; end = null }
                    mode = Mode.TRANSFORMING
                    val zoom = event.calculateZoom(); val pan = event.calculatePan(); val c = event.calculateCentroid()
                    if (zoom != 1f || pan != Offset.Zero) {
                        val s = view.scaleNow(true)
                        val next = (s * zoom).coerceIn(view.fit, view.maxScale)
                        val k = next / s
                        val ox = view.clampX(view.ox, s); val oy = view.clampY(view.oy, s)
                        view.scale = next
                        view.ox = view.clampX((ox - c.x) * k + c.x + pan.x, next)
                        view.oy = view.clampY((oy - c.y) * k + c.y + pan.y, next)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    continue
                }
                val c = event.changes.firstOrNull { it.id == down.id } ?: continue
                when (mode) {
                    Mode.PENDING -> {
                        travelled += c.position - c.previousPosition
                        if (travelled.getDistance() > slop) {
                            if (start is Hit.OnSeat && cb.onPaint.value != null) {
                                mode = Mode.DRAGGING
                                mark = geo.seat(start).id !in cb.marked.value
                                end = start
                                drag.value = preview(geo, start, start, mark)
                                moveTo(view, geo, zoomable, start, c.position, mark, drag) { end = it }
                                c.consume()
                            } else mode = Mode.IGNORED
                        }
                    }
                    Mode.DRAGGING -> {
                        moveTo(view, geo, zoomable, start as Hit.OnSeat, c.position, mark, drag) { end = it }
                        c.consume()
                    }
                    else -> {}
                }
            }
        } finally {
            drag.value = null
        }
    }
}

private fun preview(geo: MapGeometry, a: Hit.OnSeat, b: Hit.OnSeat, mark: Boolean): DragPreview =
    geo.block(a, b).let { DragPreview(it[0], it[1], it[2], it[3], mark) }

/** Moves the live rectangle's far corner to the cell under the finger; writes state only when that cell changes. */
private inline fun moveTo(
    view: MapView, geo: MapGeometry, zoomable: Boolean, start: Hit.OnSeat, at: Offset, mark: Boolean, drag: MutableState<DragPreview?>, setEnd: (Hit.OnSeat) -> Unit,
) {
    val s = view.scaleNow(zoomable)
    val cell = geo.cellNear((at.x - view.clampX(view.ox, s)) / s, (at.y - view.clampY(view.oy, s)) / s) ?: return
    setEnd(cell)
    val p = preview(geo, start, cell, mark)
    val old = drag.value
    if (old == null || old.left != p.left || old.top != p.top || old.right != p.right || old.bottom != p.bottom) drag.value = p
}
