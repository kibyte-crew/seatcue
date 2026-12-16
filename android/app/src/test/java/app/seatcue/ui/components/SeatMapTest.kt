package app.seatcue.ui.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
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
        appearance: Appearance = Appearance(animations = Motion.REDUCED), wanted: Set<String> = emptySet(), matched: Set<String> = emptySet(),
        l: SeatLayout = layout, onSeat: ((Seat) -> Unit)? = null, onRow: ((SeatRow) -> Unit)? = null,
    ) = rule.setContent { Themed(appearance) { SeatMap(l, wanted, matched, onSeat, onRow) } }

    @Composable private fun Themed(a: Appearance, content: @Composable () -> Unit) = SeatCueTheme(a, content)

    @Test fun seatMapReportsTappedSeat() {
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        rule.onNodeWithContentDescription("B2 free").performClick()
        assertEquals("B2", tapped?.id)
    }

    @Test fun rowTapSelectsRow() {
        var tapped: SeatRow? = null
        show(onRow = { tapped = it })
        rule.onNodeWithContentDescription("row B").performClick()
        assertEquals("B", tapped?.code)
    }

    @Test fun bookedSeatNotTappable() {
        var tapped: Seat? = null
        show(onSeat = { tapped = it })
        rule.onNodeWithContentDescription("B3 booked").assertHasNoClickAction()
        rule.onNodeWithContentDescription("B3 booked").performTouchInput { click() }
        assertNull(tapped)
    }

    @Test fun colourBlindAddsShapes() {
        show(Appearance(colourBlindSafe = true, animations = Motion.REDUCED), wanted = setOf("A1", "B3"), matched = setOf("A2"))
        rule.onNodeWithContentDescription("A1 wanted").assertExists()
        rule.onNodeWithContentDescription("A2 matched").assertExists()
        rule.onNodeWithContentDescription("B3 booked").assertExists()   // booked outranks wanted: it cannot be had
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

    @Test fun zoomedOutLargeLayoutDisablesSeatTouchButKeepsSemanticsAndRowTaps() {
        val big = SeatLayout(emptyMap(), List(20) { row("R$it", "o".repeat(40)) })
        var row: SeatRow? = null
        var seat: Seat? = null
        show(l = big, onSeat = { seat = it }, onRow = { row = it })
        rule.onNodeWithContentDescription("R31 free").performTouchInput { click() }
        assertNull(seat)
        rule.onNodeWithContentDescription("R31 free").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
        rule.onNodeWithContentDescription("row R3").performClick()
        assertEquals("R3", row?.code)
    }

    @Test fun semanticsClickWorksWhenZoomedOut() {
        val big = SeatLayout(emptyMap(), List(20) { row("R$it", "o".repeat(40)) })
        var seat: Seat? = null
        show(l = big, onSeat = { seat = it })
        rule.onNodeWithContentDescription("R312 free").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("R312", seat?.id)
    }

    @Test fun onlyMatchedSeatsObserveTheAnimatedGlow() {
        // Drawing a seat is not counted by redraws (captureToImage repaints everything), so assert the cause instead:
        // the glow state reaches matched seats only, and the matched seat does see it change during the pulse.
        val glow = androidx.compose.runtime.mutableFloatStateOf(0.5f)
        SeatState.entries.forEach { assertEquals(it == SeatState.MATCHED, seatGlow(it, glow) != null) }
        SeatDrawCounter.glowValues.clear()
        rule.mainClock.autoAdvance = false
        show(Appearance(animations = Motion.FULL), wanted = setOf("A1"), matched = setOf("A2"))
        repeat(12) { rule.mainClock.advanceTimeBy(100); rule.onRoot().captureToImage() }
        assertTrue("pulse varied the glow: ${SeatDrawCounter.glowValues}", SeatDrawCounter.glowValues.size > 3)
    }

    @Test fun highContrastMatchedHasRingAndWantedDotWithoutColourBlindMode() {
        assertTrue(Decoration.RING in seatDecorations(SeatState.MATCHED, colourBlind = false, highContrast = true))
        assertTrue(Decoration.DOT in seatDecorations(SeatState.WANTED, colourBlind = false, highContrast = true))
        assertTrue(seatDecorations(SeatState.MATCHED, false, false).isEmpty())
        assertTrue(Decoration.RING in seatDecorations(SeatState.MATCHED, true, false))
        assertTrue(Decoration.STRIKE in seatDecorations(SeatState.BOOKED, false, false))
    }

    @Test fun seatCellsAreAtLeast48dpWhenTapsAreEnabled() {
        show(onSeat = {})
        val b = rule.onNodeWithContentDescription("A1 free").getUnclippedBoundsInRoot()
        assertTrue(b.width >= 48.dp && b.height >= 48.dp)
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
        assertEquals(SeatState.BOOKED, seatState(booked, setOf("A2"), emptySet()))
        assertEquals("A3 wheelchair", seatDescription(chair, SeatState.FREE))
        assertEquals("A3 wanted", seatDescription(chair, SeatState.WANTED))
    }
}
