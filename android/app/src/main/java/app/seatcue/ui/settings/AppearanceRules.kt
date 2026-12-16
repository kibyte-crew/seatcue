package app.seatcue.ui.settings

import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId

/** Why a control does not apply right now, or null when it does. Shown in place of the control's helper text. */
internal fun glassDisabledReason(a: Appearance): String? = if (a.theme == ThemeId.FROST) null else "Frost theme only"

internal fun trueBlackDisabledReason(a: Appearance, systemDark: Boolean): String? {
    val dark = when (a.mode) { Mode.DARK -> true; Mode.LIGHT -> false; Mode.SYSTEM -> systemDark }
    return if (dark) null else "Dark mode only"
}
