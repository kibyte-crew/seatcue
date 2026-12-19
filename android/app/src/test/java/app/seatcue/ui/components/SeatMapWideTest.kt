package app.seatcue.ui.components

import androidx.compose.ui.unit.Density
import app.seatcue.core.bms.SeatLayoutCodec
import app.seatcue.ui.create.SeatSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure maths behind the wide-hall map: opening zoom, row-label thinning, the pan pill and edge scrolling. */
class SeatMapWideTest {
    private val cell = SeatDims.CellW.value
    private val cellH = SeatDims.CellH.value
    private fun open(cols: Int, viewDp: Float = 360f) = openingScale(cols * cell, viewDp, cellH, WideMap.ReadablePitchDp, SeatDims.MaxScale)
    private fun fixture(name: String) = SeatLayoutCodec.parse(javaClass.getResource("/fixtures/$name")!!.readText().trimEnd('\n', '\r'))

    @Test fun aWideHallOpensAtTheReadableZoomAndANarrowOneStaysFitted() {
        val wide = open(48)
        assertEquals("row pitch 12 dp", WideMap.ReadablePitchDp, wide * cellH, 0.01f)
        assertTrue("fit would crowd: ${360f / (48 * cell)}", 360f / (48 * cell) * cellH < WideMap.ReadablePitchDp)
        assertEquals("12 columns fit already, at 1x", 1f, open(12), 0f)
        val mid = open(20)   // 20 * 21.5 = 430 > 360: fit 0.837, pitch 18.5 dp, so fitted
        assertEquals(360f / (20 * cell), mid, 0.001f)
    }

    @Test fun labelsAreThinnedSoNoTwoTouchAndFirstAndLastAlwaysShow() {
        val gap = WideMap.LabelHeightDp
        for (pitch in listOf(5f, 7.7f, 8f, 10f, 11f, 12f, 20f)) for (n in listOf(2, 3, 14, 15, 30)) {
            if ((n - 1) * pitch < gap) continue   // two rows closer than a label: first and last cannot both show
            val ys = List(n) { it * pitch }
            val shown = visibleLabelIndices(ys, gap)
            assertEquals("first, pitch $pitch n $n", 0, shown.first())
            assertEquals("last, pitch $pitch n $n", n - 1, shown.last())
            shown.zipWithNext().forEach { (a, b) -> if (shown.size > 1) assertTrue("pitch $pitch n $n: $a-$b closer than the label", ys[b] - ys[a] >= gap) }
        }
        assertEquals("readable pitch shows every row", (0 until 14).toList(), visibleLabelIndices(List(14) { it * 12f }, WideMap.LabelHeightDp))
        assertEquals(listOf(0, 2, 4, 6, 8, 10, 12), visibleLabelIndices(List(13) { it * 8f }, WideMap.LabelHeightDp))
        assertEquals("denser when zoomed in", true, visibleLabelIndices(List(14) { it * 12f }, gap).size > visibleLabelIndices(List(14) { it * 7.7f }, gap).size)
    }

    @Test fun aRowLetterTapGoesToTheNearestLetterWithin48dp() {
        val ys = listOf(0f, 11f, 22f, 200f)
        assertEquals(0, nearestLabel(ys, -5f, 48f))
        assertEquals("between two: the nearer", 1, nearestLabel(ys, 15f, 48f))
        assertEquals("24 dp from the only letter nearby", 3, nearestLabel(ys, 224f, 48f))
        assertNull("further than half the target from every letter", nearestLabel(ys, 100f, 48f))
        assertNull(nearestLabel(emptyList(), 0f, 48f))
    }

    @Test fun thePillSizeFollowsTheVisibleFractionAndItsPlaceFollowsThePan() {
        assertNull("whole hall visible: no pill", scrollPill(300f, 330f, 330f, 0f, 20f))
        val start = scrollPill(300f, 300f, 600f, 0f, 20f)!!
        assertEquals(150f, start.width, 0.01f); assertEquals(0f, start.left, 0.01f)
        val end = scrollPill(300f, 300f, 600f, -300f, 20f)!!
        assertEquals(150f, end.left, 0.01f)
        val mid = scrollPill(300f, 300f, 600f, -150f, 20f)!!
        assertEquals(75f, mid.left, 0.01f)
        assertEquals("never thinner than the minimum", 20f, scrollPill(300f, 300f, 6000f, 0f, 20f)!!.width, 0.01f)
    }

    @Test fun aDragNearAnEdgeScrollsThatWay() {
        assertEquals(0f, edgeScrollSpeed(180f, 360f, 36f, 7f), 0f)
        assertTrue(edgeScrollSpeed(5f, 360f, 36f, 7f) < 0f)
        assertTrue(edgeScrollSpeed(355f, 360f, 36f, 7f) > 0f)
        assertEquals(-7f, edgeScrollSpeed(-10f, 360f, 36f, 7f), 0f)
    }

    @Test fun theRealWideHallsOpenReadableAndNeverOverlapLabelsAtFit() {
        for (file in listOf("seatlayout-SRCA-3045.decrypted.txt", "seatlayout-SRMO-27809.decrypted.txt", "seatlayout-ALUC-8083.decrypted.txt")) {
            val l = fixture(file)
            val cols = l.rows.maxOf { it.seats.size }
            val g = MapGeometry(mapItems(l), cols, MapMetrics(Density(1f), androidx.compose.ui.unit.Dp(0f), SeatDims.SectionH), l.rows.size)
            val viewDp = 360f - 2 * 15f - 2 * WideCardPadDp - SeatDims.LabelW.value
            val fit = minOf(1f, viewDp / g.width.toFloat())
            val labelled = g.boxes.filter { SeatSelection.rowLabel(it.row) != null }
            assertTrue("$file has labelled rows ($cols cols)", labelled.size > 2)
            // fit: thinned labels never touch
            val fitYs = labelled.map { (it.top + g.m.cellH / 2f) * fit }
            val shownFit = visibleLabelIndices(fitYs, WideMap.LabelHeightDp)
            assertTrue("$file at fit has fewer labels than rows", shownFit.size < labelled.size)
            assertEquals(0, shownFit.first()); assertEquals(labelled.lastIndex, shownFit.last())
            shownFit.zipWithNext().forEach { (a, b) -> assertTrue("$file fit: ${fitYs[b] - fitYs[a]}", fitYs[b] - fitYs[a] >= WideMap.LabelHeightDp) }
            // opening zoom: 12 dp pitch and every label shown
            val s = openingScale(g.width.toFloat(), viewDp, g.m.cellH.toFloat(), WideMap.ReadablePitchDp, SeatDims.MaxScale)
            assertEquals("$file pitch", WideMap.ReadablePitchDp, g.m.cellH * s, 0.1f)
            val openYs = labelled.map { (it.top + g.m.cellH / 2f) * s }
            assertEquals("$file shows every label when opened", labelled.size, visibleLabelIndices(openYs, WideMap.LabelHeightDp).size)
        }
    }

    private val WideCardPadDp = WideCardPad.value
}
