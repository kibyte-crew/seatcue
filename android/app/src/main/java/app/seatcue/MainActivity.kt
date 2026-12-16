package app.seatcue

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.util.Consumer
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import app.seatcue.alert.AlarmService
import app.seatcue.data.Appearance
import app.seatcue.service.ServiceController
import app.seatcue.ui.home.HomeScreen
import app.seatcue.ui.motion.ProvideSharedVisibilityScope
import app.seatcue.ui.motion.SeatCueSharedLayout
import app.seatcue.ui.theme.SeatCueTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stopAlarmIfOpenedFromMatchLink(intent)
        setContent {
            val appearance by appGraph.prefs.appearance.collectAsState(Appearance())
            SeatCueTheme(appearance) {
                Surface(Modifier.fillMaxSize()) { SeatCueNav(this@MainActivity) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stopAlarmIfOpenedFromMatchLink(intent)
    }

    /** `seatcue://match/<alertId>` (alarm and match notifications; the Match screen itself comes later): only the alarm's own tap ends the ringing. */
    private fun stopAlarmIfOpenedFromMatchLink(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_ALARM, false) == true) AlarmService.dismiss(this)
    }

    override fun onResume() {
        super.onResume()
        // The foreground is where a foreground service may be started from: this brings the watch back after a force-stop.
        ServiceController.syncInBackground(this)
    }

    companion object {
        const val EXTRA_ALERT_ID = "alertId"
        const val EXTRA_FROM_ALARM = "fromAlarm"
    }
}

object Routes {
    const val HOME = "home"
    const val CREATE = "create"
    const val MATCH = "match/{alertId}"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    fun match(alertId: Long) = "match/$alertId"
}

/**
 * The app's screens. Home is real; the others are placeholders until their tasks land. `seatcue://match/<alertId>` (match and alarm
 * notifications) opens the match route, on launch and on a new intent. Everything sits in a [SeatCueSharedLayout] and each
 * destination provides its visibility scope, so Home's poster tiles can morph into the match screen's hero.
 */
@Composable
private fun SeatCueNav(activity: ComponentActivity) {
    val nav = rememberNavController()
    DisposableEffect(nav, activity) {
        val listener = Consumer<Intent> { nav.handleDeepLink(it) }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
    SeatCueSharedLayout(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                ProvideSharedVisibilityScope(this) {
                    HomeScreen(
                        onOpenAlert = { nav.navigate(Routes.match(it)) }, onCreate = { nav.navigate(Routes.CREATE) },
                        onOpenSetup = { nav.navigate(Routes.SETUP) }, onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                    )
                }
            }
            composable(Routes.CREATE) { Placeholder("Create alert") }
            composable(
                Routes.MATCH, arguments = listOf(navArgument("alertId") { type = NavType.LongType }),
                deepLinks = listOf(navDeepLink { uriPattern = "seatcue://match/{alertId}" }),
            ) { ProvideSharedVisibilityScope(this) { Placeholder("Match") } }
            composable(Routes.SETUP) { Placeholder("Setup") }
            composable(Routes.SETTINGS) { Placeholder("Settings") }
        }
    }
}

@Composable
private fun Placeholder(name: String) {
    Box(Modifier.fillMaxSize(), Alignment.Center) { Text(name) }
}
