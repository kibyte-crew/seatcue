package app.seatcue.ui.components

import androidx.compose.ui.unit.Density
import app.seatcue.core.bms.SeatLayoutCodec
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.ui.create.SeatSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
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

    @Test fun theRowNextToTheScreenIsTheLastLayoutRow() {
        // BMS draws the screen beyond the last row of the data (R23, checked on its own seat page for ALLU: A, PLATINUM, far at the back and S by the screen),
        // and SeatMatcher's front and back follow it: the last layout row sits right under the arc, the first at the bottom.
        for (file in listOf("seatlayout-ALUC-8083.decrypted.txt", "seatlayout-PVHM-29308.decrypted.txt", "seatlayout-IGMH-90587.decrypted.txt")) {
            val l = fixture(file)
            val g = geo(2.625f, l)
            assertTrue("$file: arc, then rows", g.boxes.first().top >= g.m.arcBlockH)
            assertEquals("$file: nearest the screen", l.rows.last().name, g.boxes.first().row.name)
            assertEquals("$file: farthest", l.rows.first().name, g.boxes.last().row.name)
            assertEquals(l.rows.reversed().map { it.name }, g.boxes.map { it.row.name })
            assertEquals("the row letter tap reports the layout index", l.rows.lastIndex, g.boxes.first().layoutIndex)
            assertEquals(0, g.boxes.last().layoutIndex)
            val onFirstDrawn = g.hit(g.m.labelW / 2f, g.boxes.first().top + 1f) as Hit.OnLabel
            assertEquals(l.rows.lastIndex, onFirstDrawn.box.layoutIndex)
        }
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
        val a = g.cellNear(g.centre(g.boxes[0], 3).first, g.boxes[0].top + 1f)!!   // D, last seat
        val b = g.cellNear(g.centre(g.boxes[2], 0).first, g.boxes[2].top + 1f)!!   // B, first seat
        val one = g.block(layout, a, b); val other = g.block(layout, b, a)
        assertEquals(one.ids, other.ids)
        assertEquals(listOf(one.left, one.top, one.right, one.bottom), listOf(other.left, other.top, other.right, other.bottom))
        assertEquals(g.seatsLeft(a.box), one.left)
        assertEquals(g.seatsLeft(a.box) + 4 * g.m.cellW, one.right)
        assertEquals(g.boxes[0].top, one.top)
        assertEquals(g.boxes[2].top + g.m.cellH, one.bottom)
        assertTrue("B2 is in, the aisle after it is not a seat", "B2" in one.ids && one.ids.none { it == "B0" || it == "C0" })
    }

    // ---- the preview and the commit are one thing ----

    private fun fixture(name: String) = SeatLayoutCodec.parse(javaClass.getResource("/fixtures/$name")!!.readText().trimEnd('\n', '\r'))

    private fun MapGeometry.on(row: SeatRow, col: Int) = Hit.OnSeat(boxes.first { it.row === row }, col)

    /** Every non-gap seat whose whole cell lies inside the preview rectangle: what the user sees enclosed, worked out from pixels alone. */
    private fun MapGeometry.enclosed(b: Block): Set<String> = boxes.flatMap { box ->
        box.row.seats.mapIndexedNotNull { col, seat ->
            val x = seatsLeft(box) + col * m.cellW
            seat.id.takeIf { !seat.isGap && x >= b.left && x + m.cellW <= b.right && box.top >= b.top && box.top + m.cellH <= b.bottom }
        }
    }.toSet()

    @Test fun thePreviewRectangleEnclosesExactlyTheSeatsThatCommit() {
        for (file in listOf("seatlayout-ALUC-8083.decrypted.txt", "seatlayout-PVHM-29308.decrypted.txt", "seatlayout-IGMH-90587.decrypted.txt")) {
            val l = fixture(file)
            val g = geo(2.625f, l)
            val seats = l.rows.flatMap { r -> r.seats.indices.filter { !r.seats[it].isGap }.map { r to it } }
            val drags = mutableListOf<Pair<Pair<SeatRow, Int>, Pair<SeatRow, Int>>>()
            // across an aisle: from the last seat before a gap that has seats on both sides to the first seat after it, a few rows down
            val across = l.rows.firstNotNullOf { r ->
                val gap = r.seats.indices.firstOrNull { i -> r.seats[i].isGap && r.seats.take(i).any { !it.isGap } && r.seats.drop(i).any { !it.isGap } }
                gap?.let { i -> r to (r.seats.indexOfLast { !it.isGap && r.seats.indexOf(it) < i } to r.seats.indices.first { it > i && !r.seats[it].isGap }) }
            }
            val (row, cols) = across
            val below = l.rows[minOf(l.rows.lastIndex, l.rows.indexOf(row) + 3)]
            drags += (row to cols.first) to (below to cols.second)
            drags += (below to cols.second) to (row to cols.first)                           // and the other way round
            drags += seats.first() to seats.last()                                           // the whole hall
            drags += seats.last() to seats.first()
            val rnd = kotlin.random.Random(7)
            repeat(40) { drags += seats.random(rnd) to seats.random(rnd) }
            for ((from, to) in drags) {
                val a = g.on(from.first, from.second); val b = g.on(to.first, to.second)
                val block = g.block(l, a, b)
                val commit = SeatSelection.rect(l, g.seat(a), g.seat(b))
                assertEquals("$file ${g.seat(a).id} -> ${g.seat(b).id}: what is committed", commit, block.ids)
                assertEquals("$file ${g.seat(a).id} -> ${g.seat(b).id}: what the rectangle encloses", commit, g.enclosed(block))
            }
        }
    }

    @Test fun aMoveWithinTheSameCellDoesNoWork() {
        val l = fixture("seatlayout-ALUC-8083.decrypted.txt")
        val g = geo(2.625f, l)
        val view = MapView().apply { viewW = g.width.toFloat(); contentW = g.width.toFloat(); contentH = g.height.toFloat(); capH = g.height.toFloat() }
        val drag = androidx.compose.runtime.mutableStateOf<DragPreview?>(null)
        val row = l.rows.first { it.name == "G" }; val box = g.boxes.first { it.row === row }
        val d = DragState(g.on(row, 3), mark = true)
        fun at(col: Int, dx: Float) = androidx.compose.ui.geometry.Offset(g.seatsLeft(box) + col * g.m.cellW + dx, box.top + g.m.cellH / 2f)
        d.moveTo(view, g, l, false, at(7, 2f), drag)
        val ids = d.ids; val rect = drag.value
        assertEquals(7 - 3 + 1, ids.size)
        d.moveTo(view, g, l, false, at(7, 5f), drag)             // the finger moved, but it is still over the same seat
        d.moveTo(view, g, l, false, at(7, g.m.cellW - 3f), drag)
        assertSame("no new block was worked out", ids, d.ids)
        assertSame("no new preview was written", rect, drag.value)
        d.moveTo(view, g, l, false, at(9, 5f), drag)             // another seat: new work
        assertEquals(9 - 3 + 1, d.ids.size)
        assertNotSame(rect, drag.value)
    }

    @Test fun theFingerOverAnAisleDoesNotChangeWhatTheRectangleEncloses() {
        val l = fixture("seatlayout-ALUC-8083.decrypted.txt")
        val g = geo(2.625f, l)
        val row = l.rows.first { it.name == "G" }          // slots 11-13 are an aisle
        val start = g.on(row, 9)                           // slot 10
        val overAisle = g.cellNear(g.seatsLeft(g.boxes.first { it.row === row }) + 11 * g.m.cellW + 3f, g.boxes.first { it.row === row }.top + 2f)!!
        val block = g.block(l, start, overAisle)
        assertEquals(g.enclosed(block), block.ids)
        assertTrue(block.ids.none { it == "G0" })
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
