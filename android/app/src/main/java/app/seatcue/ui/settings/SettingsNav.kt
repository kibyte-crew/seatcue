package app.seatcue.ui.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Placeholder
import app.seatcue.ui.nav.Routes

/** Placeholder until the settings feature lands: replace the body, keep the signature. */
fun NavGraphBuilder.settingsScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.SETTINGS) { Placeholder("Settings") }
}
