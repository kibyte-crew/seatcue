package app.seatcue.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Fades the bottom [height] of this box out (an alpha mask, so what is behind the box shows through: the theme's own background, Frost's shapes,
 * Material You's colour) where a floating control sits over scrolled content, so the content melts away instead of being cut by the control or
 * covered by a painted band. Draws only; it takes no touches. Static, no animation.
 */
fun Modifier.bottomFadeEdge(height: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = height.toPx().coerceIn(0f, size.height)
        if (fade > 0f) drawRect(Brush.verticalGradient(0f to Color.Black, (1f - fade / size.height) to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/**
 * A box whose bottom [height] fades out ([bottomFadeEdge]) while [enabled]; put the scrolling content in it. While enabled it also lays out an empty
 * marker over the faded zone (test tag `bottom-fade`; it draws nothing and takes no touches) so the zone's geometry can be asserted.
 */
@Composable
fun BottomFadeBox(height: Dp, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    Box(if (enabled) modifier.bottomFadeEdge(height) else modifier) {
        content()
        if (enabled) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).testTag("bottom-fade"))
    }
}

/**
 * Fades the top [height] of a scroll viewport out (an alpha mask, so no colour has to match the background behind it) while [active] says it
 * has scrolled, so content passing under a pinned header dissolves rather than being hard-cut.
 */
fun Modifier.topFadeEdge(height: Dp = 16.dp, active: () -> Boolean = { true }): Modifier = this
    .graphicsLayer { compositingStrategy = if (active()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (active()) drawRect(Brush.verticalGradient(0f to Color.Transparent, (height.toPx() / size.height).coerceAtMost(1f) to Color.Black), blendMode = BlendMode.DstIn)
    }
