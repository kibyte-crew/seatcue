package app.seatcue.ui.nav

import android.app.Application
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import app.seatcue.AppGraph
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.quietSpec
import app.seatcue.testutil.ImagesNeverLoadRule
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.alert.alertDetailsScreen
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.home.homeScreen
import app.seatcue.ui.settings.SettingsRoutes
import app.seatcue.ui.settings.settingsScreen
import app.seatcue.ui.setup.setupScreen
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A second tap on a back or Delete button while the screen is still sliding away must not pop again: that emptied the back stack (a
 * blank screen) and, on Delete, popped Home too and cancelled the delete. The real Home, Alert details, Settings and Setup wiring, with the
 * real slide. (Create is wired the same way but needs the network; it is not driven here.)
 */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DoubleBackTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(ImagesNeverLoadRule()).around(compose)

    private val graph: AppGraph = ApplicationProvider.getApplicationContext<Application>().appGraph
    private lateinit var nav: NavHostController
    private val slide = tween<androidx.compose.ui.unit.IntOffset>(300, easing = FastOutSlowInEasing)

    private fun launch() = compose.setContent {
        nav = rememberNavController()
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            NavHost(
                nav, startDestination = Routes.HOME,
                enterTransition = { slideInHorizontally(slide) { it } }, exitTransition = { slideOutHorizontally(slide) { -it / 4 } },
                popEnterTransition = { slideInHorizontally(slide) { -it / 4 } }, popExitTransition = { slideOutHorizontally(slide) { it } },
            ) {
                homeScreen(nav, graph)
                alertDetailsScreen(nav, graph)
                settingsScreen(nav, graph)
                setupScreen(nav, graph)
            }
        }
    }

    private fun stack() = nav.currentBackStack.value.mapNotNull { it.destination.route }.filter { it != "" }

    /** Alert details of a new alert, on top of Home, with the slide finished. */
    private fun openDetails(): Long {
        val id = runBlocking { graph.repository.create(quietSpec()) }
        launch()
        compose.waitForIdle()
        compose.runOnUiThread { nav.navigate(Routes.alert(id)) }
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.ALERT), stack())
        return id
    }

    @Test fun twoQuickTapsOnMyAlertsLeaveHome() {
        openDetails()
        compose.mainClock.autoAdvance = false   // hold the slide: the second tap lands while the screen is still leaving
        compose.onNodeWithTag("back").performClick()
        compose.onNodeWithTag("back").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME), stack())
        assertEquals(Routes.HOME, nav.currentDestination?.route)
    }

    @Test fun doubleDeleteDeletesOnceAndShowsHomeWithUndo() {
        val id = openDetails()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("delete").performClick()
        compose.onNodeWithTag("delete").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME), stack())
        compose.onNodeWithText("Alert deleted").assertExists()
        // Home asked once: the alert is paused for the undo window (not yet gone), and one tap on Undo brings it back
        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertEquals(listOf(id), runBlocking { graph.repository.activeAlerts() }.map { it.id })
    }

    @Test fun twoQuickBacksOnASettingsScreenLeaveSettings() {
        launch()
        compose.waitForIdle()
        compose.runOnUiThread { nav.navigate(Routes.SETTINGS); nav.navigate(SettingsRoutes.APPEARANCE) }
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.SETTINGS, SettingsRoutes.APPEARANCE), stack())
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("back").performClick()
        compose.onNodeWithTag("back").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.SETTINGS), stack())
    }

    @Test fun twoQuickTapsOnSetupDoneLeaveHome() {
        launch()
        compose.waitForIdle()
        compose.runOnUiThread { nav.navigate(Routes.SETUP) }
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.SETUP), stack())
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("setup-done").performClick()
        compose.onNodeWithTag("setup-done").performClick()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME), stack())
    }

    @Test fun detailsOfAnAlertThatIsGoneGoBackByThemselves() {
        launch()
        compose.waitForIdle()
        compose.runOnUiThread { nav.navigate(Routes.alert(404)) }   // no such alert: the screen leaves on its own, still sliding in
        compose.waitForIdle()
        assertEquals(listOf(Routes.HOME), stack())
    }
}
