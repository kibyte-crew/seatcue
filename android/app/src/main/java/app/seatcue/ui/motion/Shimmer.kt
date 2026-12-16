package app.seatcue.ui.motion

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.seatcue.ui.theme.LocalSeatCueTokens

/**
 * A light band sweeping across the content: 1 s sweep, then a rest, looping (spec: shimmer on Match found, skeleton loading).
 * Nothing is drawn when [active] is false or motion is reduced.
 */
@Composable
fun Modifier.shimmer(active: Boolean, sheen: Color = Color.White.copy(alpha = 0.45f)): Modifier {
    if (!active || !rememberMotionRunning()) return this
    val sweep = rememberInfiniteTransition(label = "shimmer").animateFloat(
        0f, 1f, infiniteRepeatable(keyframes { durationMillis = 2600; 0f at 0; 1f at 1000; 1f at 2600 }, RepeatMode.Restart), label = "shimmer",
    )
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val p = sweep.value
        if (p < 1f) {
            val w = size.width
            val centre = -0.3f * w + p * 1.6f * w
            val band = 0.25f * w
            drawRect(
                Brush.linearGradient(0f to Color.Transparent, 0.5f to sheen, 1f to Color.Transparent, start = Offset(centre - band, 0f), end = Offset(centre + band, size.height)),
                blendMode = BlendMode.SrcAtop,
            )
        }
    }
}

/** Loading placeholder shaped like a home-strip card: poster block plus text lines. Shimmers (static when motion is reduced). */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val block = t.text.copy(alpha = 0.10f)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(t.cornerCard)).background(t.card).shimmer(true).padding(12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(width = 64.dp, height = 88.dp).clip(RoundedCornerShape(10.dp)).background(block))
        Column(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.padding(top = 6.dp).fillMaxWidth(0.7f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(block))
            Spacer(Modifier.fillMaxWidth(0.45f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(block))
            Spacer(Modifier.width(80.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(block))
        }
    }
}
