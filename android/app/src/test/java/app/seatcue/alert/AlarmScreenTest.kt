package app.seatcue.alert

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.seatcue.ui.create.SeatSelection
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
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class AlarmScreenTest {
    @get:Rule val rule = createComposeRule()
    private val start = java.time.LocalDateTime.of(2099, 12, 13, 19, 30).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant()
    private val content = AlarmContent(7, "t", "b", "Monsoon Static", start.toEpochMilli(), "ALLU Cinemas: Kokapet", "SCREEN 1", "DOLBY CINEMA", listOf("G10", "G11"), "u")

    private fun show(style: AlarmStyle, motion: Motion, onOpen: () -> Unit = {}, c: AlarmContent = content, onDismiss: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent { SeatCueTheme(Appearance(animations = motion, alarmStyle = style).forAlarm()) { AlarmScreen(c, style, onOpen, onDismiss, now = { start.minusSeconds(2 * 3600 + 600) }) } }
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
        show(AlarmStyle.THEME, Motion.FULL, onOpen = { opened++ })
        rule.onNodeWithContentDescription("Slide to open").performTouchInput { down(center); moveBy(Offset(2000f, 0f)); up() }
        assertEquals(1, opened)
    }

    @Test fun alarmShowsMockTexts() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithTag("alarm-count").assertTextEquals("2")
        for (t in listOf("Seats are open", "Monsoon Static", "Slide to open", "Dismiss · stop ringing", "G10", "G11"))
            rule.onNodeWithText(t).assertExists()
        rule.onNodeWithText("›").assertExists()
    }

    @Test fun alarmUsesTicketAndMovieOnlyLine() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithText("Monsoon Static").assertExists()
        rule.onNodeWithText("Monsoon Static · Dolby Cinema").assertDoesNotExist()
        rule.onNodeWithTag("ticket").assertExists()
        rule.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("7:30 PM")
        rule.onNodeWithTag("ticket-date", useUnmergedTree = true).assertTextEquals("Sun 13 Dec")
        rule.onNodeWithTag("ticket-tag", useUnmergedTree = true).assertTextEquals("in 2 h")
        rule.onNodeWithTag("ticket-venue", useUnmergedTree = true).assertTextEquals("ALLU Kokapet")
        rule.onNodeWithTag("ticket-screen", useUnmergedTree = true).assertTextEquals("Screen 1")
        rule.onNodeWithTag("ticket-format", useUnmergedTree = true).assertExists()
    }

    @Test fun oldAlarmIntentWithoutStartHasNoTicket() {
        show(AlarmStyle.THEME, Motion.FULL, c = content.copy(startsAtMs = 0, venueName = "", screen = "", format = ""))
        rule.onNodeWithTag("ticket").assertDoesNotExist()
        rule.onNodeWithText("Monsoon Static").assertExists()
        rule.onNodeWithText("G10").assertExists()
    }

    @Test fun highContrastAlarmStillShowsTheTicket() {
        show(AlarmStyle.HIGH_CONTRAST, Motion.REDUCED)
        rule.onNodeWithTag("ticket").assertExists()
        rule.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("7:30 PM")
    }

    @Test fun alarmSeatChipsReadingOrder() {
        show(AlarmStyle.THEME, Motion.FULL, c = content.copy(seatIds = listOf("G10", "G2", "F11")))
        val chips = rule.onAllNodesWithTag("seat-chip")
        listOf("F11", "G2", "G10").forEachIndexed { i, id -> chips[i].assertTextEquals(id) }
    }

    @Test fun alarmAreaAlertWording() {
        show(AlarmStyle.THEME, Motion.FULL, c = content.copy(areaLine = SeatSelection.areaPhrase(2, 14)))
        rule.onNodeWithText("any 2 of 14 marked").assertExists()
    }

    @Test fun exactSeatAlertHasNoAreaLine() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithTag("alarm-area").assertDoesNotExist()
    }

    @Test fun slideHasATalkBackAlternative() {
        var opened = 0
        show(AlarmStyle.THEME, Motion.FULL, onOpen = { opened++ })
        rule.onNodeWithContentDescription("Slide to open").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, opened)
    }

    @Test fun dismissStopsTheRing() {
        var dismissed = 0
        show(AlarmStyle.THEME, Motion.FULL, onDismiss = { dismissed++ })
        rule.onNodeWithText("Dismiss · stop ringing").performClick()
        assertEquals(1, dismissed)
    }
}
