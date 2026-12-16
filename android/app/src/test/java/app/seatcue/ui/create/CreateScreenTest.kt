package app.seatcue.ui.create

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.data.Appearance
import app.seatcue.data.Intervals
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CreateScreenTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    private fun click(tag: String) { compose.onNodeWithTag(tag).performClick(); compose.waitForIdle() }
    private fun clickText(text: String) { compose.onNodeWithText(text).performScrollTo().performClick(); compose.waitForIdle() }

    @Test fun walksTheStepsAndSaves() {
        val backend = FakeBackend()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = CreateViewModel(backend, scope, { TODAY }, probeDebounceMs = 0)
        var done = 0
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                CreateContent(vm, Intervals(), null, onDone = { done++ }, onExit = {}, today = TODAY)
            }
        }
        compose.onNodeWithTag("step-title").assertTextEquals("Pick a movie")
        compose.onNodeWithText("Monsoon Static").performClick(); compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Theatres, format & dates")
        clickText("ALLU Cinemas: Kokapet")
        clickText("Sat 13")
        click("next"); click("next"); click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        compose.onNodeWithTag("review-sentence").assertTextEquals("Alert me when 2 seats open for Monsoon Static at ALLU Cinemas: Kokapet, Sat 13 Dec.")
        compose.onNodeWithTag("review-check").assertTextEquals("No shows yet, we'll keep checking")
        compose.onNodeWithText("If BookMyShow is down, the alert is saved and keeps checking").assertExists()
        click("start-watching")
        compose.waitForIdle()
        assertEquals(1, backend.created.size)
        assertEquals(1, backend.syncs)
        assertTrue(done >= 1)
        scope.cancel()
    }
}
