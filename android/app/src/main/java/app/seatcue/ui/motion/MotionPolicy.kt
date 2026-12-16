package app.seatcue.ui.motion

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.seatcue.data.Motion

/**
 * The ONE motion policy for the app (spec 5.8 guardrails). Reduced = the user chose Motion.REDUCED, or left it on SYSTEM while the
 * system animator scale is 0. When it is not allowed every primitive renders its static end state: no infinite transition, no
 * shader time, no one-shot flourish.
 *
 * "Animations run only while the UI is visible": [rememberMotionPolicy] also turns motion off while the host lifecycle is below
 * STARTED, so every infinite loop leaves composition when the app is stopped and restarts on start. This does not depend on the
 * framework pausing its frame clock (the window recomposer does that on a real device, but test compose rules use their own clock,
 * so only this gate is verifiable; `MotionLifecycleTest` pins it).
 */
internal fun motionAllowed(motion: Motion, animatorScale: Float) = when (motion) {
    Motion.FULL -> true
    Motion.REDUCED -> false
    Motion.SYSTEM -> animatorScale != 0f
}

/** Resolved by [SeatCueTheme][app.seatcue.ui.theme.SeatCueTheme]; outside a theme there is no motion (the safe default). */
val LocalMotion = compositionLocalOf { false }

/** True when animations may run. Read it from composition only; never re-read the system setting on the hot path. */
@Composable
fun rememberMotionEnabled(): Boolean = LocalMotion.current

/** Shared durations and easing (ms): micro 150-250, transitions 350-450, emphasis 600-900; springs use damping ratio 0.8. */
object MotionSpec {
    const val MICRO = 200
    const val TRANSITION = 400
    const val EMPHASIS = 750
    const val DAMPING = 0.8f
    val Easing = FastOutSlowInEasing
    fun <T> spring() = spring<T>(dampingRatio = DAMPING)
}

private fun animatorScale(context: Context) =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

/**
 * Resolves [motion] against the system animator scale. The scale is read once and then kept fresh by a ContentObserver (so a
 * change in system settings, even while the app is open, flows through without any per-frame lookup).
 */
@Composable
internal fun rememberMotionPolicy(motion: Motion): Boolean {
    val context = LocalContext.current
    val scale = remember(context) { mutableFloatStateOf(animatorScale(context)) }
    if (motion == Motion.SYSTEM) {
        DisposableEffect(context) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { scale.floatValue = animatorScale(context) }
            }
            scale.floatValue = animatorScale(context)
            context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
            onDispose { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    val visible by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return visible.isAtLeast(Lifecycle.State.STARTED) && motionAllowed(motion, scale.floatValue)
}
