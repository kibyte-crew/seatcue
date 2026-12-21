package app.seatcue.alert

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import app.seatcue.ui.kit.assertOpticallyCentred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    private fun show(
        style: AlarmStyle, motion: Motion, onBook: () -> Unit = {}, c: AlarmContent = content, onDismiss: () -> Unit = {}, onSeeSeats: () -> Unit = {},
        fontScale: Float = 1f,
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                SeatCueTheme(Appearance(animations = motion, alarmStyle = style).forAlarm()) {
                    AlarmScreen(c, style, onBook, onSeeSeats, onDismiss, now = { start.minusSeconds(2 * 3600 + 600) })
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
    }

    @Test fun themedAlarmShowsCountSeatsAndKnobWithMotionOn() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithText("2").assertExists(); rule.onNodeWithText("G10").assertExists(); rule.onNodeWithContentDescription("Slide to book").assertExists()
    }

    @Test fun highContrastAndReducedStillWork() {
        show(AlarmStyle.HIGH_CONTRAST, Motion.REDUCED)
        rule.onNodeWithText("G11").assertExists()
    }

    @Test fun slidingBooks() {
        var booked = 0
        show(AlarmStyle.THEME, Motion.FULL, onBook = { booked++ })
        rule.onNodeWithContentDescription("Slide to book").performTouchInput { down(center); moveBy(Offset(2000f, 0f)); up() }
        assertEquals(1, booked)
    }

    @Test fun alarmShowsMockTexts() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithTag("alarm-count").assertTextEquals("2")
        for (t in listOf("Seats are open", "Monsoon Static", "Slide to book", "See seats first", "Dismiss", "G10", "G11"))
            rule.onNodeWithText(t).assertExists()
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

    @Test fun slideLabelIsSlideToBook() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.onNodeWithText("Slide to book").assertExists()
        rule.onNodeWithText("Slide to open").assertDoesNotExist()
    }

    @Test fun sliderActionBooks() {
        var booked = 0
        show(AlarmStyle.THEME, Motion.FULL, onBook = { booked++ })
        val config = rule.onNodeWithContentDescription("Slide to book").fetchSemanticsNode().config
        // one action, the double-tap one: a custom action of the same name would be listed a second time in TalkBack's actions menu
        val click = config[SemanticsActions.OnClick]
        assertEquals("Book on BookMyShow", click.label)
        assertEquals(emptyList<String>(), config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label })
        rule.runOnUiThread { click.action!!() }
        assertEquals(1, booked)
    }

    @Test fun seeSeatsFirstCallsOnSeeSeats() {
        var seats = 0; var dismissed = 0
        show(AlarmStyle.THEME, Motion.FULL, onSeeSeats = { seats++ }, onDismiss = { dismissed++ })
        rule.onNodeWithText("See seats first").performClick()
        assertEquals(1, seats); assertEquals(0, dismissed)
    }

    @Test fun dismissLinkCallsOnDismiss() {
        var seats = 0; var dismissed = 0
        show(AlarmStyle.THEME, Motion.FULL, onSeeSeats = { seats++ }, onDismiss = { dismissed++ })
        rule.onNodeWithText("Dismiss").performClick()
        assertEquals(1, dismissed); assertEquals(0, seats)
    }

    @Test fun linksAreAtLeast48dpTall() {
        show(AlarmStyle.THEME, Motion.FULL)
        for (t in listOf("See seats first", "Dismiss")) rule.onNodeWithText(t).assertHeightIsAtLeast(48.dp)
    }

    @Test fun titleClearOfRing() {
        show(AlarmStyle.THEME, Motion.FULL)
        val ring = rule.onNodeWithTag("alarm-ring").getUnclippedBoundsInRoot()
        val title = rule.onNodeWithTag("alarm-title").getUnclippedBoundsInRoot()
        assertTrue("gap ${title.top - ring.bottom}", title.top - ring.bottom >= 28.dp)
        rule.onNodeWithTag("alarm-ring").assertHeightIsEqualTo(120.dp)
    }

    @Test fun pulseRingsSitAroundTheRingAndHaveRoomToSpill() {
        show(AlarmStyle.THEME, Motion.FULL)
        val ring = rule.onNodeWithTag("alarm-ring").getUnclippedBoundsInRoot()
        val pulse = rule.onNodeWithTag("alarm-pulse", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("pulse box is the ring's box", ring.right.value - ring.left.value, pulse.right.value - pulse.left.value, 0.5f)
        val box = rule.onNodeWithTag("alarm-scroll").getUnclippedBoundsInRoot()
        assertTrue("room above ring ${ring.top - box.top}", ring.top - box.top >= pulseReach())
    }

    @Test fun reducedMotionStaticRingsStayWithinThePulseReach() {
        show(AlarmStyle.THEME, Motion.REDUCED)
        val pulse = rule.onNodeWithTag("alarm-pulse", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val radius = (pulse.right.value - pulse.left.value) / 2f
        val scales = app.seatcue.ui.motion.staticRingScales(app.seatcue.ui.motion.STATIC_RING_COUNT, 1.55f)
        assertEquals(2, scales.size)
        scales.forEach { assertTrue("ring $it", radius * (it - 1f) <= pulseReach().value + 0.01f) }
        assertEquals(1.55f, scales.max(), 0.001f)
    }

    @Test fun pulsePhaseIsQuantisedToThirtyFps() {
        // 2.4 s loop at 30 fps = 72 steps; phases inside one step collapse to its start, the end of the loop stays below 1.
        assertEquals(0f, app.seatcue.ui.motion.quantisePhase(0.01f, 2400), 0f)
        assertEquals(app.seatcue.ui.motion.quantisePhase(0.5f, 2400), app.seatcue.ui.motion.quantisePhase(0.5f + 0.5f / 72, 2400), 0f)
        assertTrue(app.seatcue.ui.motion.quantisePhase(0.999f, 2400) < 1f)
        val distinct = (0..1000).map { app.seatcue.ui.motion.quantisePhase(it / 1000f, 2400) }.toSet().size
        assertTrue("steps $distinct", distinct in 72..73)
    }

    @Test fun alarmAuroraIsStatic() {
        assertEquals(false, ALARM_AURORA_MOVING)
    }

    @Test fun haloWithin20dp() {
        assertTrue(haloReach() <= 20.dp)
    }

    @Test fun knobInsetEqualOnAllSides() {
        show(AlarmStyle.THEME, Motion.FULL)
        val track = rule.onNodeWithTag("slide-track").getUnclippedBoundsInRoot()
        val knob = rule.onNodeWithTag("slide-knob").getUnclippedBoundsInRoot()
        rule.onNodeWithTag("slide-track").assertHeightIsEqualTo(64.dp)
        rule.onNodeWithTag("slide-knob").assertHeightIsEqualTo(56.dp)
        for ((name, v) in listOf("left" to knob.left - track.left, "top" to knob.top - track.top, "bottom" to track.bottom - knob.bottom))
            assertEquals(name, 4f, v.value, 0.5f)
    }

    @Test fun haloIsNotClippedByTheScrollColumn() {
        show(AlarmStyle.THEME, Motion.FULL)
        val box = rule.onNodeWithTag("alarm-scroll").getUnclippedBoundsInRoot()
        val ring = rule.onNodeWithTag("alarm-ring").getUnclippedBoundsInRoot()
        assertTrue("room above ring ${ring.top - box.top}", ring.top - box.top >= haloReach())
    }

    @Test fun knobReturnsToStartAfterACompletedSlide() {
        var booked = 0
        show(AlarmStyle.THEME, Motion.FULL, onBook = { booked++ })
        val before = rule.onNodeWithTag("slide-knob").getUnclippedBoundsInRoot().left
        rule.onNodeWithTag("slide-knob").performTouchInput { down(center); moveBy(Offset(2000f, 0f)); up() }
        rule.mainClock.advanceTimeBy(1500)
        assertEquals(1, booked)
        assertEquals(before.value, rule.onNodeWithTag("slide-knob").getUnclippedBoundsInRoot().left.value, 0.5f)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
    @Test fun alarmFitsAtFontScale2() {
        show(AlarmStyle.THEME, Motion.FULL, fontScale = 2f)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val track = rule.onNodeWithTag("slide-track").getUnclippedBoundsInRoot()
        assertTrue("slider on screen", track.left >= root.left && track.right <= root.right && track.top >= 0.dp && track.bottom <= root.bottom)
        for (t in listOf("See seats first", "Dismiss")) {
            val node = rule.onNodeWithText(t)
            val b = node.getUnclippedBoundsInRoot()
            assertTrue("$t on screen", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
            val layouts = mutableListOf<TextLayoutResult>()
            rule.runOnUiThread { node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) }
            assertEquals("$t on one line", 1, layouts.single().lineCount)
        }
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { !it.boundsInRoot.isEmpty }
        for (i in texts.indices) for (j in i + 1 until texts.size) {
            val o = texts[i].boundsInRoot.intersect(texts[j].boundsInRoot)
            assertTrue("text overlap ${texts[i].config[SemanticsProperties.Text]} / ${texts[j].config[SemanticsProperties.Text]}", o.width <= 1f || o.height <= 1f)
        }
    }

    @Test fun slideHasATalkBackAlternative() {
        var booked = 0
        show(AlarmStyle.THEME, Motion.FULL, onBook = { booked++ })
        rule.onNodeWithContentDescription("Slide to book").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, booked)
    }

    @Test fun ringCountIsOpticallyCentred() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.assertOpticallyCentred("alarm-ring", "alarm-count")
    }

    @Test fun slideLabelIsOpticallyCentredInTheTrack() {
        show(AlarmStyle.THEME, Motion.FULL)
        rule.assertOpticallyCentred("slide-track", "slide-label")
    }

    @Test fun linkLabelsAreOpticallyCentredIn48dpTargets() {
        show(AlarmStyle.THEME, Motion.FULL)
        for (t in listOf("See seats first", "Dismiss")) {
            val link = rule.onNodeWithText(t); link.assertHeightIsAtLeast(48.dp)
            val box = link.fetchSemanticsNode(); val d = rule.density.density
            val text = rule.onAllNodes(hasText(t) and hasTestTag("alarm-link-text"), useUnmergedTree = true).onFirst().fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>(); text.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val top = (text.positionInRoot.y - box.positionInRoot.y) / d
            val bottom = (box.positionInRoot.y + box.size.height - (text.positionInRoot.y + text.size.height)) / d
            assertEquals("$t top vs bottom", top, bottom, 0.75f + 1f / d)
        }
    }

    @Test fun ticketStubIsThirtyPercentAndItsTextIs1_2xTheListTicketsAtAlarm() {
        // A plain ticket (the list's, stubScale 1) composed after the alarm: index 0 of each tag is the alarm's, 1 the plain one.
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED, alarmStyle = AlarmStyle.THEME).forAlarm()) {
                androidx.compose.foundation.layout.Column {
                    AlarmScreen(content, AlarmStyle.THEME, {}, {}, {}, now = { start.minusSeconds(2 * 3600 + 600) })
                    app.seatcue.ui.components.ShowTicket(start, "ALLU Cinemas: Kokapet", "SCREEN 1", "DOLBY CINEMA", { start.minusSeconds(2 * 3600 + 600) })
                }
            }
        }
        val ticket = rule.onAllNodesWithTag("ticket", useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.width
        val stub = rule.onAllNodesWithTag("ticket-stub", useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.width
        assertEquals(0.30f, stub / ticket, 0.01f)
        fun size(i: Int): Float {
            val r = mutableListOf<TextLayoutResult>()
            rule.runOnUiThread { rule.onAllNodesWithTag("ticket-time", useUnmergedTree = true)[i].fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(r) }
            return r.single().layoutInput.style.fontSize.value
        }
        assertEquals(1.2f, size(0) / size(1), 0.01f)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
    @Test fun seatChipGapsAboveCapsAndBelowBaselineAreEqual() {
        show(AlarmStyle.THEME, Motion.FULL, c = content.copy(seatIds = listOf("G10", "G11", "F2")))
        val gaps = rule.assertOpticallyCentred("seat-chip", "seat-chip-text")
        rule.onAllNodesWithTag("seat-chip").assertCountEquals(3)
        for (i in 0 until 3) rule.onAllNodesWithTag("seat-chip")[i].assertHeightIsEqualTo(47.9.dp)
        assertTrue("gap ${gaps.top}", gaps.top > 14f)
    }

    private val fifteen = listOf("A1", "A2", "A3", "A4", "B10", "B11", "B12", "C1", "C2", "D10", "D11", "E1", "E2", "F12", "F13")

    private fun assertFifteenWrapUnclipped(scale: Float) {
        show(AlarmStyle.THEME, Motion.FULL, c = content.copy(seatIds = fifteen), fontScale = scale)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val chips = rule.onAllNodesWithTag("seat-chip")
        chips.assertCountEquals(15)
        for (i in 0 until 15) {
            val b = chips[i].getUnclippedBoundsInRoot()
            assertTrue("chip $i horizontally inside at $scale: $b", b.left >= root.left && b.right <= root.right)
            assertTrue("chip $i not clipped", chips[i].fetchSemanticsNode().size.height > 0 && b.bottom - b.top >= 47.dp)
        }
        assertTrue("wrapped to several rows", chips[0].getUnclippedBoundsInRoot().top < chips[14].getUnclippedBoundsInRoot().top)
    }

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
    @Test fun fifteenSeatsWrapWithoutClippingAt360dp() = assertFifteenWrapUnclipped(1f)

    @Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
    @Test fun fifteenSeatsWrapWithoutClippingAtFontScale1_3() = assertFifteenWrapUnclipped(1.3f)

    @Test fun movieLineUsesTheThemeLineHeight() {
        show(AlarmStyle.THEME, Motion.FULL)
        val results = mutableListOf<TextLayoutResult>()
        rule.runOnUiThread { rule.onNodeWithText("Monsoon Static").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
        val l = results.single()
        assertEquals(1.3f, l.layoutInput.style.lineHeight.value, 0.001f)
        assertTrue(l.layoutInput.style.lineHeight.isEm)
    }
}
