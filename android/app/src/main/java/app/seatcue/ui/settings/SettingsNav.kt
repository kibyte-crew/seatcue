package app.seatcue.ui.settings

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.dropUnlessStarted
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.data.Prefs
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.city.CityListHolder
import app.seatcue.ui.city.rememberCityList
import androidx.compose.runtime.Composable
import app.seatcue.ui.motion.MOTION_PARKED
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
    composable(Routes.SETTINGS) { SettingsHost(graph, settingsSections(nav), backUnlessLeaving(nav)) }
    composable(SettingsRoutes.APPEARANCE) { AppearanceScreen(backUnlessLeaving(nav)) }
    composable(SettingsRoutes.INTERVALS) { IntervalsScreen(backUnlessLeaving(nav)) }
    composable(SettingsRoutes.NTFY) { NtfyScreen(backUnlessLeaving(nav)) }
    composable(SettingsRoutes.ABOUT) { AboutScreen(onBack = backUnlessLeaving(nav)) }
}

/** Back from the screen being composed, dropped once that screen is leaving: a second tap during the slide away would pop the screen below as well. */
@Composable
private fun backUnlessLeaving(nav: NavController): () -> Unit = dropUnlessStarted { nav.popBackStack() }

internal fun settingsSections(nav: NavController) = listOf(
    SettingsSection("Appearance", if (MOTION_PARKED) "Theme, colours, app icon" else "Theme, colours, motion, app icon", group = 1, icon = SymbolIcons.Palette) { nav.navigate(SettingsRoutes.APPEARANCE) },
    SettingsSection("Check intervals", "How often seats and shows are checked", group = 1, icon = SymbolIcons.Timer) { nav.navigate(SettingsRoutes.INTERVALS) },
    SettingsSection("ntfy forwarding", "Also send alerts to an ntfy topic", group = 1, icon = SymbolIcons.Notifications) { nav.navigate(SettingsRoutes.NTFY) },
    SettingsSection("Setup checklist", "Battery, notifications and other things that keep alerts reliable", group = 2, icon = SymbolIcons.VerifiedUser) { nav.navigate(Routes.SETUP) },
    SettingsSection("About & licences", "Version and open-source libraries", group = 2, icon = SymbolIcons.Info) { nav.navigate(SettingsRoutes.ABOUT) },
)

/** Settings wired to the app: the stored city (Hyderabad until one is picked, as on Home), the shared city list, and writing the pick to prefs. */
@Composable
internal fun SettingsHost(graph: AppGraph, sections: List<SettingsSection>, onBack: () -> Unit, cityList: CityListHolder = rememberCityList(graph)) {
    val scope = rememberCoroutineScope()
    val city by graph.prefs.defaultCity.collectAsState(Prefs.FALLBACK_CITY)
    val cities by cityList.state.collectAsState()
    SettingsScreen(sections, city, cities, cityList::load, { c -> scope.launch { graph.prefs.setDefaultCity(c) } }, onBack)
}
