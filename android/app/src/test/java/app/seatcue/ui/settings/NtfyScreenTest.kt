package app.seatcue.ui.settings

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.data.NtfyConfig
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
class NtfyScreenTest {
    @get:Rule val rule = createComposeRule()
    private val saves = mutableListOf<NtfyConfig?>()
    private val tests = mutableListOf<NtfyConfig>()

    private fun show(saved: NtfyConfig?) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            NtfyContent(saved, { saves += it }, {}, { tests += it; "Sent. Check your ntfy app." })
        }
    }

    @Test fun offExplainsNtfyWithTwoStepsAndALink() {
        show(null)
        rule.onNodeWithText("ntfy is a free app that shows notifications from a topic. Turn this on and SeatCue also posts each alert there, so a friend who subscribes gets it too.").assertIsDisplayed()
        rule.onNodeWithText("HOW A FRIEND SUBSCRIBES").assertIsDisplayed()
        rule.onNodeWithText("Install ntfy").assertIsDisplayed()
        rule.onNodeWithText("Subscribe to your topic").assertExists()
        rule.onNodeWithText("What is ntfy?").assertExists()
        rule.onNodeWithTag("ntfy-topic").assertDoesNotExist()
    }

    @Test fun onShowsLabelledServerAndTopicFields() {
        show(NtfyConfig("https://ntfy.sh", "seatcue-7f3a"))
        rule.onNodeWithTag("ntfy-server").assertIsDisplayed()
        rule.onNodeWithTag("ntfy-topic").assertIsDisplayed()
        rule.onNodeWithText("Server", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Topic", useUnmergedTree = true).assertExists()
    }

    @Test fun onShowsTopicSendATestAndTheHelper() {
        show(NtfyConfig("https://ntfy.sh", "seatcue-7f3a"))
        rule.onNodeWithTag("ntfy-topic").assertIsDisplayed()
        rule.onNodeWithText("Send a test").assertIsDisplayed()
        rule.onNodeWithText("Anyone who knows this name can read your alerts. Share it only with friends.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("What is ntfy?").assertDoesNotExist()
    }

    @Test fun sendATestPostsTheTypedTopic() {
        show(NtfyConfig("https://ntfy.sh", "seatcue-7f3a"))
        rule.onNodeWithTag("ntfy-test").performClick()
        rule.waitForIdle()
        assertEquals(listOf(NtfyConfig("https://ntfy.sh", "seatcue-7f3a")), tests)
        rule.onNodeWithText("Sent. Check your ntfy app.").assertExists()
    }

    @Test fun sendATestIsDisabledWithoutATopicAndEnabledOnceOneIsTyped() {
        show(null)
        rule.onNodeWithTag("ntfy-enabled").performClick()
        rule.onNodeWithTag("ntfy-test").assertIsNotEnabled()
        rule.onNodeWithTag("ntfy-test").performClick(); rule.waitForIdle()
        assertEquals(emptyList<NtfyConfig>(), tests)
        rule.onNodeWithTag("ntfy-topic").performTextInput("my-topic")
        rule.waitForIdle()
        rule.onNodeWithTag("ntfy-test").assertIsEnabled()
    }

    @Test fun togglingOnAndTypingATopicStillSaves() {
        show(null)
        rule.onNodeWithTag("ntfy-enabled").performClick()
        rule.onNodeWithTag("ntfy-topic").performTextInput("my-topic")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(NtfyConfig("https://ntfy.sh", "my-topic"), saves.last())
    }

    @Test fun togglingOffSavesNull() {
        show(NtfyConfig("https://ntfy.sh", "t"))
        rule.onNodeWithTag("ntfy-enabled").performClick()
        rule.onNodeWithTag("ntfy-explainer").assertExists()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(listOf<NtfyConfig?>(null), saves)
    }

    @Test fun theNtfyLinkHasA48dpTouchTarget() {
        show(null)
        rule.onNodeWithTag("ntfy-link").performScrollTo().assertTouchTargetAtLeast(label = "What is ntfy?")
    }
}
