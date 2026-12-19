package app.seatcue.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** Picker / launcher name of each alias (the alias names themselves never change: renaming one breaks launcher shortcuts). */
    fun labelFor(alias: String): String = when (alias) { BOREALIS -> "Teal"; FROST -> "Light"; MATERIAL_YOU -> "Dark"; else -> "Mono" }

    /**
     * The alias [a] asks for. MATCH_THEME follows the theme: Frost is Light, or Dark (the Material You alias) when the
     * app is dark ([systemDark] decides for Mode.SYSTEM), Material You is Dark.
     */
    fun aliasFor(a: Appearance, systemDark: Boolean): String = when (a.appIcon) {
        AppIcon.MATCH_THEME -> when (a.theme) {
            ThemeId.FROST -> if (a.mode == Mode.DARK || (a.mode == Mode.SYSTEM && systemDark)) MATERIAL_YOU else FROST
            ThemeId.MATERIAL_YOU -> MATERIAL_YOU
        }
        AppIcon.BOREALIS -> BOREALIS
        AppIcon.FROST -> FROST
        AppIcon.MATERIAL_YOU -> MATERIAL_YOU
        AppIcon.MONO -> MONO
    }

    /** Whether the system is in dark mode, which decides the icon for Frost + "Mode: System". */
    fun systemDark(context: Context) =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun apply(context: Context, a: Appearance) {
        val pm = context.packageManager
        val target = aliasFor(a, systemDark(context))
        fun set(alias: String, state: Int) = pm.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP)
        set(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        ALIASES.filter { it != target }.forEach { set(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
    }

    /** The alias the manifest enables by default (the others are `android:enabled="false"`): what a DEFAULT component state means. */
    private val MANIFEST_DEFAULT = BOREALIS
    private val lock = Mutex()

    private fun isEnabled(pm: PackageManager, context: Context, alias: String) =
        when (pm.getComponentEnabledSetting(ComponentName(context, alias))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == MANIFEST_DEFAULT
            else -> false
        }

    /** The alias that is enabled now (the icon the launcher shows), or null when none reports enabled. */
    fun enabledAlias(context: Context): String? {
        val pm = context.packageManager
        return ALIASES.firstOrNull { isEnabled(pm, context, it) }
    }

    /**
     * Makes the launcher match [a], whatever state it is in now: reads which aliases are actually enabled and only if that differs
     * from the wanted one does it enable it and disable the rest. Safe to call any number of times (e.g. after every save, and
     * once at app start); calls run one at a time on the IO dispatcher, so the last call wins. Returns whether it switched anything.
     * [setState] is the PackageManager write, replaceable for tests.
     */
    suspend fun sync(
        context: Context, a: Appearance,
        setState: (ComponentName, Int) -> Unit = { c, s -> context.packageManager.setComponentEnabledSetting(c, s, PackageManager.DONT_KILL_APP) },
    ): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val target = aliasFor(a, systemDark(context))
            if (ALIASES.filter { isEnabled(pm, context, it) } == listOf(target)) return@withContext false
            setState(ComponentName(context, target), PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            ALIASES.filter { it != target }.forEach { setState(ComponentName(context, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED) }
            true
        }
    }
}
