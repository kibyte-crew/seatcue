package app.seatcue.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.ThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One launcher `activity-alias` per icon (declared in the manifest). Exactly one is enabled at any time: the new one is enabled
 * before the others are disabled, so there is never a moment without a launcher entry. DONT_KILL_APP keeps the app running.
 */
object AppIcons {
    const val BOREALIS = "app.seatcue.icon.Borealis"
    const val FROST = "app.seatcue.icon.Frost"
    const val MATERIAL_YOU = "app.seatcue.icon.MaterialYou"
    const val MONO = "app.seatcue.icon.Mono"
    val ALIASES = listOf(BOREALIS, FROST, MATERIAL_YOU, MONO)

    /** The alias [a] asks for: MATCH_THEME follows the theme. */
    fun aliasFor(a: Appearance): String = when (a.appIcon) {
        AppIcon.MATCH_THEME -> when (a.theme) { ThemeId.BOREALIS -> BOREALIS; ThemeId.FROST -> FROST; ThemeId.MATERIAL_YOU -> MATERIAL_YOU }
        AppIcon.BOREALIS -> BOREALIS
        AppIcon.FROST -> FROST
        AppIcon.MATERIAL_YOU -> MATERIAL_YOU
        AppIcon.MONO -> MONO
    }

    fun apply(context: Context, a: Appearance) {
        val pm = context.packageManager
        val target = aliasFor(a)
        fun set(alias: String, state: Int) = pm.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP)
        set(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        ALIASES.filter { it != target }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
    }

    /**
     * Switches the launcher entry only when the resolved alias differs between [old] and [new]; the PackageManager calls run on
     * the IO dispatcher. Returns whether it switched.
     */
    suspend fun applyIfChanged(context: Context, old: Appearance, new: Appearance): Boolean {
        if (aliasFor(old) == aliasFor(new)) return false
        withContext(Dispatchers.IO) { apply(context, new) }
        return true
    }
}
