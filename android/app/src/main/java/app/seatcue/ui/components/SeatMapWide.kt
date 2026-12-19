package app.seatcue.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** The wide-hall map card's inner padding, and the strip under the map that holds the pan pill. */
internal val WideCardPad = 8.dp
private val PillStrip = 18.dp
private val EdgeFade = 28.dp

/**
 * Create step 4's map card for wide halls: only the map, one column of row letters pinned on the left (outside the scaled map, so it stays put
 * while panning), soft edge fades where more hall lies beyond, a position pill along the bottom while zoomed in, and floating zoom buttons.
 */
@Composable
internal fun WideMapCard(view: MapView, geo: MapGeometry, zoomable: Boolean, onRowTap: ((Int) -> Unit)?, viewport: @Composable () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().testTag("seat-map-card").clip(shape).background(t.text.copy(alpha = 0.03f), shape).border(1.dp, t.accent.copy(alpha = 0.12f), shape)
            .padding(start = WideCardPad, top = WideCardPad, end = WideCardPad),
    ) {
        Box(Modifier.fillMaxWidth().padding(start = SeatDims.LabelW, bottom = PillStrip)) { viewport() }
        Box(Modifier.matchParentSize().padding(bottom = PillStrip)) { PinnedRowLabels(view, geo, zoomable, onRowTap, Modifier.fillMaxHeight().width(SeatDims.LabelW)) }
        EdgeFades(view, zoomable, t.bg, Modifier.matchParentSize().padding(start = SeatDims.LabelW, bottom = PillStrip))
        if (zoomable) {
            PanPill(view, Modifier.align(Alignment.BottomStart).padding(start = SeatDims.LabelW))
            ZoomCluster(view, Modifier.align(Alignment.BottomEnd).padding(bottom = PillStrip + 4.dp))
        }
    }
}

/** The one column of row letters. Which rows get one depends on the zoom (see [visibleLabelIndices]); their y follows the map's pan in layout, so a pan never recomposes. */
@Composable
private fun PinnedRowLabels(view: MapView, geo: MapGeometry, zoomable: Boolean, onRowTap: ((Int) -> Unit)?, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    val density = LocalDensity.current
    view.sizeVersion
    val s = view.scaleNow(zoomable)
    val labelled = geo.boxes.filter { SeatSelection.rowLabel(it.row) != null }
    val shown = visibleLabelIndices(labelled.map { (it.top + geo.m.cellH / 2f) * s }, WideMap.LabelHeightDp * density.density).map { labelled[it] }
    val ink = Contrast.ensure(t.muted, t.bg)
    Layout(
        content = {
            shown.forEach { box ->
                val label = SeatSelection.rowLabel(box.row)!!
                Box(
                    Modifier.size(SeatDims.LabelW, 22.dp).testTag("row-label-$label")
                        .semantics {
                            contentDescription = "row $label"
                            if (onRowTap != null) { role = Role.Button; onClick("Mark row $label") { onRowTap(box.layoutIndex); true } }
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = ink, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        },
        // Taps are handled for the whole column so a letter's hit area is the 48 dp around it, shared with its neighbours: the nearest letter wins.
        modifier = if (onRowTap == null) modifier else modifier.pointerInput(shown, view, zoomable) {
            detectTapGestures { tap ->
                val sNow = view.scaleNow(zoomable)
                val oy = view.clampY(view.oy, sNow)
                val ys = shown.map { oy + (it.top + geo.m.cellH / 2f) * sNow }
                nearestLabel(ys, tap.y, WideMap.LabelTouchDp * density.density)?.let { onRowTap(shown[it].layoutIndex) }
            }
        },
    ) { measurables, c ->
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(c.maxWidth, c.maxHeight) {
            val sNow = view.scaleNow(zoomable)
            val oy = view.clampY(view.oy, sNow)
            placeables.forEachIndexed { i, p ->
                val box = shown[i]
                p.place(0, (oy + (box.top + geo.m.cellH / 2f) * sNow - p.height / 2f).toInt())
            }
        }
    }
}

/** Fades on the card's left/right sides, drawn only on a side with hall beyond it. */
@Composable
private fun EdgeFades(view: MapView, zoomable: Boolean, bg: Color, modifier: Modifier) {
    Box(
        modifier.drawBehind {
            val s = view.scaleNow(zoomable)
            val scaledW = view.contentW * s
            if (scaledW <= view.viewW + 1f) return@drawBehind
            val ox = view.clampX(view.ox, s)
            val w = EdgeFade.toPx()
            if (ox < -1f) drawRect(Brush.horizontalGradient(listOf(bg.copy(alpha = 0.9f), Color.Transparent), 0f, w), size = Size(w, size.height))
            if (ox > view.viewW - scaledW + 1f) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.9f)), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height))
        },
    )
}

