package app.seatcue.ui.components

import androidx.compose.ui.unit.Density
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a touch lands, in pure pixels: the same numbers the map is laid out with. */
class SeatMapGeometryTest {
    /** `o` free, `x` booked, `_` aisle. */
    private fun row(name: String, pattern: String, category: String = "A", spacer: Boolean = false): SeatRow {
        var n = 0
        return SeatRow(name, name, category, pattern.mapIndexed { i, c ->
            if (c == '_') Seat(name, 0, 0, category, '0') else Seat(name, i + 1, ++n, category, if (c == 'o') '1' else '2')
        }, spacer)
    }

    private val layout = SeatLayout(
        mapOf("A" to "Gold", "B" to "Platinum"),
        listOf(row("A", "ooxo", "A"), row("B", "oo_o", "A"), row("C", "o_oo", "B", spacer = true), row("D", "oooo", "B")),
    )

    private fun geo(density: Float = 2.625f, l: SeatLayout = layout) =
        MapGeometry(mapItems(l), l.rows.maxOf { it.seats.size }, MapMetrics(Density(density)), l.rows.size)

    private fun MapGeometry.centre(b: RowBox, col: Int) = (seatsLeft(b) + col * m.cellW + m.cellW / 2f) to (b.top + m.cellH / 2f)

    @Test fun everySeatCentreHitsThatSeatAtEveryDensity() {
        for (d in listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f)) {
            val g = geo(d)
            for (b in g.boxes) b.row.seats.forEachIndexed { col, seat ->
                val (x, y) = g.centre(b, col)
                val h = g.hit(x, y)
                if (seat.isGap) assertEquals("density $d: aisle ${b.row.name}$col", Hit.Miss, h)
                else assertEquals("density $d: ${seat.id}", seat.id, g.seat(h as Hit.OnSeat).id)
            }
        }
    }

    @Test fun rowsAreDrawnReversedAndKnowTheirLayoutIndex() {
        val g = geo()
        assertEquals(listOf("D", "C", "B", "A"), g.boxes.map { it.row.name })
        assertEquals(listOf(3, 2, 1, 0), g.boxes.map { it.layoutIndex })
        assertTrue("each row is lower than the one before", g.boxes.zipWithNext().all { (a, b) -> b.top > a.top })
    }

    @Test fun heightCountsTheArcSectionNamesAndSpacerGaps() {
        val g = geo()
        val m = g.m
        // arc block, "PLATINUM" name, D, C, a gap (C has a spacer before it, drawn below it), "GOLD" name, B, A
        assertEquals(m.arcBlockH + 2 * m.sectionH + 5 * m.cellH, g.height)
        assertEquals(2 * m.labelW + 4 * m.cellW, g.width)
    }

    @Test fun lettersOnBothSidesAreLabelHits() {
        val g = geo(); val b = g.boxes[2]
        val y = b.top + g.m.cellH / 2f
        assertEquals(Hit.OnLabel(b).box, (g.hit(g.m.labelW / 2f, y) as Hit.OnLabel).box)
        assertEquals(b, (g.hit(g.width - g.m.labelW / 2f, y) as Hit.OnLabel).box)
        assertEquals(Hit.Miss, g.hit(-1f, y)); assertEquals(Hit.Miss, g.hit(g.width.toFloat(), y))
    }

    @Test fun theArcAndTheSectionNamesAreNothing() {
        val g = geo()
        assertEquals(Hit.Miss, g.hit(g.width / 2f, g.m.arcBlockH / 2f))
        assertEquals(Hit.Miss, g.hit(g.width / 2f, g.m.arcBlockH + g.m.sectionH / 2f))
    }

    @Test fun aDragOverAnAisleSnapsToTheNearestSeat() {
        val g = geo()
        val b = g.boxes.first { it.row.name == "B" }   // "oo_o": the aisle is column 2
        val onAisleLeftHalf = g.cellNear(g.seatsLeft(b) + 2 * g.m.cellW + g.m.cellW * 0.2f, b.top + 1f)!!
        assertEquals("B2", g.seat(onAisleLeftHalf).id)
        val outsideRight = g.cellNear(g.width + 500f, b.top + 1f)!!
        assertEquals("B3", g.seat(outsideRight).id)    // the last seat, past the aisle
        val above = g.cellNear(g.width / 2f, -50f)!!
        assertEquals("the row nearest the screen", "D", above.box.row.name)
        val below = g.cellNear(g.width / 2f, g.height + 50f)!!
        assertEquals("A", below.box.row.name)
        val between = g.cellNear(g.width / 2f, g.boxes[1].top - 2f)!!     // in the gap above C: the nearer row
        assertTrue(between.box.row.name in setOf("C", "D"))
    }

    @Test fun aBlockIsTheCellsBetweenTwoSeatsInEitherOrder() {
        val g = geo()
        val a = g.cellNear(g.centre(g.boxes[0], 3).first, g.boxes[0].top + 1f)!!
        val b = g.cellNear(g.centre(g.boxes[2], 0).first, g.boxes[2].top + 1f)!!
        val one = g.block(a, b); val other = g.block(b, a)
        assertEquals(one.toList(), other.toList())
        assertEquals(g.seatsLeft(a.box).toFloat(), one[0], 0f)
        assertEquals((g.seatsLeft(a.box) + 4 * g.m.cellW).toFloat(), one[2], 0f)
        assertEquals(g.boxes[0].top.toFloat(), one[1], 0f)
        assertEquals((g.boxes[2].top + g.m.cellH).toFloat(), one[3], 0f)
    }

    @Test fun anAllAisleRowHasNoSeatToSnapTo() {
        val l = SeatLayout(emptyMap(), listOf(row("A", "___")))
        assertNull(geo(1f, l).cellNear(10f, geo(1f, l).boxes[0].top + 1f))
    }
}

