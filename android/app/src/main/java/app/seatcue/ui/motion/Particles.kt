package app.seatcue.ui.motion

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.sin
import kotlin.random.Random

/**
 * [density] light specks drifting upward across the box, each with its own speed, size, sway and twinkle. State lives in fixed
 * float arrays built once, positions are computed from one clock value in the draw phase (no allocation per frame; the
 * only per-frame invalidation is that one state read). Reduced motion: nothing is drawn and no clock runs.
 */
@Composable
fun ParticleField(density: Int, color: Color, modifier: Modifier = Modifier) {
    if (!rememberMotionRunning() || density <= 0) return
    val p = remember(density) { Particles(density) }
    val nanos = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (start < 0) start = now
            nanos.longValue = now - start
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val t = nanos.longValue / 1_000_000_000f
        val w = size.width; val h = size.height; val u = this.density
        for (i in 0 until p.n) {
            val rise = (p.y0[i] - t * p.speed[i]) % 1f
            val y = (if (rise < 0f) rise + 1f else rise) * h
            val x = (p.x0[i] + sin(t * p.sway[i] + p.phase[i]) * 0.03f) * w
            val fade = sin(y / h * Math.PI.toFloat())                       // fade in at the bottom, out at the top
            val twinkle = 0.65f + 0.35f * sin(t * 2.2f + p.phase[i] * 3f)
            drawCircle(color.copy(alpha = (0.55f * fade * twinkle * p.glow[i]).coerceIn(0f, 1f)), p.size[i] * u, Offset(x, y))
        }
    }
}

private class Particles(val n: Int) {
    private val r = Random(7)
    val x0 = FloatArray(n) { r.nextFloat() }
    val y0 = FloatArray(n) { r.nextFloat() }
    val speed = FloatArray(n) { 0.03f + r.nextFloat() * 0.07f }
    val size = FloatArray(n) { 1.2f + r.nextFloat() * 2.2f }
    val sway = FloatArray(n) { 0.4f + r.nextFloat() * 0.8f }
    val phase = FloatArray(n) { r.nextFloat() * 6.2832f }
    val glow = FloatArray(n) { 0.5f + r.nextFloat() * 0.5f }
}
