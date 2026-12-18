package app.seatcue.ui.nav

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.core.util.Consumer
import android.content.Intent
import android.net.Uri
import androidx.navigation.NavController
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import app.seatcue.MainActivity
import app.seatcue.appGraph
import app.seatcue.ui.alert.alertDetailsScreen
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.create.createScreen
import app.seatcue.ui.home.homeScreen
import app.seatcue.ui.match.matchScreen
import app.seatcue.ui.settings.settingsScreen
import app.seatcue.ui.setup.SetupFirstLaunch
import app.seatcue.ui.setup.setupScreen
import dev.chrisbanes.haze.HazeState

/** Parked motion: screens change with a plain horizontal slide (no fade, so no blended double exposure). */
private val SlideSpec = tween<IntOffset>(300, easing = FastOutSlowInEasing)

/** Route strings and builders: the one place features learn each other's addresses. */
object Routes {
    const val HOME = "home"
    const val CREATE = "create"
    const val MATCH = "match/{alertId}"
    const val ALERT = "alert/{alertId}"
    const val ALERT_ARG = "alertId"
    /** Blank, or pre-filled from an ended alert ("Watch again"). */
    const val CREATE_PATTERN = "create?from={from}"
    const val CREATE_FROM_ARG = "from"
    /** Set on Home's back stack entry by Alert details: the alert to delete, with Home's undo. */
    const val DELETE_RESULT = "deleteAlertId"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val MATCH_ARG = "alertId"
    const val MATCH_LINK = "seatcue://match/{alertId}"
    fun match(alertId: Long) = "match/$alertId"
    fun alert(alertId: Long) = "alert/$alertId"
    fun createFrom(alertId: Long) = "create?from=$alertId"
}

/** The alert id of a `seatcue://match/<alertId>` link, or null for anything else. */
internal fun matchAlertId(uri: Uri?): Long? =
    uri?.takeIf { it.scheme == "seatcue" && it.host == "match" }?.pathSegments?.singleOrNull()?.toLongOrNull()

/**
 * Shows the match screen with Home underneath (so Back goes Home, not out of the app), whatever is on the stack now. Idempotent:
 * already there means nothing to do, and the match is single-top.
 */
internal fun NavController.openMatch(alertId: Long) {
    val here = currentBackStackEntry
    if (here?.destination?.route == Routes.MATCH && here.arguments?.getLong(Routes.MATCH_ARG) == alertId &&
        previousBackStackEntry?.destination?.route == Routes.HOME
    ) return
    if (!popBackStack(Routes.HOME, false)) navigate(Routes.HOME) { popUpTo(graph.id) { inclusive = true } }
    navigate(Routes.match(alertId)) { launchSingleTop = true }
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
        val listener = Consumer<Intent> { intent -> matchAlertId(intent.data)?.let(nav::openMatch) ?: nav.handleDeepLink(intent) }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
    // Launched straight onto a match link the NavHost has already opened the match; give it its Home.
    var linkHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(nav) {
        if (!linkHandled) {
            linkHandled = true
            val link = matchAlertId(activity.intent?.data)
            // First launch: Setup over Home, once (Setup marks itself seen). A link or the alarm's tap goes where it points instead.
            if (link != null) nav.openMatch(link)
            else if (activity.intent?.data == null && activity.intent?.getBooleanExtra(MainActivity.EXTRA_FROM_ALARM, false) != true &&
                SetupFirstLaunch.pending(activity)
            ) nav.navigate(Routes.SETUP)
        }
    }
    // One Haze backdrop for every screen: each screen's background marks itself as a source, and glass cards (Frost) blur it.
    val haze = remember { HazeState() }
    CompositionLocalProvider(LocalHazeState provides haze) {
        NavHost(
            nav, startDestination = Routes.HOME, modifier = Modifier.fillMaxSize(),
            enterTransition = { slideInHorizontally(SlideSpec) { it } },
            exitTransition = { slideOutHorizontally(SlideSpec) { -it / 4 } },
            popEnterTransition = { slideInHorizontally(SlideSpec) { -it / 4 } },
            popExitTransition = { slideOutHorizontally(SlideSpec) { it } },
            // Back gesture: the same slide as Back (the library default is a scale-out to 70 % with a fade-in, owner: "worst").
            predictivePopEnterTransition = { slideInHorizontally(SlideSpec) { -it / 4 } },
            predictivePopExitTransition = { slideOutHorizontally(SlideSpec) { it } },
        ) {
            homeScreen(nav, graph)
            createScreen(nav, graph)
            matchScreen(nav, graph)
            alertDetailsScreen(nav, graph)
            setupScreen(nav, graph)
            settingsScreen(nav, graph)
        }
    }
}