class MapViewTest {
    private fun view(viewW: Float, contentW: Float, contentH: Float, capH: Float = 400f) = MapView().apply {
        this.viewW = viewW; this.contentW = contentW; this.contentH = contentH; this.capH = capH
    }

    @Test fun opensFittedToTheWidthAndNeverAboveOne() {
        assertEquals(0.5f, view(300f, 600f, 200f).fit, 0f)
        assertEquals(1f, view(300f, 200f, 200f).fit, 0f)
        assertEquals(0.5f, view(300f, 600f, 200f).scaleNow(true), 0f)
        assertEquals(0.5f, view(300f, 600f, 200f).apply { scale = 2f }.scaleNow(false), 0f)   // not zoomable: always fitted
    }

    @Test fun zoomIsClampedBetweenFitAndMax() {
        val v = view(300f, 600f, 200f)
        v.scale = 9f; assertEquals(SeatDims.MaxScale, v.scaleNow(true), 0f)
        v.scale = 0.1f; assertEquals(0.5f, v.scaleNow(true), 0f)
    }

    @Test fun aSmallMapStaysCentred() {
        val v = view(300f, 200f, 100f)
        assertEquals(50f, v.clampX(0f, 1f), 0f)
        assertEquals(50f, v.clampX(-999f, 1f), 0f)
    }

    @Test fun aZoomedMapPansOnlyInsideItsEdges() {
        val v = view(300f, 600f, 200f)
        assertEquals(0f, v.clampX(40f, 1f), 0f)                  // cannot pull the left edge past the viewport's
        assertEquals(-300f, v.clampX(-900f, 1f), 0f)             // nor the right edge
        assertEquals(-120f, v.clampX(-120f, 1f), 0f)
    }

    @Test fun theViewportGrowsWithTheZoomButOnlyToTheCap() {
        val v = view(300f, 600f, 400f, capH = 500f)
        assertEquals("fitted: exactly the fitted map", 200f, v.viewH(0.5f), 0f)
        assertEquals(400f, v.viewH(1f), 0f)
        assertEquals("capped: the page can still be scrolled from the map's own edge", 500f, v.viewH(2f), 0f)
        assertEquals("a fitted map taller than the cap is shown whole", 800f, view(300f, 300f, 800f, capH = 500f).viewH(1f), 0f)
        assertEquals(-300f, v.clampY(-999f, 2f), 0f)             // 800 tall in a 500 viewport
    }
}
