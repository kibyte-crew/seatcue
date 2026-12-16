package app.seatcue.ui.motion

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Hero parallax: the content is pushed down by [factor] of the scroll so it travels slower than the page, and tilts up to
 * [tiltDeg] degrees about the horizontal axis as it leaves. Pure graphicsLayer (no relayout). Reduced motion: untouched.
 */
@Composable
fun Modifier.parallax(scrollState: ScrollState, factor: Float = 0.5f, tiltDeg: Float = 3f): Modifier {
    if (!rememberMotionEnabled()) return this
    return graphicsLayer {
        val s = scrollState.value.toFloat()
        translationY = s * factor
        rotationX = -tiltDeg * (s / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        cameraDistance = 16f * density
    }
}

/**
 * Horizontal strip that snaps tiles to the start edge; the tile nearest the start is full size and the rest sit at 88%.
 * Under reduced motion the scaling is dropped (snapping stays: it is the user's own fling).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> SnapScaleRow(
    items: List<T>, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    spacing: Dp = 12.dp, itemContent: @Composable (T) -> Unit,
) {
    val state = rememberLazyListState()
    val enabled = rememberMotionEnabled()
    LazyRow(modifier, state, contentPadding, horizontalArrangement = Arrangement.spacedBy(spacing), flingBehavior = rememberSnapFlingBehavior(state)) {
        itemsIndexed(items) { index, item ->
            val scaled = if (!enabled) Modifier else Modifier.graphicsLayer {
                val infos = state.layoutInfo.visibleItemsInfo
                var offset = 0f; var span = 1f
                for (i in infos.indices) if (infos[i].index == index) { offset = (infos[i].offset).toFloat(); span = infos[i].size.toFloat() }
                val near = 1f - (abs(offset) / span).coerceIn(0f, 1f)
                val s = 0.88f + 0.12f * near
                scaleX = s; scaleY = s
            }
            androidx.compose.foundation.layout.Box(scaled) { itemContent(item) }
        }
    }
}
