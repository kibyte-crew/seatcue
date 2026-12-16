package app.seatcue.ui.create

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Placeholder
import app.seatcue.ui.nav.Routes

/** Placeholder until the create feature lands: replace the body, keep the signature. */
fun NavGraphBuilder.createScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.CREATE) { Placeholder("Create alert") }
}
