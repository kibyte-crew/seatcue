package app.seatcue.ui.motion

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import app.seatcue.data.Motion
import app.seatcue.ui.theme.LocalSeatCueTokens

/**
 * App-opening animation (polish 29, option B: mesh bloom from the icon). Tune everything here.
 * Total = [BLOOM_MS] + [HOLD_MS] + [DISSOLVE_MS]: the backdrop blooms out from the icon, the glowing icon holds, then it dissolves into Home.
 */
object OpeningTimings {
    const val BLOOM_MS = 250L
    const val HOLD_MS = 450L
    const val DISSOLVE_MS = 250L
    const val TOTAL_MS = BLOOM_MS + HOLD_MS + DISSOLVE_MS
    /** The icon shrinks to this while it dissolves. */
    const val ICON_END_SCALE = 0.85f
}

/** One frame of the opening: [bloom] 0..1 (backdrop spread and glow), the icon's [iconScale]/[iconAlpha], and the [cover] (opaque backdrop) alpha. */
data class OpeningFrame(val bloom: Float, val iconScale: Float, val iconAlpha: Float, val cover: Float)

private fun smooth(t: Float) = t * t * (3f - 2f * t)

/** The frame at [elapsedMs]; before the start it is the splash look (no bloom), after the end everything is gone. */
fun openingFrame(elapsedMs: Long): OpeningFrame {
    val t = elapsedMs.coerceAtLeast(0)
    val bloomEnd = OpeningTimings.BLOOM_MS
    val holdEnd = bloomEnd + OpeningTimings.HOLD_MS
    return when {
        t < bloomEnd -> OpeningFrame(smooth(t / bloomEnd.toFloat()), 1f, 1f, 1f)
        t < holdEnd -> OpeningFrame(1f, 1f, 1f, 1f)
        t < OpeningTimings.TOTAL_MS -> {
            val u = smooth((t - holdEnd) / OpeningTimings.DISSOLVE_MS.toFloat())
            OpeningFrame(1f - u, 1f - (1f - OpeningTimings.ICON_END_SCALE) * u, 1f - u, 1f - u)
        }
        else -> OpeningFrame(0f, OpeningTimings.ICON_END_SCALE, 0f, 0f)
    }
}

/** Opening length for the current motion policy: zero (instant) when animations are off, by the app setting or the system animator scale. */
internal fun openingDurationMs(motion: Motion, animatorScale: Float, parked: Boolean = motionParked): Long =
    if (!parked && motionAllowed(motion, animatorScale)) OpeningTimings.TOTAL_MS else 0L

internal fun openingDurationMs(context: Context, motion: Motion): Long = openingDurationMs(motion, animatorScale(context))

/** What the activity's splash exit hands over: the icon as the splash drew it, and its on-screen size and centre. */
class SplashHandoff(val icon: Drawable?, val iconSizePx: Float, val centre: Offset?, val remove: () -> Unit)

/**
 * The splash exit entry point: instant (just remove the splash) when [durationMs] is 0, otherwise [startBloom] takes over and is
 * responsible for removing the splash once its first frame is drawn.
 */
internal fun handleSplashExit(durationMs: Long, remove: () -> Unit, startBloom: () -> Unit) {
    if (durationMs <= 0L) remove() else startBloom()
}

/** The bloom over Home, drawn from the first frame at the splash's own look so removing the splash view does not flicker. */
@Composable
fun OpeningOverlay(handoff: SplashHandoff, onDone: () -> Unit) {
    val tokens = LocalSeatCueTokens.current
    val elapsed = remember { mutableLongStateOf(-1L) }
    LaunchedEffect(Unit) {
        // Let the overlay (still at the splash look) reach the screen, then drop the splash and start the clock.
        withFrameNanos { }
        withFrameNanos { }
        handoff.remove()
        var start = -1L
        while (true) {
            val done = withFrameNanos { now ->
                if (start < 0) start = now
                elapsed.longValue = (now - start) / 1_000_000L
                elapsed.longValue >= OpeningTimings.TOTAL_MS
            }
            if (done) break
        }
        onDone()
    }
    val f = openingFrame(elapsed.longValue)
    Canvas(Modifier.fillMaxSize().testTag("opening-overlay")) {
        val centre = handoff.centre ?: Offset(size.width / 2f, size.height / 2f)
        if (f.cover > 0f) drawRect(tokens.bg.copy(alpha = f.cover))
        // The mesh fields grow out of the icon to their places; the icon's soft glow breathes with the bloom.
        for (b in tokens.glow) {
            val rx = b.radius * size.width * (0.35f + 0.65f * f.bloom)
            val ry = if (b.radiusY > 0f) b.radiusY * size.height * (0.35f + 0.65f * f.bloom) else rx
            val c = Offset(centre.x + (b.x * size.width - centre.x) * f.bloom, centre.y + (b.y * size.height - centre.y) * f.bloom)
            val col = b.color.copy(alpha = b.color.alpha * f.bloom)
            withTransform({ translate(c.x, c.y); scale(1f, ry / rx, Offset.Zero) }) {
                drawCircle(Brush.radialGradient(listOf(col, Color.Transparent), Offset.Zero, rx), rx, Offset.Zero)
            }
        }
        val glowR = handoff.iconSizePx * 1.1f
        drawCircle(Brush.radialGradient(listOf(tokens.accent.copy(alpha = 0.45f * f.bloom), Color.Transparent), centre, glowR), glowR, centre)
        handoff.icon?.let { d ->
            val half = (handoff.iconSizePx / 2f).toInt()
            d.setBounds(-half, -half, half, half)
            d.alpha = (255 * f.iconAlpha).toInt()
            drawIntoCanvas { c ->
                c.nativeCanvas.save()
                c.nativeCanvas.translate(centre.x, centre.y)
                c.nativeCanvas.scale(f.iconScale, f.iconScale)
                d.draw(c.nativeCanvas)
                c.nativeCanvas.restore()
            }
        }
    }
}
