package app.seatcue.ui.settings

import android.app.Application
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.city.CityListHolder
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings wired to the real graph (in-memory database, real preferences). */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsHostTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val blr = City("Bengaluru", "bengaluru", "BANG")

    private fun show() = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            SettingsHost(app.appGraph, emptyList(), {}, CityListHolder(CoroutineScope(Dispatchers.Unconfined)) { listOf(City("Hyderabad", "hyderabad", "HYD"), blr) })
        }
    }

    @Test fun settingsCityDefaultsToHyderabad() {
        show()
        // the City row's own value node, with no city ever stored
        rule.onNode(hasText("Hyderabad") and hasAnyAncestor(hasTestTag("settings-City")), useUnmergedTree = true).assertExists()
    }

    @Test fun settingsCityChangeReachesPrefs() {
        show()
        rule.onNodeWithTag("settings-City").performClick()
        rule.onNodeWithText("Bengaluru").performClick()
        rule.waitUntil(5_000) { runBlocking { app.appGraph.prefs.defaultCity.first() } == blr }
        assertEquals(blr, runBlocking { app.appGraph.prefs.defaultCity.first() })
        rule.onNode(hasText("Bengaluru") and hasAnyAncestor(hasTestTag("settings-City")), useUnmergedTree = true).assertExists()
    }
}
