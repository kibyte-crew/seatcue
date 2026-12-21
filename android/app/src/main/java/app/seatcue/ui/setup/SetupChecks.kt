package app.seatcue.ui.setup

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.seatcue.appGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** One line of the setup checklist. [fixIntent] opens the system screen that fixes it (null: nothing to open, or informational). */
data class SetupItem(val id: String, val label: String, val ok: Boolean, val fixIntent: Intent?)

/**
 * The checklist behind the home warning banner and the Setup screen. Reads system state on every [items] call, so call it again
 * when the app returns from a settings screen. [citySet] reads the default city from Prefs (a blocking DataStore read by default:
 * call [items] off the main thread).
 */
class SetupChecks(
    private val context: Context,
    private val manufacturer: String = Build.MANUFACTURER,
    private val citySet: () -> Boolean = { runBlocking { context.appGraph.prefs.defaultCity.first() != null } },
) {
    fun items(): List<SetupItem> = buildList {
        val pkg = context.packageName
        val pkgUri = Uri.parse("package:$pkg")

        add(SetupItem("notifications", "Notifications allowed", NotificationManagerCompat.from(context).areNotificationsEnabled(),
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)))

        val fullScreenOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        add(SetupItem("fullScreen", "Alarm can open over the lock screen", fullScreenOk,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri) else null))

        // THE setting that keeps the watch alive: it lets the service restart within seconds after being killed and survive deep Doze.
        add(SetupItem("battery", "Battery usage unrestricted", context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg),
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)))

        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.S_V2) {
            add(SetupItem("exactAlarms", "Exact alarms allowed", context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)))
        }

        brandStep(manufacturer)?.let { add(SetupItem("brand", it, ok = true, fixIntent = brandSettingsIntent(manufacturer))) }

        add(SetupItem("city", "Default city chosen", citySet(), null))
    }

    companion object {
        /** Missing any of these makes the watch unreliable or the alarm silent: the home screen shows its warning banner. */
        val CRITICAL = setOf("notifications", "battery", "fullScreen")

        /** The maker's own battery page when it has a known one (Samsung's Device Care > Battery, one tap from "Background usage limits"), else Android's battery-optimisation list. */
        internal fun brandSettingsIntent(manufacturer: String): Intent = when (manufacturer.trim().lowercase()) {
            "samsung" -> Intent().setClassName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
            else -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }

        /** Informational text for makers whose own battery manager kills background apps beyond stock Android; null for the rest. */
        internal fun brandStep(manufacturer: String): String? = when (manufacturer.trim().lowercase()) {
            "samsung" -> "Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add SeatCue."
            "oneplus" -> "OnePlus: Settings > Battery > Battery optimisation > SeatCue > Don't optimise, and allow Auto-launch."
            "xiaomi", "redmi", "poco" -> "Xiaomi: Settings > Apps > SeatCue > Battery saver > No restrictions, and turn on Autostart."
            "vivo", "iqoo" -> "Vivo: Settings > Battery > Background power consumption > SeatCue > Allow, and allow Autostart."
            "oppo", "realme" -> "Oppo: Settings > Battery > SeatCue > Allow background activity, and allow Auto-launch."
            else -> null
        }
    }
}
