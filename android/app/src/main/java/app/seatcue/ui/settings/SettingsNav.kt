package app.seatcue.ui.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.city.rememberCityList
import app.seatcue.ui.nav.Routes
import kotlinx.coroutines.launch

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
    composable(Routes.SETTINGS) {
        val cityList = rememberCityList(graph)
        val scope = rememberCoroutineScope()
        val city by graph.prefs.defaultCity.collectAsState(null)
        SettingsScreen(settingsSections(nav), city, cityList.state, cityList::load, { c -> scope.launch { graph.prefs.setDefaultCity(c) } }, back)
    }
    composable(SettingsRoutes.APPEARANCE) { AppearanceScreen(back) }
    composable(SettingsRoutes.INTERVALS) { IntervalsScreen(back) }
    composable(SettingsRoutes.NTFY) { NtfyScreen(back) }
    composable(SettingsRoutes.ABOUT) { AboutScreen(back) }
}

internal fun settingsSections(nav: NavController) = listOf(
    SettingsSection("Appearance", "Theme, colours, motion, app icon", group = 1) { nav.navigate(SettingsRoutes.APPEARANCE) },
    SettingsSection("Check intervals", "How often seats and shows are checked", group = 1) { nav.navigate(SettingsRoutes.INTERVALS) },
    SettingsSection("ntfy forwarding", "Also send alerts to an ntfy topic", group = 1) { nav.navigate(SettingsRoutes.NTFY) },
    SettingsSection("Setup checklist", "Battery, notifications and other things that keep alerts reliable", group = 2) { nav.navigate(Routes.SETUP) },
    SettingsSection("About & licences", "Version and open-source libraries", group = 2) { nav.navigate(SettingsRoutes.ABOUT) },
)
