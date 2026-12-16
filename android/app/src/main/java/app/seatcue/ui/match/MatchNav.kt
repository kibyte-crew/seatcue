package app.seatcue.ui.match

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Placeholder
import app.seatcue.ui.nav.Routes
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import app.seatcue.ui.motion.ProvideSharedVisibilityScope
/** Placeholder until the match feature lands: replace the body, keep the signature. */
fun NavGraphBuilder.matchScreen(nav: NavController, graph: AppGraph) {
    composable(
        Routes.MATCH, arguments = listOf(navArgument(Routes.MATCH_ARG) { type = NavType.LongType }),
        deepLinks = listOf(navDeepLink { uriPattern = Routes.MATCH_LINK }),
    ) { ProvideSharedVisibilityScope(this) { Placeholder("Match") } }
}
