package app.seatcue.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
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
import app.seatcue.ui.theme.LocalSeatCueTokens

/**
 * A strip that goes from clear to the screen's own background (`t.bg`, so light, dark, Frost and Material You all match), drawn behind a floating
 * control so scrolled content melts into it instead of being cut by it. It takes no touches: content under it stays scrollable and tappable.
 * Static drawing, no animation.
 */
@Composable
fun BottomFade(height: Dp, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Box(modifier.fillMaxWidth().height(height).testTag("bottom-fade").background(Brush.verticalGradient(listOf(Color.Transparent, t.bg))))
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
