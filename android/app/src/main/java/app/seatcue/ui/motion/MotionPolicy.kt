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
 * [LocalMotion] is the user/system policy ONLY. One-shot animations (light sweep, drop-in, shake, seat cascade, glow pulse,
 * ripple, shared transitions) key on it, so they run once and never replay when the app returns from the background.
 *
 * "Animations run only while the UI is visible": [LocalMotionRunning] = policy AND host lifecycle >= STARTED. Only continuous loops
 * (aurora time, particles, pulse rings, breathing dot, shimmer, drift) read it, so they leave composition when the app is stopped
 * and restart on start. This does not rely on the framework pausing its frame clock (the window recomposer does on a real device,
 * but test compose rules use their own clock); `MotionLifecycleTest` pins both halves.
 */
internal fun motionAllowed(motion: Motion, animatorScale: Float) = when (motion) {
    Motion.FULL -> true
    Motion.REDUCED -> false
    Motion.SYSTEM -> animatorScale != 0f
}

/**
 * The one switch that parks all motion (mock-parity design 6): while true, [LocalMotion] and [LocalMotionRunning] are always false
 * and the aurora is never composed (a static glow is drawn instead). The code and the stored Appearance prefs stay intact.
 */
const val MOTION_PARKED = false

/** [MOTION_PARKED] at runtime; only motion tests flip it, to exercise the parked code. */
internal var motionParked = MOTION_PARKED

/** Resolved by [SeatCueTheme][app.seatcue.ui.theme.SeatCueTheme]; outside a theme there is no motion (the safe default). */
val LocalMotion = compositionLocalOf { false }

/** Policy AND visible (lifecycle >= STARTED): for infinite/continuous loops only. */
val LocalMotionRunning = compositionLocalOf { false }

/** True when continuous loops may run right now. One-shots must use [rememberMotionEnabled] instead. */
@Composable
fun rememberMotionRunning(): Boolean = LocalMotionRunning.current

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

internal fun animatorScale(context: Context) =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

/**
 * Resolves [motion] against the system animator scale. The scale is read once and then kept fresh by a ContentObserver (so a
 * change in system settings, even while the app is open, flows through without any per-frame lookup).
 */
@Composable
internal fun rememberMotionPolicy(motion: Motion, ignoreParked: Boolean = false): Boolean {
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
    return (ignoreParked || !motionParked) && motionAllowed(motion, scale.floatValue)
}

/** [policy] while the host is at least STARTED; false while stopped. */
@Composable
internal fun rememberMotionRunningPolicy(policy: Boolean): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return policy && state.isAtLeast(Lifecycle.State.STARTED)
}

/**
 * Platform screen/sheet motion (design 6: only the signature effects are parked): true unless the user chose Reduced or the system
 * animator scale is 0. Use it for the horizontal slide between screens, not for aurora-like loops.
 */
@Composable
fun rememberSlideMotion(): Boolean = rememberMotionPolicy(app.seatcue.ui.theme.LocalAppearance.current.animations, ignoreParked = true)
