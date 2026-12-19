package app.seatcue.ui.kit

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performClick
import app.seatcue.data.Appearance
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class StateMessageTest {
    @get:Rule val rule = createComposeRule()

    @Test fun stateMessageShowsTitleBodyAndAction() {
        rule.setContent { SeatCueTheme(Appearance()) { StateMessage(SymbolIcons.CloudOff, "A title", "A body") { Text("An action") } } }
        rule.onNodeWithText("A title").assertExists()
        rule.onNodeWithText("A body").assertExists()
        rule.onNodeWithText("An action").assertExists()
    }

    @Test fun stateMessageWithoutActionStillRenders() {
        rule.setContent { SeatCueTheme(Appearance()) { StateMessage(SymbolIcons.CloudOff, "Only title", "Only body") } }
        rule.onNodeWithText("Only title").assertExists()
        rule.onNodeWithText("Only body").assertExists()
    }

    @Test fun errorStateRetryFires() {
        var n = 0
        rule.setContent { SeatCueTheme(Appearance()) { ErrorState({ n++ }) } }
        rule.onNodeWithText("Couldn't reach BookMyShow").assertExists()
        rule.onNodeWithText("Check your connection and try again.").assertExists()
        rule.onNodeWithText("Retry").performClick()
        assertEquals(1, n)
    }

    @Test fun notFoundStateQuotesTheQueryAndFires() {
        var n = 0
        rule.setContent { SeatCueTheme(Appearance()) { NotFoundState("xyz", { n++ }) } }
        rule.onNodeWithText("No movies match 'xyz'").assertExists()
        rule.onNodeWithText("Use 'xyz' as typed").performClick()
        assertEquals(1, n)
    }

    @Test fun compactNotFoundStateIsShorterAndStillOffersTheButton() {
        val compactState = androidx.compose.runtime.mutableStateOf(false)
        var n = 0
        rule.setContent { SeatCueTheme(Appearance()) { NotFoundState("xyz", { n++ }, Modifier.testTag("nf"), compact = compactState.value) } }
        val full = rule.onNodeWithTag("nf").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        compactState.value = true; rule.waitForIdle()
        val small = rule.onNodeWithTag("nf").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("compact $small < full $full", small < full - 60.dp)
        rule.onNodeWithText("Use 'xyz' as typed").performClick()
        assertEquals(1, n)
    }

    @Test fun inlineErrorRowShowsMessageAndRetryFires() {
        var n = 0
        rule.setContent { SeatCueTheme(Appearance()) { InlineErrorRow("Couldn't load languages", { n++ }) } }
        rule.onNodeWithText("Couldn't load languages").assertExists()
        rule.onNodeWithText("Retry").performClick()
        assertEquals(1, n)
    }

    @Test fun outlinedKitButtonClicks() {
        var n = 0
        rule.setContent { SeatCueTheme(Appearance()) { OutlinedKitButton("Go", SymbolIcons.Refresh, { n++ }) } }
        rule.onNodeWithText("Go").performClick()
        assertEquals(1, n)
    }
}
