package app.seatcue.ui.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

/** Sub-screens of Settings. */
object SettingsRoutes {
    const val APPEARANCE = "settings/appearance"
    const val INTERVALS = "settings/intervals"
    const val NTFY = "settings/ntfy"
    const val ABOUT = "settings/about"
}

/**
 * Adding a settings section: add its route constant above, a `composable(...)` below, and one [SettingsSection] to [settingsSections]
 * (that list is the order the home of Settings shows).
 */
fun NavGraphBuilder.settingsScreen(nav: NavController, graph: AppGraph) {
    val back: () -> Unit = { nav.popBackStack() }
    composable(Routes.SETTINGS) { SettingsScreen(settingsSections(nav), back) }
    composable(SettingsRoutes.APPEARANCE) { AppearanceScreen(back) }
    composable(SettingsRoutes.INTERVALS) { IntervalsScreen(back) }
    composable(SettingsRoutes.NTFY) { NtfyScreen(back) }
    composable(SettingsRoutes.ABOUT) { AboutScreen(back) }
}

internal fun settingsSections(nav: NavController) = listOf(
    SettingsSection("Appearance", "Theme, colours, motion, app icon") { nav.navigate(SettingsRoutes.APPEARANCE) },
    SettingsSection("Check intervals", "How often seats and shows are checked") { nav.navigate(SettingsRoutes.INTERVALS) },
    SettingsSection("ntfy forwarding", "Also send alerts to an ntfy topic") { nav.navigate(SettingsRoutes.NTFY) },
    SettingsSection("Setup checklist", "Battery, notifications and other things that keep alerts reliable") { nav.navigate(Routes.SETUP) },
    SettingsSection("About & licences", "Version and open-source libraries") { nav.navigate(SettingsRoutes.ABOUT) },
)
