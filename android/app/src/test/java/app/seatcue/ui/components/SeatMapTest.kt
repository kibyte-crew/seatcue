package app.seatcue.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.up
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.data.SeatColours
import app.seatcue.ui.theme.SeatCueTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SeatMapTest {
    @get:Rule val rule = createComposeRule()

    /** [pattern]: `o` free, `x` booked, `w` wheelchair, `_` gap. Numbers ascend from 1 over the non-gap seats. */
    private fun row(code: String, pattern: String, category: String = "A", spacer: Boolean = false): SeatRow {
        var n = 0
        return SeatRow(code, code, category, pattern.mapIndexed { i, c ->
            if (c == '_') Seat(code, i + 1, 0, category, 'G') else Seat(code, i + 1, ++n, category, when (c) { 'o' -> '1'; 'w' -> '7'; else -> '2' })
        }, spacer)
    }

    private val layout = SeatLayout(mapOf("A" to "Gold", "B" to "Platinum"), listOf(row("A", "oooo", "A"), row("B", "ooxo", "A"), row("C", "ow_o", "B")))

    private fun show(
        appearance: Appearance = Appearance(animations = Motion.REDUCED), marked: Set<String> = emptySet(), matched: Set<String> = emptySet(),
        l: SeatLayout = layout, onSeat: ((Seat) -> Unit)? = null, onRow: ((Int) -> Unit)? = null, onPaint: ((Set<String>, Boolean) -> Unit)? = null,
        zoomable: Boolean = true, legend: Boolean = true,
    ) = rule.setContent { Themed(appearance) { SeatMap(l, marked, matched, onSeat, onRow, onPaint, zoomable, legend = legend) } }

    @Composable private fun Themed(a: Appearance, content: @Composable () -> Unit) = SeatCueTheme(a, content)

    @Test fun seatMapReportsTappedSeat() {
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        rule.onNodeWithContentDescription("B2 free").performClick()
        assertEquals("B2", tapped?.id)
    }

    @Test fun rowTapSelectsRow() {
        var tapped: Int? = null
        show(onRow = { tapped = it })
        rule.onAllNodesWithContentDescription("row B")[0].performClick()
        assertEquals("the row's index in layout order", 1, tapped)
        tapped = null
        rule.onAllNodesWithContentDescription("row B")[1].performClick()   // the label on the other side does the same
        assertEquals(1, tapped)
    }

    @Test fun rowLetterSaysUnmarkWhenTheWholeRowIsMarked() {
        rule.setContent { Themed(Appearance(animations = Motion.REDUCED)) { SeatMap(layout, setOf("B1", "B2", "B3", "B4", "A1"), emptySet(), null, {}, null, true, legend = true) } }
        val on = { row: String -> rule.onAllNodesWithContentDescription("row $row")[0].fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label }
        assertEquals("Unmark row B", on("B"))
        assertEquals("both letters of the row say so", "Unmark row B", rule.onAllNodesWithContentDescription("row B")[1].fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label)
        assertEquals("one seat of four is not the row", "Mark row A", on("A"))
        assertEquals("Mark row C", on("C"))
    }

    @Test fun tapBookedSeatMarksIt() {
        // BookMyShow holds seats as booked and frees them at random: those are the seats worth watching, so a tap marks one like any other.
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        rule.onNodeWithContentDescription("B3 booked").performClick()
        assertEquals("B3", tapped?.id)
        tapped = null
        rule.onNodeWithContentDescription("B3 booked").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))   // and TalkBack can
        rule.onNodeWithContentDescription("B3 booked").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("B3", tapped?.id)
    }

    @Test fun theActionAnnouncedToTalkBackSaysWatchOrStopWatching() {
        show(marked = setOf("B3", "A1"), onSeat = {})
        fun label(desc: String) = rule.onNodeWithContentDescription(desc).fetchSemanticsNode().config[SemanticsActions.OnClick].label
        assertEquals("Watch B2", label("B2 free"))
        assertEquals("Watch B4", label("B4 free"))
        assertEquals("Stop watching A1", label("A1 wanted"))
        assertEquals("Stop watching B3", label("B3 booked and wanted"))
    }

    @Test fun tapOnAMarkedBookedSeatReportsItToo() {
        var tapped: Seat? = null
        show(marked = setOf("B3"), onSeat = { tapped = it })
        rule.onNodeWithContentDescription("B3 booked and wanted").performClick()
        assertEquals("B3", tapped?.id)   // the view model unmarks it
    }

    @Test fun anAisleIsNeverTapped() {
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        val aisle = with(rule.density) {
            val a = rule.onNodeWithContentDescription("C2 wheelchair").getUnclippedBoundsInRoot()
            val d = rule.onNodeWithContentDescription("C3 free").getUnclippedBoundsInRoot()
            Offset(((a.right + d.left) / 2).toPx(), ((a.top + a.bottom) / 2).toPx())
        }
        rule.onRoot().performTouchInput { down(aisle); up() }
        assertNull(tapped)
    }

    @Test fun colourBlindAddsShapes() {
        show(Appearance(colourBlindSafe = true, animations = Motion.REDUCED), marked = setOf("A1", "B3"), matched = setOf("A2"))
        rule.onNodeWithContentDescription("A1 wanted").assertExists()
        rule.onNodeWithContentDescription("A2 matched").assertExists()
        rule.onNodeWithContentDescription("B3 booked and wanted").assertExists()   // a marked booked seat reads as both
        rule.onNodeWithContentDescription("A3 free").assertExists()
    }

    @Test fun highContrastStillDescribesStates() {
        show(Appearance(seatColours = SeatColours.HIGH_CONTRAST, animations = Motion.REDUCED), matched = setOf("A2"))
        rule.onNodeWithContentDescription("A2 matched").assertExists()
    }

    @Test fun wheelchairSeatIsDescribedAndTappable() {
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        rule.onNodeWithContentDescription("C2 wheelchair").performClick()
        assertEquals("C2", tapped?.id)
        rule.onAllNodesWithContentDescription("C2 free").assertCountEquals(0)
    }

    @Test fun gapsHaveNoSeatNode() {
        show()
        rule.onAllNodesWithContentDescription("C0", substring = true).assertCountEquals(0)
    }

    @Test fun screenIsAboveTheLastRowAndRowsAreReversed() {
        show()
        val c = rule.onNodeWithContentDescription("C1 free").getUnclippedBoundsInRoot()
        val a = rule.onNodeWithContentDescription("A1 free").getUnclippedBoundsInRoot()
        assertTrue("last row C is drawn above first row A", c.top < a.top)
        val screen = rule.onNodeWithContentDescription("Screen").getUnclippedBoundsInRoot()
        assertTrue("screen is above the nearest row", screen.bottom <= c.top)
    }

    @Test fun seatsRunLeftToRightInDataOrder() {
        show()
        val s1 = rule.onNodeWithContentDescription("A1 free").getUnclippedBoundsInRoot()
        val s4 = rule.onNodeWithContentDescription("A4 free").getUnclippedBoundsInRoot()
        assertTrue(s1.left < s4.left)
    }

    @Test fun onlyMatchedSeatsObserveTheAnimatedGlow() {
        // The glow state reaches matched seats only (the draw phase reads it nowhere else), so only they redraw on each pulse frame.
        val glow = androidx.compose.runtime.mutableFloatStateOf(0.5f)
        SeatState.entries.forEach { assertEquals(it == SeatState.MATCHED, seatGlow(it, glow) != null) }
    }

    @Test fun highContrastMatchedHasRingAndWantedDotWithoutColourBlindMode() {
        assertTrue(Decoration.RING in seatDecorations(SeatState.MATCHED, colourBlind = false, highContrast = true))
        assertTrue(Decoration.DOT in seatDecorations(SeatState.WANTED, colourBlind = false, highContrast = true))
        assertTrue(seatDecorations(SeatState.MATCHED, false, false).isEmpty())
        assertTrue(Decoration.RING in seatDecorations(SeatState.MATCHED, true, false))
        assertTrue(Decoration.STRIKE in seatDecorations(SeatState.BOOKED, false, false))
    }


    // ---- the mock's map: labels, legend, sizes ----

    @Test fun rowLabelsBothSides() {
        val l = SeatLayout(mapOf("A" to "Gold"), listOf(row("L", "oo"), row("M", "oooo"), row("N", "oo")))
        show(l = l)
        rule.onAllNodesWithContentDescription("row M").assertCountEquals(2)
        rule.onAllNodesWithText("M").assertCountEquals(2)
        val (left, right) = rule.onAllNodesWithText("M").let { it[0].getUnclippedBoundsInRoot() to it[1].getUnclippedBoundsInRoot() }
        val seats = rule.onNodeWithContentDescription("M1 free").getUnclippedBoundsInRoot()
        val last = rule.onNodeWithContentDescription("M4 free").getUnclippedBoundsInRoot()
        assertTrue("one label before the seats, one after", minOf(left.left, right.left) < seats.left && maxOf(left.left, right.left) > last.left)
        assertEquals("same height: the labels sit in the row", left.top, right.top)
    }

    @Test fun rowLabelIsTheRowNameNotItsCode() {
        val l = SeatLayout(mapOf("A" to "Gold"), listOf(SeatRow("7", "M", "A", listOf(Seat("M", 1, 1, "A", '1')))))
        show(l = l)
        rule.onAllNodesWithText("M").assertCountEquals(2)
        rule.onAllNodesWithText("7").assertCountEquals(0)
        rule.onAllNodesWithContentDescription("row M").assertCountEquals(2)
    }

    @Test fun legendShown() {
        show()
        rule.onNodeWithText("free").assertExists(); rule.onNodeWithText("booked").assertExists(); rule.onNodeWithText("wanted").assertExists()
        rule.onAllNodesWithText("matched").assertCountEquals(0)   // the mock has no "matched" item
    }

    @Test fun legendCanBeLeftOut() {
        show(legend = false)
        rule.onAllNodesWithText("free").assertCountEquals(0)
    }

    @Test fun screenArcAndLabelShown() {
        show()
        rule.onNodeWithText("SCREEN").assertExists()
        rule.onNodeWithContentDescription("Screen").assertExists()
    }

    @Test fun seatCellsAreTheMocksSize() {
        show()   // 4 columns fit the width, so the map is at its natural size
        val a1 = rule.onNodeWithContentDescription("A1 free").getUnclippedBoundsInRoot()
        val a2 = rule.onNodeWithContentDescription("A2 free").getUnclippedBoundsInRoot()
        val b1 = rule.onNodeWithContentDescription("B1 free").getUnclippedBoundsInRoot()
        assertEquals("seat 18.5 dp + 3 dp gap", 21.5f, (a2.left - a1.left).value, 0.6f)
        assertEquals("seat 18.3 dp + 3.8 dp row gap", 22.1f, (a1.top - b1.top).value, 0.6f)
    }

    // ---- touch: tap, drag to mark, pinch ----

    private fun centre(desc: String): Offset = with(rule.density) {
        val b = rule.onNodeWithContentDescription(desc).getUnclippedBoundsInRoot()
        Offset(((b.left + b.right) / 2).toPx(), ((b.top + b.bottom) / 2).toPx())
    }

    /** Distance between seat 1 and seat 40 of row R3, which grows with the zoom (a node's own size does not). */
    private fun seatSpacing() = rule.onNodeWithContentDescription("R340 free").getUnclippedBoundsInRoot().left.value - rule.onNodeWithContentDescription("R31 free").getUnclippedBoundsInRoot().left.value

    private fun drag(from: String, to: String, via: List<String> = emptyList()) {
        val a = centre(from); val z = centre(to); val mid = via.map(::centre)
        rule.onRoot().performTouchInput { down(a); mid.forEach { moveTo(it) }; moveTo(z); up() }
    }

    @Test fun tapAtTheSeatCentreReportsThatSeatAtAnyZoom() {
        val big = SeatLayout(emptyMap(), List(20) { row("R$it", "o".repeat(40)) })
        var seat: Seat? = null
        show(l = big, onSeat = { seat = it })
        rule.onNodeWithContentDescription("R312 free").performClick()
        assertEquals("R312", seat?.id)
        rule.onNodeWithContentDescription("R31 free").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("the accessibility action works too", "R31", seat?.id)
    }

    @Test fun dragMarksTheRectangleBetweenTheTwoSeats() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(onPaint = { ids, mark -> painted = ids to mark })
        drag("A1 free", "B3 booked")
        assertEquals(setOf("A1", "A2", "A3", "B1", "B2", "B3") to true, painted)   // booked seats are part of the block
    }

    @Test fun dragStartedOnAMarkedSeatErases() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(marked = setOf("A2"), onPaint = { ids, mark -> painted = ids to mark })
        drag("A2 wanted", "A4 free")
        assertEquals(setOf("A2", "A3", "A4") to false, painted)
    }

    @Test fun dragAcrossAnAisleSkipsIt() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(onPaint = { ids, mark -> painted = ids to mark })
        drag("C2 wheelchair", "C3 free")   // row C is "ow_o": the aisle sits between them
        assertEquals(setOf("C2", "C3") to true, painted)
        assertTrue("an aisle is never part of a block", painted!!.first.none { it == "C0" })
    }

    @Test fun dragStartedOnAnAisleMarksNothing() {
        var calls = 0
        show(onPaint = { _, _ -> calls++ })
        val aisle = with(rule.density) {
            val a = rule.onNodeWithContentDescription("C2 wheelchair").getUnclippedBoundsInRoot()
            val d = rule.onNodeWithContentDescription("C3 free").getUnclippedBoundsInRoot()
            Offset(((a.right + d.left) / 2).toPx(), ((a.top + a.bottom) / 2).toPx())
        }
        val z = centre("A4 free")
        rule.onRoot().performTouchInput { down(aisle); moveTo(z); up() }
        assertEquals(0, calls)
    }

    @Test fun dragEndingOnAnAisleSnapsToTheNearestSeat() {
        var painted: Set<String>? = null
        show(onPaint = { ids, _ -> painted = ids })
        val aisle = with(rule.density) {
            val a = rule.onNodeWithContentDescription("C2 wheelchair").getUnclippedBoundsInRoot()
            val d = rule.onNodeWithContentDescription("C3 free").getUnclippedBoundsInRoot()
            Offset(((a.right + d.left) / 2).toPx() - 1f, ((a.top + a.bottom) / 2).toPx())
        }
        val a = centre("C1 free")
        rule.onRoot().performTouchInput { down(a); moveTo(aisle); up() }
        assertEquals(setOf("C1", "C2"), painted)
    }

    @Test fun aSmallMoveIsATapNotADrag() {
        var tapped: Seat? = null; var calls = 0
        show(onSeat = { tapped = it }, onPaint = { _, _ -> calls++ })
        val a = centre("A2 free")
        rule.onRoot().performTouchInput { down(a); moveTo(a + Offset(2f, 1f)); up() }
        assertEquals("A2", tapped?.id); assertEquals(0, calls)
    }

    @Test fun aDragThatNeverLeavesTheSeatStillMarksIt() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(onPaint = { ids, mark -> painted = ids to mark })
        val a = centre("A2 free")
        rule.onRoot().performTouchInput { down(a); moveTo(a + Offset(30f, 0f)); moveTo(a); up() }
        assertEquals(setOf("A2") to true, painted)
    }

    @Test fun dragFromBookedSeatMarks() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(onPaint = { ids, mark -> painted = ids to mark })
        drag("B3 booked", "B4 free")
        assertEquals(setOf("B3", "B4") to true, painted)
    }

    @Test fun dragFromMarkedBookedSeatErases() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(marked = setOf("B3", "B4"), onPaint = { ids, mark -> painted = ids to mark })
        drag("B3 booked and wanted", "B4 wanted")
        assertEquals(setOf("B3", "B4") to false, painted)
    }

    @Test fun dragEndingOnABookedSeatIncludesIt() {
        var painted: Pair<Set<String>, Boolean>? = null
        show(onPaint = { ids, mark -> painted = ids to mark })
        drag("B1 free", "B3 booked")
        assertEquals(setOf("B1", "B2", "B3") to true, painted)
    }

    @Test fun nothingHappensOnAMapThatCannotBeEdited() {
        show()
        val a = centre("A1 free"); val z = centre("B3 booked")
        rule.onRoot().performTouchInput { down(a); moveTo(z); up() }   // no callbacks to call, and no crash
        rule.onNodeWithContentDescription("A1 free").assertExists()
    }

    @Test fun twoFingersZoomAndNeverMark() {
        val big = SeatLayout(emptyMap(), List(6) { row("R$it", "o".repeat(40)) })
        var calls = 0
        show(l = big, onPaint = { _, _ -> calls++ })
        val before = seatSpacing()
        val c = centre("R320 free")
        rule.onRoot().performTouchInput { pinch(c - Offset(20f, 0f), c - Offset(60f, 0f), c + Offset(20f, 0f), c + Offset(60f, 0f)) }
        rule.waitForIdle()
        val after = seatSpacing()
        assertTrue("pinching out zooms in: $before -> $after", after > before * 1.5f)
        assertEquals(0, calls)
    }

    @Test fun mapThatFitsIsNotZoomable() {
        val big = SeatLayout(emptyMap(), List(6) { row("R$it", "o".repeat(40)) })
        show(l = big, zoomable = false)
        val before = rule.onNodeWithContentDescription("R31 free").getUnclippedBoundsInRoot()
        val c = centre("R320 free")
        rule.onRoot().performTouchInput { pinch(c - Offset(20f, 0f), c - Offset(60f, 0f), c + Offset(20f, 0f), c + Offset(60f, 0f)) }
        rule.waitForIdle()
        assertEquals(before, rule.onNodeWithContentDescription("R31 free").getUnclippedBoundsInRoot())
    }

    @Test fun dragAndPinchNeverRecomposeTheMap() {
        val big = SeatLayout(emptyMap(), List(8) { row("R$it", "o".repeat(30)) })
        val composed = HashMap<String, Int>()
        seatMapComposeProbe = { composed.merge(it, 1, Int::plus) }
        try {
            show(l = big, onPaint = { _, _ -> })
            rule.waitForIdle()
            val settled = composed.toMap()
            assertTrue("the map and its content were composed once: $settled", settled["map"] == 1 && settled["content"] == 1)
            val a = centre("R31 free"); val z = centre("R725 free")
            rule.onRoot().performTouchInput {
                down(a)
                repeat(12) { i -> moveTo(a + (z - a) * ((i + 1) / 12f)) }
                up()
            }
            rule.waitForIdle()
            assertEquals("a drag is drawn, not recomposed (neither the map nor its content)", settled, composed)
            val c = centre("R320 free")
            rule.onRoot().performTouchInput { pinch(c - Offset(20f, 0f), c - Offset(70f, 0f), c + Offset(20f, 0f), c + Offset(70f, 0f)) }
            rule.waitForIdle()
            assertEquals("a pinch is laid out, not recomposed (neither the map nor its content)", settled, composed)
        } finally { seatMapComposeProbe = null }
    }

    @Test fun committingTheMarksRecomposesOnce() {
        val big = SeatLayout(emptyMap(), List(8) { row("R$it", "o".repeat(30)) })
        val composed = HashMap<String, Int>()
        seatMapComposeProbe = { composed.merge(it, 1, Int::plus) }
        try {
            var marked by mutableStateOf(emptySet<String>())
            rule.setContent { Themed(Appearance(animations = Motion.REDUCED)) { SeatMap(big, marked, emptySet(), null, null, { ids, m -> marked = if (m) marked + ids else marked - ids }, true) } }
            rule.waitForIdle()
            val settled = composed.toMap()
            drag("R31 free", "R410 free")
            rule.waitForIdle()
            assertEquals("rows R3 and R4, seats 1-10", 20, marked.size)
            rule.onNodeWithContentDescription("R32 wanted").assertExists()
            assertTrue("one pass for the commit, not one per move: $settled -> $composed", composed.keys.all { composed.getValue(it) - settled.getValue(it) <= 2 })
        } finally { seatMapComposeProbe = null }
    }

    // ---- pure layout logic ----

    @Test fun mapItemsReverseRowsWithSectionLabelsOncePerCategoryChange() {
        val items = mapItems(layout)
        assertEquals(listOf(MapItem.Section("PLATINUM"), MapItem.Row(layout.rows[2]), MapItem.Section("GOLD"), MapItem.Row(layout.rows[1]), MapItem.Row(layout.rows[0])), items)
    }

    @Test fun spacerGoesBelowTheRowThatHasSpacerBeforeAwayFromTheScreen() {
        // layout order A B C D, D is nearest the screen. spacerBefore on C = gap between B and C. Drawn: D C [gap] B A.
        val l = SeatLayout(emptyMap(), listOf(row("A", "o"), row("B", "o"), row("C", "o", spacer = true), row("D", "o")))
        assertEquals(listOf("D", "C", "gap", "B", "A"), mapItems(l).map { if (it is MapItem.Row) it.row.code else "gap" })
    }

    @Test fun spacerOnTheFirstLayoutRowDrawsNothing() {
        val l = SeatLayout(emptyMap(), listOf(row("A", "o", spacer = true), row("B", "o")))
        assertEquals(listOf("B", "A"), mapItems(l).map { (it as MapItem.Row).row.code })
    }

    @Test fun seatStatePriority() {
        val free = Seat("A", 1, 1, "A", '1'); val booked = Seat("A", 2, 2, "A", '2'); val chair = Seat("A", 3, 3, "A", '7')
        assertEquals(SeatState.FREE, seatState(free, emptySet(), emptySet()))
        assertEquals(SeatState.WANTED, seatState(free, setOf("A1"), emptySet()))
        assertEquals(SeatState.MATCHED, seatState(free, setOf("A1"), setOf("A1")))
        assertEquals(SeatState.BOOKED, seatState(booked, emptySet(), emptySet()))
        assertEquals("a marked booked seat is neither plain booked nor plain wanted", SeatState.BOOKED_WANTED, seatState(booked, setOf("A2"), emptySet()))
        assertEquals("A3 wheelchair", seatDescription(chair, SeatState.FREE))
        assertEquals("A3 wanted", seatDescription(chair, SeatState.WANTED))
        assertEquals("A2 booked", seatDescription(booked, SeatState.BOOKED))
        assertEquals("A2 booked and wanted", seatDescription(booked, SeatState.BOOKED_WANTED))
    }

    @Test fun markedBookedSeatDrawnAsWanted() {
        // The draw state of a marked booked seat: the booked bar (never colour alone) AND the wanted outline and tint, and in colour-blind or
        // high-contrast mode the wanted dot as well, so it can be told from a plain booked seat and from a free wanted one.
        val plain = seatDecorations(SeatState.BOOKED, colourBlind = false, highContrast = false)
        val marked = seatDecorations(SeatState.BOOKED_WANTED, colourBlind = false, highContrast = false)
        assertTrue(Decoration.STRIKE in plain && Decoration.STRIKE in marked)
        assertTrue(Decoration.DOT in seatDecorations(SeatState.BOOKED_WANTED, colourBlind = true, highContrast = false))
        assertTrue(Decoration.DOT in seatDecorations(SeatState.BOOKED_WANTED, colourBlind = false, highContrast = true))
        assertTrue(Decoration.DOT !in plain)
        assertTrue("only the wanted outline and tint tell them apart without the shapes", seatPaintsWantedLook(SeatState.BOOKED_WANTED) && !seatPaintsWantedLook(SeatState.BOOKED))
        assertTrue(seatPaintsWantedLook(SeatState.WANTED) && !seatPaintsWantedLook(SeatState.FREE) && !seatPaintsWantedLook(SeatState.MATCHED))
    }

    @Test fun markedBookedSeatsInABlockReadAsWantedOnTheMap() {
        show(marked = setOf("B1", "B2", "B3", "B4"))
        rule.onNodeWithContentDescription("B1 wanted").assertExists()
        rule.onNodeWithContentDescription("B3 booked and wanted").assertExists()
        rule.onAllNodesWithContentDescription("B3 booked").assertCountEquals(0)
    }

    @Test fun theDefaultMapKeepsRowLettersOnBothSidesAndHasNoWideCard() {
        show()
        rule.onAllNodesWithContentDescription("row A").assertCountEquals(2)
        rule.onAllNodesWithTag("seat-map-card").assertCountEquals(0)
        rule.onAllNodesWithTag("zoom-bar").assertCountEquals(0)
    }
}
