package app.seatcue.alert

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import app.seatcue.data.AlarmStyle
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import app.seatcue.ui.theme.forAlarm
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmScreenTest {
    @get:Rule val rule = createComposeRule()
    private val content = AlarmContent(7, "t", "b", "Monsoon Static", "Sun 13 Dec", listOf("G10", "G11"), "u")

    private fun show(style: AlarmStyle, motion: Motion, onOpen: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent { SeatCueTheme(Appearance(animations = motion, alarmStyle = style).forAlarm()) { AlarmScreen(content, style, onOpen) {} } }
        rule.mainClock.advanceTimeBy(1500)
    }

    @Test fun themedAlarmShowsCountSeatsAndKnobWithMotionOn() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithText("2").assertExists(); rule.onNodeWithText("G10").assertExists(); rule.onNodeWithContentDescription("Slide to open").assertExists()
    }

    @Test fun highContrastAndReducedStillWork() {
        show(AlarmStyle.HIGH_CONTRAST, Motion.REDUCED)
        rule.onNodeWithText("G11").assertExists()
    }

    @Test fun slideToOpenStillOpensTheMatch() {
        var opened = 0
        show(AlarmStyle.THEME, Motion.FULL) { opened++ }
        rule.onNodeWithContentDescription("Slide to open").performTouchInput { down(center); moveBy(Offset(2000f, 0f)); up() }
        assertEquals(1, opened)
    }
}
