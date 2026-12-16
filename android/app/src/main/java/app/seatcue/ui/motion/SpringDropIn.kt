package app.seatcue.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * The element falls in from above with a spring (damping ratio 0.8) and fades up, on first composition and again whenever [key]
 * changes. Reduced motion: it is simply there.
 */
@Composable
fun Modifier.springDropIn(key: Any?): Modifier {
    val enabled = rememberMotionEnabled()
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    val drop = with(LocalDensity.current) { 56.dp.toPx() }
    LaunchedEffect(key, enabled) {
        if (!enabled) { progress.snapTo(1f); return@LaunchedEffect }
        progress.snapTo(0f)
        progress.animateTo(1f, MotionSpec.spring())
    }
    return graphicsLayer {
        val p = progress.value
        translationY = -(1f - p) * drop
        alpha = (p * 2f).coerceIn(0f, 1f)
    }
}
