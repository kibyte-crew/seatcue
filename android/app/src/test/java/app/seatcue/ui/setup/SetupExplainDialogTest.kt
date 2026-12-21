package app.seatcue.ui.setup

import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupExplainDialogTest {
    @get:Rule val rule = createComposeRule()

    private val brand = SetupItem("brand", "Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add SeatCue.", true, null)
    private val steps = listOf("Settings", "Battery", "Background usage limits", "Never sleeping apps", "Add SeatCue")
    private var primary = 0
    private var closed = 0

    private fun show(label: String? = "Open battery settings") = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            SetupExplainDialog("Samsung: never sleeping apps", brandReason(brand), brandSteps(brand), label, "fix-brand", { primary++ }, { closed++ })
        }
    }

    @Test fun stepsAreSplitOnTheTipsOwnSeparators() {
        assertEquals(steps, brandSteps(brand))
        assertEquals(listOf("Settings", "Apps", "SeatCue", "Battery saver", "No restrictions, and turn on Autostart"),
            brandSteps(SetupItem("brand", "Xiaomi: Settings > Apps > SeatCue > Battery saver > No restrictions, and turn on Autostart.", true, null)))
    }

    @Test fun titleOnceAndNumberedStepsWithSeparators() {
        show()
        assertEquals(1, rule.onAllNodesWithText("Samsung: never sleeping apps").fetchSemanticsNodes().size)
        rule.onNodeWithTag("setup-explanation").assertExists()
        steps.forEachIndexed { i, s ->
            rule.onNodeWithText("${i + 1}").assertExists()
            rule.onNodeWithText(s).assertExists()
        }
        assertEquals(steps.size - 1, rule.onAllNodesWithText("›").fetchSemanticsNodes().size)
    }

    @Test fun primaryFiresAndGotItDismisses() {
        show()
        rule.onNodeWithText("Open battery settings").assertExists()
        rule.onNodeWithTag("fix-brand").performScrollTo().performClick()
        assertEquals(1, primary)
        rule.onNodeWithTag("explain-close").performScrollTo().performClick()
        assertEquals(1, closed)
    }

    @Test fun noPrimaryWhenThereIsNothingToOpen() {
        show(label = null)
        rule.onNodeWithTag("fix-brand").assertDoesNotExist()
        rule.onNodeWithTag("explain-close").assertExists()
    }

    @Test fun brandPrimaryOpensTheMakersOwnBatteryPage() {
        val fixes = mutableListOf<String>()
        val list = listOf(SetupItem("battery", "Battery usage unrestricted", true, Intent()), brand.copy(fixIntent = Intent()))
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                SetupContent(list, app.seatcue.core.bms.City("Hyderabad", "hyderabad", "HYD"), app.seatcue.ui.city.CityListState.Ready(emptyList()), {}, {}, { fixes += it.id }, {})
            }
        }
        rule.onNodeWithTag("setup-brand-why").performClick()
        rule.onNodeWithTag("fix-brand").performScrollTo().performClick()
        assertEquals("the tip fires its own intent, not the battery-optimisation request", listOf("brand"), fixes)
    }
}
