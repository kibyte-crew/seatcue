package app.seatcue.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt

/** A 0..1 phase that loops forever while motion is enabled; a constant [staticValue] otherwise (no infinite transition exists). */
@Composable
internal fun rememberLoopPhase(periodMs: Int, staticValue: Float = 0f, reverse: Boolean = false): State<Float> {
    if (!rememberMotionRunning()) return remember { mutableFloatStateOf(staticValue) }
    return rememberInfiniteTransition(label = "loop").animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMs, easing = if (reverse) MotionSpec.Easing else LinearEasing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart), label = "loop",
    )
}

/** Slow alpha + scale breathing (watching dot). Static (full size and opacity) under reduced motion. */
@Composable
fun Modifier.breathing(): Modifier {
    val phase = rememberLoopPhase(1200, staticValue = 1f, reverse = true)
    return graphicsLayer { val p = phase.value; alpha = 0.45f + 0.55f * p; scaleX = 0.8f + 0.2f * p; scaleY = scaleX }
}

/** The "Watching" dot. */
@Composable
fun BreathingDot(color: Color, modifier: Modifier = Modifier, diameter: Dp = 7.dp) {
    Canvas(modifier.size(diameter).breathing()) { drawCircle(color) }
}

/** The pulse's loop phase snapped down to [fps] steps per second of a [periodMs] loop, so a 120 Hz display redraws the rings only ~30 times a second. */
internal fun quantisePhase(phase: Float, periodMs: Int, fps: Int = 30): Float {
    val steps = (periodMs * fps / 1000).coerceAtLeast(1)
    return floor(phase * steps) / steps
}

/** Reduced motion draws [STATIC_RING_COUNT] hairlines at these radius multiples, evenly spread up to (never beyond) [maxScale]. */
internal const val STATIC_RING_COUNT = 2
internal fun staticRingScales(count: Int, maxScale: Float): List<Float> = List(count) { i -> 1f + (maxScale - 1f) * (i + 1) / count }

/**
 * [count] rings expanding from the centre of the box and fading, staggered evenly (emphasis, 2.4 s loop). Rings may be larger than
 * the layout size (draw is not clipped), so put them in a small box and let them spill. Reduced motion: two static hairline rings within [maxScale].
 */
@Composable
fun PulseRings(count: Int, color: Color, modifier: Modifier = Modifier, maxScale: Float = 2.6f) {
    val enabled = rememberMotionRunning()
    val loop = rememberLoopPhase(2400)
    val phase = remember(loop) { derivedStateOf { quantisePhase(loop.value, 2400) } }
    Canvas(modifier) {
        val base = size.minDimension / 2f
        val stroke = Stroke(2.dp.toPx())
        if (!enabled) {
            staticRingScales(STATIC_RING_COUNT, maxScale).forEachIndexed { i, k -> drawCircle(color.copy(alpha = 0.3f / (i + 1)), base * k, style = Stroke(1.dp.toPx())) }
            return@Canvas
        }
        for (i in 0 until count) {
            var p = phase.value + i.toFloat() / count
            if (p >= 1f) p -= 1f
            drawCircle(color.copy(alpha = 0.55f * (1f - p)), base * (1f + (maxScale - 1f) * p), style = stroke)
        }
    }
}

/**
 * One gentle horizontal shake (about 450 ms) each time [trigger] turns true after first composition. Moves the layout position
 * (offset), so it is observable; nothing runs at rest and nothing at all under reduced motion.
 */
@Composable
fun Modifier.shakeOnce(trigger: Boolean): Modifier {
    val enabled = rememberMotionEnabled()
    val x = remember { Animatable(0f) }
    val first = remember { booleanArrayOf(true) }
    val amplitude = with(LocalDensity.current) { 8.dp.toPx() }
    LaunchedEffect(trigger) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (!trigger || !enabled) return@LaunchedEffect
        x.animateTo(0f, keyframes {
            durationMillis = 450
            0f at 0; -amplitude at 60; amplitude at 150; -0.7f * amplitude at 240; 0.5f * amplitude at 320; -0.2f * amplitude at 390; 0f at 450
        })
    }
    return offset { IntOffset(x.value.roundToInt(), 0) }
}
