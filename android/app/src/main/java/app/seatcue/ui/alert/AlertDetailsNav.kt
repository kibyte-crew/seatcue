package app.seatcue.ui.alert

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

/** `alert/{alertId}`: what a tap on an alert without a match opens. */
fun NavGraphBuilder.alertDetailsScreen(nav: NavController, graph: AppGraph) {
    composable(Routes.ALERT, arguments = listOf(navArgument(Routes.ALERT_ARG) { type = NavType.LongType })) { entry ->
        AlertDetailsScreen(
            entry.arguments?.getLong(Routes.ALERT_ARG) ?: -1L,
            onBack = { nav.popBackStack() },
            onOpenSetup = { nav.navigate(Routes.SETUP) },
            onWatchAgain = { nav.navigate(Routes.createFrom(it)) },
            // Home does the delete, with its undo: hand it the id and go back.
            onDelete = { id ->
                nav.previousBackStackEntry?.savedStateHandle?.set(Routes.DELETE_RESULT, id)
                nav.popBackStack()
            },
        )
    }
}
