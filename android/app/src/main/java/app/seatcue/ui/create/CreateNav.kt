package app.seatcue.ui.create

import androidx.lifecycle.compose.dropUnlessStarted
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

fun NavGraphBuilder.createScreen(nav: NavController, graph: AppGraph) {
    // `create` (blank) or `create?from=<alertId>` ("Watch again": pre-filled from that alert).
    composable(Routes.CREATE_PATTERN, arguments = listOf(navArgument(Routes.CREATE_FROM_ARG) { type = NavType.LongType; defaultValue = -1L })) { entry ->
        CreateScreen(
            from = entry.arguments?.getLong(Routes.CREATE_FROM_ARG)?.takeIf { it >= 0 },
            onDone = { nav.popBackStack(Routes.HOME, inclusive = false) },
            onExit = dropUnlessStarted { nav.popBackStack() },   // dropped once the screen is leaving: a second tap during the slide away would pop Home as well
        )
    }
}
