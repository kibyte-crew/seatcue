package app.seatcue.ui.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import app.seatcue.ui.theme.LocalSeatCueTokens

/** A rounded bar filled with the primary brush up to [fraction]; the fill glides (400 ms) to each new value, jumps under reduced motion. */
@Composable
fun GradientProgress(fraction: Float, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val target = fraction.coerceIn(0f, 1f)
    val spec = if (rememberMotionEnabled()) tween<Float>(MotionSpec.TRANSITION, easing = MotionSpec.Easing) else snap()
    val shown = animateFloatAsState(target, spec, label = "progress")
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(t.text.copy(alpha = 0.10f), cornerRadius = r)
        val w = size.width * shown.value
        if (w > 0f) drawRoundRect(t.primaryBrush, size = Size(w, size.height), cornerRadius = r)
    }
}
