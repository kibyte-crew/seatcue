package app.seatcue.ui.nav

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.core.util.Consumer
import android.content.Intent
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import app.seatcue.appGraph
import app.seatcue.ui.create.createScreen
import app.seatcue.ui.home.homeScreen
import app.seatcue.ui.match.matchScreen
import app.seatcue.ui.motion.SeatCueSharedLayout
import app.seatcue.ui.settings.settingsScreen
import app.seatcue.ui.setup.setupScreen

/** Route strings and builders: the one place features learn each other's addresses. */
object Routes {
    const val HOME = "home"
    const val CREATE = "create"
    const val MATCH = "match/{alertId}"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val MATCH_ARG = "alertId"
    const val MATCH_LINK = "seatcue://match/{alertId}"
    fun match(alertId: Long) = "match/$alertId"
}

/**
 * The app's graph. Each feature contributes its destinations through one `NavGraphBuilder.xxxScreen(nav, graph)` extension in its
 * own package (`ui/<feature>/<Feature>Nav.kt`), so features are built independently. `seatcue://match/<alertId>` is handled on
 * launch (by the NavHost) and on a new intent (here). The shared layout lets Home's tiles morph into the destination's hero.
 */
@Composable
fun SeatCueNav(activity: ComponentActivity) {
    val nav = rememberNavController()
    val graph = activity.appGraph
    DisposableEffect(nav, activity) {
        val listener = Consumer<Intent> { nav.handleDeepLink(it) }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
    SeatCueSharedLayout(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = Routes.HOME) {
            homeScreen(nav, graph)
            createScreen(nav, graph)
            matchScreen(nav, graph)
            setupScreen(nav, graph)
            settingsScreen(nav, graph)
        }
    }
}
