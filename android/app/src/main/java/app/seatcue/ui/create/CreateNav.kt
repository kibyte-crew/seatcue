package app.seatcue.ui.create

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

fun NavGraphBuilder.createScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.CREATE) {
        CreateScreen(
            onDone = { nav.popBackStack(Routes.HOME, inclusive = false) },
            onExit = { nav.popBackStack() },
        )
    }
}
