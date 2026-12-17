package app.seatcue.ui.alert

import androidx.lifecycle.compose.dropUnlessStarted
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
        val alertId = entry.arguments?.getLong(Routes.ALERT_ARG) ?: -1L
        // Dropped once this screen is leaving: a second tap during the slide away would pop Home as well (a blank screen, or a cancelled delete).
        // Started, not resumed: the screen goes back by itself for an alert that is gone, and that may be while it is still sliding in.
        val back = dropUnlessStarted { nav.popBackStack() }
        // Home does the delete, with its undo: hand it the id and go back.
        val delete = dropUnlessStarted {
            nav.previousBackStackEntry?.savedStateHandle?.set(Routes.DELETE_RESULT, alertId)
            nav.popBackStack()
        }
        AlertDetailsScreen(
            alertId,
            onBack = back,
            onOpenSetup = { nav.navigate(Routes.SETUP) },
            onWatchAgain = { nav.navigate(Routes.createFrom(it)) },
            onDelete = { delete() },
        )
    }
}
