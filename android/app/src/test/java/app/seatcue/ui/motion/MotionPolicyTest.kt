package app.seatcue.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class MotionPolicyTest {
    @get:Rule val unpark = app.seatcue.testutil.UnparkedMotionRule()
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Composable private fun Probe() { Text(if (rememberMotionEnabled()) "motion-on" else "motion-off") }

    private fun setScale(v: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, v)
        context.contentResolver.notifyChange(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), null)
    }

    @Test fun reducedMotionRules() {
        assertFalse(motionAllowed(Motion.REDUCED, 1f))
        assertFalse(motionAllowed(Motion.SYSTEM, 0f))
        assertTrue(motionAllowed(Motion.SYSTEM, 1f))
        assertTrue(motionAllowed(Motion.FULL, 0f))
    }

    @Test fun noThemeMeansNoMotion() {
        rule.setContent { Probe() }
        rule.onNodeWithText("motion-off").assertExists()
    }

    @Test fun systemScaleZeroDisablesMotion() {
        setScale(0f)
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.SYSTEM)) { Probe() } }
        rule.onNodeWithText("motion-off").assertExists()
    }

    @Test fun systemScaleChangeIsPickedUpLive() {
        setScale(1f)
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.SYSTEM)) { Probe() } }
        rule.onNodeWithText("motion-on").assertExists()
        setScale(0f); rule.waitForIdle()
        rule.onNodeWithText("motion-off").assertExists()
        setScale(1f); rule.waitForIdle()
        rule.onNodeWithText("motion-on").assertExists()
    }

    @Test fun explicitChoiceBeatsSystemScale() {
        setScale(0f)
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.FULL)) { Probe() } }
        rule.onNodeWithText("motion-on").assertExists()
        setScale(1f)
    }

    @Test fun reducedChoiceDisablesEvenWithSystemScaleOn() {
        setScale(1f)
        var a by mutableStateOf(Appearance(animations = Motion.FULL))
        rule.setContent { SeatCueTheme(a) { Probe() } }
        rule.onNodeWithText("motion-on").assertExists()
        a = Appearance(animations = Motion.REDUCED); rule.waitForIdle()
        rule.onNodeWithText("motion-off").assertExists()
    }

    @Test fun hapticsUseTheViewsHapticFeedback() {
        val seen = ArrayList<Int>()
        val view = object : android.view.View(context) {
            override fun performHapticFeedback(feedbackConstant: Int): Boolean { seen += feedbackConstant; return true }
        }
        Haptics.tick(view); Haptics.confirm(view)
        org.junit.Assert.assertEquals(listOf(android.view.HapticFeedbackConstants.CLOCK_TICK, android.view.HapticFeedbackConstants.CONFIRM), seen)
    }
}
