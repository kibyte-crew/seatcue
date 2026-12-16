package app.seatcue.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.seatcue.ui.motion.rememberMotionEnabled

/**
 * One diagonal sheen across the box each time [trigger] changes (not on first show). Layer it over the content; it draws
 * nothing at rest and is skipped entirely under reduced motion.
 */
@Composable
fun LightSweep(trigger: Any?, modifier: Modifier = Modifier) {
    val allowed = rememberMotionEnabled()
    val progress = remember { Animatable(-1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(trigger, allowed) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (!allowed) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(900, easing = LinearEasing))
        progress.snapTo(-1f)
    }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        if (p < 0f) return@Canvas
        val span = size.width + size.height
        val centre = -0.3f * span + p * 1.6f * span
        val band = 0.18f * span
        drawRect(Brush.linearGradient(
            0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.16f), 1f to Color.Transparent,
            start = Offset(centre - band, centre - band), end = Offset(centre + band, centre + band),
        ))
    }
}
