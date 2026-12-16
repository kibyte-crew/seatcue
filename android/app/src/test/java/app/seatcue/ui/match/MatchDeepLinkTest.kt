package app.seatcue.ui.match

import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.seatcue.ui.nav.Routes
import app.seatcue.ui.nav.matchAlertId
import app.seatcue.ui.nav.openMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchDeepLinkTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var nav: NavHostController

    private fun launch(start: String) = rule.setContent {
        nav = rememberNavController()
        NavHost(nav, start) {
            composable(Routes.HOME) { Text("home") }
            composable(Routes.MATCH) { Text("match") }
            composable(Routes.CREATE) { Text("create") }
        }
    }

    private fun stack() = nav.currentBackStack.value.mapNotNull { it.destination.route }.filter { it != "" }

    @Test fun parsesOnlyMatchLinks() {
        assertEquals(12L, matchAlertId(Uri.parse("seatcue://match/12")))
        assertNull(matchAlertId(Uri.parse("seatcue://other/12")))
        assertNull(matchAlertId(Uri.parse("https://match/12")))
        assertNull(matchAlertId(null))
    }

    @Test fun matchOpensOverHome() {
        launch(Routes.HOME)
        rule.runOnUiThread { nav.openMatch(3) }
        rule.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.MATCH), stack())
    }

    @Test fun matchWithNoHomeBelowGetsOne() {
        launch(Routes.MATCH)
        rule.runOnUiThread { nav.openMatch(3) }
        rule.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.MATCH), stack())
    }

    @Test fun repeatedLinkDoesNotStack() {
        launch(Routes.HOME)
        rule.runOnUiThread { nav.openMatch(3); nav.openMatch(3) }
        rule.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.MATCH), stack())
    }

    @Test fun otherScreensAreReplacedByHomeAndMatch() {
        launch(Routes.HOME)
        rule.runOnUiThread { nav.navigate(Routes.CREATE) }
        rule.waitForIdle()
        rule.runOnUiThread { nav.openMatch(3) }
        rule.waitForIdle()
        assertEquals(listOf(Routes.HOME, Routes.MATCH), stack())
    }
}
