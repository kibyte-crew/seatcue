package app.seatcue.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    view: MapView, geo: MapGeometry, layout: SeatLayout, cb: MapCallbacks, zoomable: Boolean, drag: MutableState<DragPreview?>, edgeScroll: Boolean = false,
) = coroutineScope {
    val slop = viewConfiguration.touchSlop
    // Wide halls: a block drag that reaches the viewport's left or right edge scrolls the map sideways (the finger may be still, so a timer, not pointer events, drives it).
    val edge = 36.dp.toPx(); val maxStep = 7.dp.toPx()
    var active: DragState? = null
    var fingerAt = Offset.Zero
    val loopScope: CoroutineScope = this
    var edgeJob: Job? = null
    fun stopDrag() { edgeJob?.cancel(); edgeJob = null; active = null }
    // The timer exists only while a block drag is in progress, so an idle map never wakes the main thread.
    fun startDrag(d: DragState) {
        active = d
        if (!(edgeScroll && zoomable)) return
        edgeJob = loopScope.launch {
            while (true) {
                delay(16)
                val v = edgeScrollSpeed(fingerAt.x, view.viewW, edge, maxStep)
                if (v == 0f) continue
                val s = view.scaleNow(true)
                val before = view.clampX(view.ox, s)
                val after = view.clampX(before - v, s)
                if (after == before) continue
                view.ox = after
                d.moveTo(view, geo, layout, true, fingerAt, drag)
            }
        }
    }
    awaitEachGesture {
        try {
            val down = awaitFirstDown(requireUnconsumed = false)
            val s0 = view.scaleNow(zoomable)
            val start = geo.hit((down.position.x - view.clampX(view.ox, s0)) / s0, (down.position.y - view.clampY(view.oy, s0)) / s0)
            var mode = Mode.PENDING
            var travelled = Offset.Zero
            var dragging: DragState? = null

            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.none { it.pressed }) {
                    when (mode) {
                        Mode.PENDING -> when (start) {
                            is Hit.OnSeat -> cb.onSeatTap.value?.invoke(geo.seat(start))   // booked seats too: a held seat that gets freed is what an alert is for
                            is Hit.OnLabel -> cb.onRowTap.value?.invoke(start.box.layoutIndex)
                            Hit.Miss -> {}
                        }
                        Mode.DRAGGING -> dragging?.let { d -> if (d.ids.isNotEmpty()) cb.onPaint.value?.invoke(d.ids, d.mark) }
                        else -> {}
                    }
                    break
                }
                if (zoomable && event.changes.count { it.pressed } >= 2) {
                    if (mode == Mode.DRAGGING) { drag.value = null; dragging = null; stopDrag() }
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
                                dragging = DragState(start, mark = geo.seat(start).id !in cb.marked.value).also { it.moveTo(view, geo, layout, zoomable, c.position, drag) }
                                fingerAt = c.position; startDrag(dragging!!)
                                c.consume()
                            } else mode = Mode.IGNORED
                        }
                    }
                    Mode.DRAGGING -> {
                        fingerAt = c.position
                        dragging?.moveTo(view, geo, layout, zoomable, c.position, drag)
                        c.consume()
                    }
                    else -> {}
                }
            }
        } finally {
            stopDrag()
            drag.value = null
        }
    }
}

/** One drag in progress: where it started, whether it paints or erases, and the seats and rectangle it has reached. */
internal class DragState(val start: Hit.OnSeat, val mark: Boolean) {
    var end: Hit.OnSeat? = null
        private set
    var ids: Set<String> = emptySet()
        private set

    /**
     * Moves the live rectangle's far corner to the cell under [at]; [ids] becomes the seats a release would commit (the ones inside the rectangle:
     * see [MapGeometry.block]). Nothing is worked out while the finger stays over one seat, and the preview state is written only when the rectangle changes.
     */
    fun moveTo(view: MapView, geo: MapGeometry, layout: SeatLayout, zoomable: Boolean, at: Offset, drag: MutableState<DragPreview?>) {
        val s = view.scaleNow(zoomable)
        val cell = geo.cellNear((at.x - view.clampX(view.ox, s)) / s, (at.y - view.clampY(view.oy, s)) / s) ?: start
        end?.let { if (it.box === cell.box && it.col == cell.col) return }   // the finger is still over the same seat: nothing to work out
        val b = geo.block(layout, start, cell)
        end = cell
        ids = b.ids
        val old = drag.value
        if (old == null || old.mark != mark || old.left != b.left.toFloat() || old.top != b.top.toFloat() || old.right != b.right.toFloat() || old.bottom != b.bottom.toFloat()) {
            drag.value = DragPreview(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), mark)
        }
    }
}
