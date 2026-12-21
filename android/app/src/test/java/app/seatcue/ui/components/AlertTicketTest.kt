package app.seatcue.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal fun ticketSpec(
    dates: List<String> = listOf("20261219", "20261220"), venues: List<String> = listOf("V1", "V2"), windows: List<TimeWindow> = listOf(TimeChips.EVENING),
    format: String? = "DOLBY CINEMA", seats: SeatPreference = SeatPreference(2, true, null, false, null, null, true),
) = AlertSpec("hyderabad", "HYD", "film", "Film", null, format, emptySet(), venues, dates, windows, null, seats, "ET1")

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlertTicketTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    private fun d(day: Int, month: Int = 12) = LocalDate.of(2026, month, day)   // 19 Dec 2026 is a Saturday

    @Test fun datesLabelRules() {
        assertEquals("Sat 19–Sun 20", datesLabel(listOf(d(19), d(20))))
        assertEquals("Sat 19–Mon 21", datesLabel(listOf(d(21), d(19), d(20))))
        assertEquals("Sat 19", datesLabel(listOf(d(19))))
        assertEquals("Sat 19", datesLabel(listOf(d(19), d(19))))
        assertEquals("3 dates", datesLabel(listOf(d(19), d(21), d(25))))
        assertEquals("3 dates", datesLabel(listOf(d(19), d(20), d(25))))
        assertEquals("Sat 19, Mon 21", datesLabel(listOf(d(19), d(21))))
        assertEquals("Wed 30–Thu 31", datesLabel(listOf(d(30), d(31))))
        assertEquals("Thu 31–Fri 1", datesLabel(listOf(d(31), LocalDate.of(2027, 1, 1))))
        assertEquals("", datesLabel(emptyList()))
    }

    @Test fun stubDateLinesRules() {
        val today = LocalDate.of(2026, 12, 18)
        assertEquals("Thu 30" to "Dec 2027", stubDateLines(listOf(LocalDate.of(2027, 12, 30)), today))
        assertEquals("Sat 19–Sun 20" to "Dec", stubDateLines(listOf(d(19), d(20)), today))
        assertEquals("Thu 31–Fri 1" to "Dec–Jan 2027", stubDateLines(listOf(d(31), LocalDate.of(2027, 1, 1)), today))
        assertEquals("3 dates" to "Dec", stubDateLines(listOf(d(19), d(23), d(27)), today))
    }

    @Test fun seatsBadgeRules() {
        fun seats(count: Int, together: Boolean = false, picked: Set<String>? = null, watch: Boolean = true) =
            ticketSpec(seats = SeatPreference(count, together, null, false, null, picked, watch))
        assertEquals("2 together", seatsBadge(seats(2, together = true)))
        assertEquals("any 2 of 14 marked", seatsBadge(seats(2, picked = (1..14).map { "G$it" }.toSet())))
        assertEquals("any 2 of 14 marked", seatsBadge(seats(2, together = true, picked = (1..14).map { "G$it" }.toSet())))
        assertEquals("G10, G11", seatsBadge(seats(2, picked = setOf("G11", "G10"))))
        assertEquals("Any seat", seatsBadge(seats(1)))
        assertEquals("Any seat", seatsBadge(seats(1, together = true)))
        assertEquals("Any 3 seats", seatsBadge(seats(3)))
        assertEquals("Shows only", seatsBadge(seats(2, together = true, watch = false)))
    }

    @Test fun windowLabelRules() {
        assertEquals("Any time", windowLabel(emptyList()))
        assertEquals("Evening", windowLabel(listOf(TimeChips.EVENING)))
        assertEquals("Morning, Night", windowLabel(listOf(TimeChips.MORNING, TimeChips.NIGHT)))
        assertEquals("6–9 PM", windowLabel(listOf(TimeWindow(LocalTime.of(18, 0), LocalTime.of(21, 0)))))
        assertEquals("11 AM–2 PM", windowLabel(listOf(TimeWindow(LocalTime.of(11, 0), LocalTime.of(14, 0)))))
        assertEquals("6:30–9 PM", windowLabel(listOf(TimeWindow(LocalTime.of(18, 30), LocalTime.of(21, 0)))))
        assertEquals("After 6 PM", windowLabel(listOf(TimeWindow(LocalTime.of(18, 0), null))))
    }

    private fun show(spec: AlertSpec, names: Map<String, String> = mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"), muted: Boolean = false) = compose.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AlertTicket(spec, names, muted = muted, today = LocalDate.of(2026, 12, 18)) }
    }

    private fun description() = compose.onNodeWithTag("alert-ticket").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    @Test fun fifteenPickedSeatsAreFifteenPillsNoneTruncated() {
        val ids = (1..15).map { "G$it" }.toSet()
        show(ticketSpec(seats = SeatPreference(15, false, null, false, null, ids, true)))
        compose.onAllNodesWithTag("seat-crumb", useUnmergedTree = true).assertCountEquals(15)
        (1..15).forEach { compose.onNodeWithText("G$it", useUnmergedTree = true).assertExists() }
        assertTrue("one description", description()!!.endsWith("G1, G2, G3, G4, G5, G6, G7, G8, G9, G10, G11, G12, G13, G14, G15"))
    }

    @Test fun nonPickedSeatsKeepTheirText() {
        show(ticketSpec())
        compose.onAllNodesWithTag("seat-crumb", useUnmergedTree = true).assertCountEquals(0)
        assertEquals("2 together", compose.onNodeWithTag("ticket-seats", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString())
    }

    @Test fun ticketsReadAsOneDescription() {
        show(ticketSpec())
        assertEquals("Saturday 19 December to Sunday 20 December, Evening, ALLU Kokapet and PVR Nexus Mall, Dolby Cinema, 2 together", description())
        compose.onNodeWithTag("alert-ticket").assertExists()
    }

    @Test fun stubAndRightSide() {
        show(ticketSpec())
        compose.onNodeWithTag("ticket-dates", useUnmergedTree = true).assertExists()
        assertEquals("Sat 19–Sun 20", textOf("ticket-dates")); assertEquals("Evening", textOf("ticket-window"))
        assertEquals("ALLU Kokapet", textOf("ticket-venue")); assertEquals("+ PVR Nexus Mall", textOf("ticket-more")); assertEquals("2 together", textOf("ticket-seats"))
        assertTrue(compose.onAllNodesWithTag("ticket-format", useUnmergedTree = true).fetchSemanticsNodes().size == 1)
    }

    @Test fun moreThanTwoTheatresCount() {
        show(ticketSpec(venues = listOf("V1", "V2", "V3")))
        assertEquals("+2 more", textOf("ticket-more"))
        assertEquals("Saturday 19 December to Sunday 20 December, Evening, ALLU Kokapet and 2 more, Dolby Cinema, 2 together", description())
    }

    @Test fun anyFormatHasNoBadge() {
        show(ticketSpec(format = null, windows = emptyList()))
        assertTrue(compose.onAllNodesWithTag("ticket-format", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertEquals("Any time", textOf("ticket-window"))
        assertEquals("Saturday 19 December to Sunday 20 December, any time, ALLU Kokapet and PVR Nexus Mall, 2 together", description())
    }

    @Test fun ticketShowsLabelledFormatAndSeatsLines() {
        show(ticketSpec())
        fun node(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
        node("Format").assertExists(); node("Seats").assertExists(); node("2 together").assertExists()
        val format = node("Format").getBoundsInRoot(); val seats = node("Seats").getBoundsInRoot()
        assertTrue("Seats ${seats.top} vs Format ${format.bottom}", seats.top >= format.bottom + 8.dp)
    }

    @Test fun ticketOmitsFormatLineForAny() {
        show(ticketSpec(format = null))
        compose.onAllNodesWithText("Format", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("Seats", useUnmergedTree = true).assertExists()
    }

    private fun datesLayout(scale: Float, spec: AlertSpec = ticketSpec(dates = listOf("20271219", "20271220"))): TextLayoutResult {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    AlertTicket(spec, mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"), Modifier.width(360.dp), today = LocalDate.of(2026, 12, 18))
                }
            }
        }
        compose.waitForIdle()
        val node = compose.onNodeWithTag("ticket-dates", useUnmergedTree = true).fetchSemanticsNode()
        val layout = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(layout)
        return layout[0]
    }

    @Test fun stubIsThirtyPercentOfTheAlertTicket() {
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                AlertTicket(ticketSpec(), mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"), Modifier.width(318.dp), today = LocalDate.of(2026, 12, 18))
            }
        }
        val ticket = compose.onNodeWithTag("alert-ticket", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
        val stub = compose.onNodeWithTag("ticket-stub", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width
        assertEquals(0.30f, stub / ticket, 0.01f)
    }

    @Test fun stubTextIsNeverClippedAtLargeFontScales() {
        // On a 318 dp ticket the stub is about 95 dp, 71 dp of it content: the widest stub contents must stay inside it.
        var scale by mutableStateOf(1f)
        var window by mutableStateOf<List<TimeWindow>>(emptyList())
        compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                    SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                        AlertTicket(ticketSpec(windows = window, venues = listOf("V1", "V2", "V3")), mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall", "V3" to "X"), Modifier.width(318.dp), today = LocalDate.of(2026, 12, 18))
                    }
                }
            }
        for (w in listOf(emptyList(), listOf(TimeChips.EVENING), listOf(TimeChips.MORNING))) {
            for (s in listOf(1f, 1.3f, 1.5f)) {
                compose.runOnIdle { scale = s; window = w }
                compose.waitForIdle()
                val stub = compose.onNodeWithTag("ticket-stub", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                for (tag in listOf("ticket-dates", "ticket-month", "ticket-window")) {
                    val node = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
                    val b = node.boundsInRoot
                    assertTrue("$tag x$s outside the stub: $b in $stub", b.left >= stub.left - 0.5f && b.right <= stub.right + 0.5f && b.top >= stub.top - 0.5f && b.bottom <= stub.bottom + 0.5f)
                    val r = mutableListOf<TextLayoutResult>()
                    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(r)
                    r.firstOrNull()?.let { assertTrue("$tag x$s text ${it.size} wider than the stub $stub", it.size.width <= stub.width + 0.5f) }
                }
                assertEquals("Sat 19–Sun 20", textOf("ticket-dates"))
                assertEquals(if (w.isEmpty()) "Any time" else if (w == listOf(TimeChips.EVENING)) "Evening" else "Morning", textOf("ticket-window"))
                compose.onNodeWithTag("ticket-more", useUnmergedTree = true).assertExists()
                assertEquals("+2 more", textOf("ticket-more"))
            }
        }
    }

    @Test fun dateRangeIsOneLineOrBreaksAfterTheDashOnAPhone() {
        val l = datesLayout(1f)
        if (l.lineCount != 1) assertEquals("–", l.layoutInput.text.text.substring(l.getLineStart(0), l.getLineEnd(0)).trimEnd().takeLast(1))
        assertTrue(l.lineCount <= 2)
        assertTrue("not clipped", !l.didOverflowWidth && !l.didOverflowHeight)
    }

    @Test fun dateSizeIsChosenOnTheFirstFrame() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                AlertTicket(ticketSpec(dates = listOf("20271219", "20271220")), mapOf("V1" to "ALLU Cinemas: Kokapet"), Modifier.width(360.dp), today = LocalDate.of(2026, 12, 18))
            }
        }
        fun layout(): TextLayoutResult {
            val out = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag("ticket-dates", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(out)
            return out[0]
        }
        val first = layout()
        compose.mainClock.advanceTimeBy(1000); compose.waitForIdle()
        val later = layout()
        assertEquals(later.layoutInput.style.fontSize, first.layoutInput.style.fontSize)
        assertEquals(later.lineCount, first.lineCount)
        assertTrue(first.layoutInput.style.fontSize.value in 12f..22f)
    }

    @Test fun dateStaysTheRealSlotSizeWhenTheRightColumnRemeasures() {
        var names by mutableStateOf(mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    AlertTicket(ticketSpec(dates = listOf("20271219", "20271220")), names, Modifier.width(360.dp), today = LocalDate.of(2026, 12, 18))
                }
            }
        }
        fun drawn(): Pair<TextLayoutResult, Float> {
            val node = compose.onNodeWithTag("ticket-dates", useUnmergedTree = true).fetchSemanticsNode()
            val out = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(out)
            return out[0] to node.boundsInRoot.width
        }
        val (before, w0) = drawn()
        names = mapOf("V1" to "A much longer cinema name than before: Kokapet Annexe", "V2" to "PVR")
        compose.waitForIdle()
        val (after, w1) = drawn()
        assertEquals(before.layoutInput.style.fontSize, after.layoutInput.style.fontSize)
        assertEquals("the drawn layout is the one measured for the real slot", w1, after.size.width.toFloat(), 0.5f)
        assertEquals(w0, w1, 0.5f)
    }

    @Test fun dateRangeAtFontScale2IsOneLineOrBreaksAfterTheDash() {
        val l = datesLayout(2f)
        assertTrue("shrunk below 22 sp in the narrow stub", l.layoutInput.style.fontSize.value < 22f)
        if (l.lineCount != 1) {
            assertEquals(2, l.lineCount)
            assertEquals("–", l.layoutInput.text.text.substring(l.getLineStart(0), l.getLineEnd(0)).trimEnd().takeLast(1))
        }
    }

    @Test fun ticketWrapsAtFontScale2() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    AlertTicket(ticketSpec(), mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"), Modifier.width(360.dp), today = LocalDate.of(2026, 12, 18))
                }
            }
        }
        val ticketRight = compose.onNodeWithTag("alert-ticket", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.right
        val boxes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
        assertTrue(boxes.size >= 6)
        boxes.forEach { assertTrue("text right ${it.right} past ticket right $ticketRight", it.right <= ticketRight + 0.5f) }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) assertTrue("text ${boxes[i]} overlaps ${boxes[j]}", !boxes[i].overlaps(boxes[j]))
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun longFormatKeepsItsWordsOnTheTicketAtEveryFontScale() {
        var scale by mutableStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    AlertTicket(ticketSpec(format = "DOLBY ATMOS LASER 4K"), mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall"), Modifier.width(360.dp), today = LocalDate.of(2026, 12, 18))
                }
            }
        }
        listOf(1f, 2f).forEach { s ->
            scale = s
            compose.waitForIdle()
            val ticket = compose.onNodeWithTag("alert-ticket", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals("the ticket is the 360 dp phone wide", 360f, ticket.width, 0.5f)
            val textNode = compose.onNodeWithTag("ticket-format-text", useUnmergedTree = true).fetchSemanticsNode()
            val layout = mutableListOf<TextLayoutResult>()
            textNode.config[SemanticsActions.GetTextLayoutResult].action!!(layout)
            val last = layout[0].lineCount - 1
            assertEquals("at ${s}x the text is Laser 4K", "Laser 4K", layout[0].layoutInput.text.text)
            assertTrue("at ${s}x the words are ellipsized (lines ${layout[0].lineCount})", !layout[0].isLineEllipsized(last))
            val mark = compose.onNode(hasContentDescription("Dolby Atmos") and hasAnyAncestor(hasTestTag("ticket-format")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            listOf(textNode.boundsInRoot, mark).forEach {
                assertTrue("at ${s}x $it is not inside the ticket $ticket", it.left >= ticket.left && it.right <= ticket.right + 0.5f && it.top >= ticket.top && it.bottom <= ticket.bottom)
            }
        }
    }

    private fun textOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config
        .getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
}
