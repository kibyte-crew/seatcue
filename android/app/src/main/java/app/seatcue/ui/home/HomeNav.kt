package app.seatcue.ui.home

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.motion.ProvideSharedVisibilityScope
import app.seatcue.ui.nav.Routes

fun NavGraphBuilder.homeScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.HOME) {
        ProvideSharedVisibilityScope(this) {
            HomeScreen(
                onOpenAlert = { nav.navigate(Routes.match(it)) }, onCreate = { nav.navigate(Routes.CREATE) },
                onOpenSetup = { nav.navigate(Routes.SETUP) }, onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
    }
}
