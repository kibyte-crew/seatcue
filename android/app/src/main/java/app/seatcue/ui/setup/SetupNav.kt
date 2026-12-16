package app.seatcue.ui.setup

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Placeholder
import app.seatcue.ui.nav.Routes

/** Placeholder until the setup feature lands: replace the body, keep the signature. */
fun NavGraphBuilder.setupScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.SETUP) { Placeholder("Setup") }
}
