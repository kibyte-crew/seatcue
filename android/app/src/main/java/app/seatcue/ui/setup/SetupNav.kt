package app.seatcue.ui.setup

import android.content.Context
import androidx.lifecycle.compose.dropUnlessStarted
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import app.seatcue.AppGraph
import app.seatcue.ui.nav.Routes

fun NavGraphBuilder.setupScreen(nav: NavController, graph: AppGraph) {
    // Dropped once the screen is leaving: a second tap during the slide away would pop the screen below as well.
    composable(Routes.SETUP) { SetupScreen(graph, onBack = dropUnlessStarted { nav.popBackStack() }) }
}

/**
 * Whether the user has ever been shown the Setup checklist. The nav host starts on Home, so the first launch is routed to Setup
 * by whoever owns the start destination: `if (SetupFirstLaunch.pending(context)) nav.navigate(Routes.SETUP)`. Opening the Setup
 * screen (from anywhere) marks it seen. Kept in plain SharedPreferences: it is read synchronously, before any screen is up.
 */
object SetupFirstLaunch {
    private const val FILE = "setup"
    private const val SEEN = "seen"

    fun pending(context: Context): Boolean = !context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(SEEN, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(SEEN, true).apply()
    }
}
