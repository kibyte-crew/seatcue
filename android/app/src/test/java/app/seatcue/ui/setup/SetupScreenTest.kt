package app.seatcue.ui.setup

import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.core.bms.City
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupScreenTest {
    @get:Rule val rule = createComposeRule()

    private val hyd = City("Hyderabad", "hyderabad", "HYD")
    private val blr = City("Bengaluru", "bengaluru", "BANG")
    private val fixes = mutableListOf<String>()
    private val picked = mutableListOf<City>()
    private var done = 0
    private var loads = 0
    private val advice = "Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add SeatCue."
    private val items = listOf(
        SetupItem("notifications", "Notifications allowed", true, Intent()),
        SetupItem("fullScreen", "Alarm can open over the lock screen", true, Intent()),
        SetupItem("battery", "Battery usage unrestricted", false, Intent()),
        SetupItem("brand", advice, true, null),
        SetupItem("city", "Default city chosen", true, null),
    )

    private fun show(list: List<SetupItem> = items) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            SetupContent(list, hyd, CityListState.Ready(listOf(hyd, blr)), { loads++ }, { picked += it }, { fixes += it.id }, { done++ })
        }
    }

    @Test fun setupRowsAsMock() {
        show()
        rule.onNodeWithTag("setup-title").assertExists()
        rule.onNodeWithText("Keep watching\nin the background").assertExists()
        rule.onNodeWithText("Once per phone. Skipping any of these can miss an alert.").assertExists()
        for (label in listOf("Notifications", "Alarm over lock screen", "Battery: Unrestricted", "Samsung: never sleeping apps", "Your city"))
            rule.onNodeWithText(label).assertExists()
        assertEquals(2, rule.onAllNodesWithText("On ✓").fetchSemanticsNodes().size)
        rule.onNodeWithText("Fix ›").assertExists()
        rule.onNodeWithText("Show me ›").assertExists()
        rule.onNodeWithText("Hyderabad").assertExists()
        rule.onNodeWithText("Done").assertExists()
        rule.onNodeWithTag("city-sheet").assertDoesNotExist()
        rule.onNodeWithTag("setup-city").performScrollTo().performClick()
        rule.onNodeWithTag("city-sheet").assertExists()
        assertEquals(1, loads)
    }

    @Test fun setupExplanationBehindTap() {
        show()
        val why = "Lets SeatCue restart within seconds if the phone kills it, and keep checking through deep sleep. Without it alerts can be missed."
        rule.onNodeWithText(why).assertDoesNotExist()
        rule.onNodeWithTag("setup-battery").performClick()
        rule.onNodeWithText(why).assertExists()
    }

    @Test fun brandRowExplainsWithTheBrandAdvice() {
        show()
        rule.onNodeWithText(advice).assertDoesNotExist()
        rule.onNodeWithTag("setup-brand").performClick()
        rule.onNodeWithText(advice).assertExists()
    }

    @Test fun fixInTheExplanationOpensTheIntent() {
        show()
        rule.onNodeWithTag("setup-battery").performClick()
        rule.onNodeWithTag("fix-battery").performClick()
        assertEquals(listOf("battery"), fixes)
    }

    @Test fun okRowsHaveNoFixButton() {
        show()
        rule.onNodeWithTag("setup-notifications").performClick()
        rule.onNodeWithTag("fix-notifications").assertDoesNotExist()
        assertTrue(fixes.isEmpty())
    }

    @Test fun pickingACityReportsIt() {
        show()
        rule.onNodeWithTag("setup-city").performScrollTo().performClick()
        rule.onNodeWithText("Bengaluru").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        assertEquals(listOf(blr), picked)
    }

    @Test fun doneLeaves() {
        show()
        rule.onNodeWithText("Done").performClick()
        assertEquals(1, done)
    }
}
