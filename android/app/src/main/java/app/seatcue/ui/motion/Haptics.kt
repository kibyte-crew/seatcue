package app.seatcue.ui.motion

import android.view.HapticFeedbackConstants
import android.view.View

/** Haptic ticks via [View.performHapticFeedback]; without the IGNORE_GLOBAL_SETTING flag the system haptic setting is honoured. */
object Haptics {
    fun tick(view: View) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun confirm(view: View) { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
}