/** The thin position pill along the card's bottom edge; only there while zoomed in sideways. Dragging it pans the map. */
@Composable
private fun PanPill(view: MapView, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    view.sizeVersion
    val s = view.scaleNow(true)
    if (view.contentW * s <= view.viewW + 0.5f) return
    val ink = Contrast.ensure(t.text, t.bg)
    Box(
        modifier.fillMaxWidth().height(PillStrip).testTag("scroll-pill")
            .semantics {
                contentDescription = "Pan the seat map"
                customActions = listOf(
                    CustomAccessibilityAction("Pan left") { view.panByPage(1); true },
                    CustomAccessibilityAction("Pan right") { view.panByPage(-1); true },
                )
            }
            .pointerInput(view) {
                detectHorizontalDragGestures { change, dx ->
                    change.consume()
                    val sNow = view.scaleNow(true)
                    val pill = scrollPill(size.width - 2 * 6.dp.toPx(), view.viewW, view.contentW * sNow, view.clampX(view.ox, sNow), 24.dp.toPx()) ?: return@detectHorizontalDragGestures
                    val track = size.width - 2 * 6.dp.toPx()
                    if (track <= pill.width) return@detectHorizontalDragGestures
                    view.ox = view.clampX(view.clampX(view.ox, sNow) - dx * (view.contentW * sNow - view.viewW) / (track - pill.width), sNow)
                }
            }
            .drawBehind {
                val inset = 6.dp.toPx()
                val track = size.width - 2 * inset
                val sNow = view.scaleNow(true)
                val h = 3.dp.toPx(); val y = size.height / 2f - h / 2f
                drawRoundRect(ink.copy(alpha = 0.12f), Offset(inset, y), Size(track, h), CornerRadius(h / 2f))
                scrollPill(track, view.viewW, view.contentW * sNow, view.clampX(view.ox, sNow), 24.dp.toPx())?.let {
                    drawRoundRect(ink.copy(alpha = 0.55f), Offset(inset + it.left, y), Size(it.width, h), CornerRadius(h / 2f))
                }
            },
    )
}

/** Fit, + and − as small round glass icon buttons (32 dp visible, 48 dp hit areas that do not overlap) in a column. Fit dims and does nothing while the whole hall is already visible. */
@Composable
private fun ZoomCluster(view: MapView, modifier: Modifier) {
    view.sizeVersion
    val atFit = view.atFit
    Column(
        modifier.padding(end = 0.dp).testTag("zoom-bar").semantics(mergeDescendants = false) { stateDescription = "Zoom ${view.zoomPercent()}%" },
        verticalArrangement = Arrangement.spacedBy(0.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassButton("zoom-fit", "Fit", SymbolIcons.FitScreen, !atFit) { view.fitToWidth() }
        GlassButton("zoom-in", "Zoom in", SymbolIcons.Add, true) { view.zoomBy(1.25f) }
        GlassButton("zoom-out", "Zoom out", SymbolIcons.Remove, true) { view.zoomBy(1 / 1.25f) }
    }
}

/** Pans the map by one viewport width: [direction] 1 shows the part to the left, -1 the part to the right. */
private fun MapView.panByPage(direction: Int) {
    val s = scaleNow(true)
    ox = clampX(clampX(ox, s) + direction * viewW, s)
}

@Composable
private fun GlassButton(tag: String, name: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).testTag(tag).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(t.bg.copy(alpha = 0.6f), CircleShape).border(1.dp, t.accent.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = Contrast.ensure(t.text, t.bg))
        }
    }
}
