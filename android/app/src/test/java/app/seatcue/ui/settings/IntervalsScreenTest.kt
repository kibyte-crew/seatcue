package app.seatcue.ui.settings

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.seatcue.data.Appearance
import app.seatcue.data.Intervals
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IntervalsScreenTest {
    @get:Rule val rule = createComposeRule()
    private val seat = mutableListOf<Long>()
    private val show = mutableListOf<Long>()

    private fun show(i: Intervals) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) { IntervalsContent(i, { seat += it }, { show += it }, {}) }
    }

    @Test fun steppersStopAtTheMinimums() {
        show(Intervals(seatMs = 30_000, stage1Ms = 300_000))
        rule.onNodeWithTag("seat-minus").assertIsNotEnabled()
        rule.onNodeWithTag("show-minus").assertIsNotEnabled()
    }

    @Test fun plusStepsUp() {
        show(Intervals(seatMs = 60_000, stage1Ms = 300_000))
        rule.onNodeWithTag("seat-plus").performClick()
        rule.onNodeWithTag("show-plus").performClick()
        assertEquals(listOf(65_000L), seat)
        assertEquals(listOf(360_000L), show)
    }

    @Test fun theStepButtonsHave48dpTouchTargets() {
        show(Intervals(60_000, 300_000))
        for (tag in listOf("seat-minus", "seat-plus", "show-minus", "show-plus")) rule.onNodeWithTag(tag).assertTouchTargetAtLeast(label = tag)
    }
}
