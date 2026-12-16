package app.seatcue.ui.match

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import app.seatcue.AppGraph
import app.seatcue.ui.motion.ProvideSharedVisibilityScope
import app.seatcue.ui.nav.Routes

/** `match/{alertId}`, also reached by `seatcue://match/{alertId}` (notifications and the alarm). */
fun NavGraphBuilder.matchScreen(nav: NavController, graph: AppGraph) {
    composable(
        Routes.MATCH, arguments = listOf(navArgument(Routes.MATCH_ARG) { type = NavType.LongType }),
        deepLinks = listOf(navDeepLink { uriPattern = Routes.MATCH_LINK }),
    ) { entry ->
        ProvideSharedVisibilityScope(this) {
            MatchScreen(
                entry.arguments?.getLong(Routes.MATCH_ARG) ?: -1L,
                // Back to Home; the alert stays active.
                onKeepWatching = { if (!nav.popBackStack(Routes.HOME, false)) nav.navigate(Routes.HOME) },
            )
        }
    }
}
