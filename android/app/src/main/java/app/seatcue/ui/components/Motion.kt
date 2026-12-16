package app.seatcue.ui.components

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.seatcue.data.Motion
import app.seatcue.ui.theme.LocalAppearance

/** Reduced motion = the user chose Motion.REDUCED, or left it on SYSTEM while the system animator scale is 0. */
internal fun motionAllowed(motion: Motion, animatorScale: Float) = when (motion) {
    Motion.FULL -> true
    Motion.REDUCED -> false
    Motion.SYSTEM -> animatorScale != 0f
}

@Composable
internal fun rememberMotionAllowed(): Boolean {
    val motion = LocalAppearance.current.animations
    val resolver = LocalContext.current.contentResolver
    return remember(motion) { motionAllowed(motion, Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)) }
}
