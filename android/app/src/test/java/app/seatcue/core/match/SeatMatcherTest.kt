package app.seatcue.core.match

import app.seatcue.core.bms.SeatLayoutCodec
import app.seatcue.core.model.RowRange
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.SeatRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatMatcherTest {
    /**
     * One column per pattern char: 'o' free, 'x' taken, '.' gap/aisle. Seat numbers count real seats only
     * (they continue across a gap, as in real data), so number != column once a gap appears.
     */
    private fun row(name: String, pattern: String, cat: String = "A"): SeatRow {
        var n = 0
        val seats = pattern.mapIndexed { i, ch ->
            when (ch) {
                '.' -> Seat(name, 0, 0, cat, '0')
                'o' -> Seat(name, i + 1, ++n, cat, '1')
                'x' -> Seat(name, i + 1, ++n, cat, '2')
                else -> error("bad pattern char $ch")
            }
        }
        return SeatRow("1", name, cat, seats)
    }

    private val legend = mapOf("A" to "GOLD", "B" to "RECLINER")

    private fun layout(vararg rows: SeatRow, names: Map<String, String> = legend) = SeatLayout(names, rows.toList())

    private fun pref(
        count: Int, together: Boolean = false, rows: RowRange? = null, centre: Boolean = false,
        category: String? = null, picked: Set<String>? = null,
    ) = SeatPreference(count, together, rows, centre, category, picked, true)

    private fun ids(seats: List<Seat>?) = seats?.map { it.id }

    private fun match(l: SeatLayout, p: SeatPreference) = ids(SeatMatcher.match(l, p))

    private fun resource(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()

    private fun fixture() = SeatLayoutCodec.parse(resource("seatlayout-ALUC-8083.decrypted.txt").trimEnd('\n', '\r'))

    // ---- Together ----

    @Test fun twoTogetherFindsAdjacentPair() {
        // free at columns 1, 3, 4: only 3-4 is an adjacent pair
        assertEquals(listOf("A4", "A5"), match(layout(row("A", "xoxoox")), pref(2, together = true)))
    }

    @Test fun gapBreaksTogether() {
        // A1 and A2 have consecutive numbers but an aisle sits between them
        assertNull(match(layout(row("A", "o.o")), pref(2, together = true)))
        assertEquals(listOf("A1", "A2"), match(layout(row("A", "o.o")), pref(2)))
        assertEquals(listOf("A2", "A3"), match(layout(row("A", "o.oo")), pref(2, together = true)))
    }

    @Test fun takenSeatBreaksTogether() {
        assertNull(match(layout(row("A", "oxo")), pref(2, together = true)))
    }

    @Test fun togetherNeverSpansTwoRows() {
        assertNull(match(layout(row("A", "oxx"), row("B", "oxx")), pref(2, together = true)))
        assertEquals(listOf("A1", "B1"), match(layout(row("A", "oxx"), row("B", "oxx")), pref(2)))
    }

    @Test fun togetherUsesColumnIndexNotSlot() {
        // every real seat has slot 1; the gap has slot 0 like real data. Adjacency must come from position.
        val seats = listOf(
            Seat("A", 1, 1, "A", '1'), Seat("A", 1, 2, "A", '1'), Seat("A", 0, 0, "A", '0'),
            Seat("A", 1, 3, "A", '1'), Seat("A", 1, 4, "A", '1'),
        )
        val l = layout(SeatRow("1", "A", "A", seats))
        assertEquals(listOf("A1", "A2"), match(l, pref(2, together = true)))
        assertNull(match(l, pref(3, together = true)))
    }

    @Test fun togetherWithCentreNeedsEveryGroupSeatInCentre() {
        // width 10: centre columns are 2..7; free columns 1,2,3 -> group 1-2 pokes out of the centre
        assertEquals(listOf("A3", "A4"), match(layout(row("A", "xoooxxxxxx")), pref(2, together = true, centre = true)))
        assertNull(match(layout(row("A", "ooxxxxxxxx")), pref(2, together = true, centre = true)))
    }

    // ---- Centre ----

    @Test fun centreExcludesEdges() {
        assertNull(match(layout(row("A", "ooxxxxxxoo")), pref(1, centre = true)))
        assertNotNull(match(layout(row("A", "ooxxxxxxoo")), pref(1)))
        // free columns 1,2,7,8 of 10: 2 and 7 are the inclusive bounds of the middle half, 1 and 8 are out
        val l = layout(row("A", "xooxxxxoox"))
        assertEquals(listOf("A3", "A8"), match(l, pref(2, centre = true)))
        assertNull(match(l, pref(3, centre = true)))
    }

    /** Columns (0-based, within the row) at which a lone free seat counts as centre in a row of [width] seats. */
    private fun centreColumns(width: Int, leadingGaps: Int = 0, trailingGaps: Int = 0): List<Int> =
        (0 until width).filter { c ->
            val seats = "x".repeat(width).replaceRange(c, c + 1, "o")
            val pattern = ".".repeat(leadingGaps) + seats + ".".repeat(trailingGaps)
            SeatMatcher.match(layout(row("A", pattern)), pref(1, centre = true)) != null
        }

    @Test fun centreOfFortySeatRowIsColumns10To29() {
        assertEquals((10..29).toList(), centreColumns(40))
    }

    @Test fun centreOfOddWidthRowRoundsOutwardSymmetrically() {
        // seat midpoint must lie in [w/4, 3w/4], inclusive
        assertEquals((10..28).toList(), centreColumns(39))
        assertEquals((2..4).toList(), centreColumns(7))
        assertEquals((1..3).toList(), centreColumns(5))
        assertEquals(listOf(1), centreColumns(3))
    }

    @Test fun centreBoundsAreInclusive() {
        assertEquals((1..4).toList(), centreColumns(6))
    }

    @Test fun centreOfTinyRowsIsNeverEmpty() {
        assertEquals(listOf(0), centreColumns(1))
        assertEquals(listOf(0, 1), centreColumns(2))
    }

    @Test fun centreSpanIgnoresLeadingAndTrailingGapEntries() {
        // 3 + 10 + 5 columns: the span is the 10 real columns, so the centre is relative columns 2..7
        assertEquals((2..7).toList(), centreColumns(10, leadingGaps = 3, trailingGaps = 5))
    }

    // ---- Rows ----

    private fun rowsWithFreeSeatOnly(names: List<String>, free: Set<String>) =
        SeatLayout(legend, names.map { row(it, if (it in free) "ooo" else "xxx") })

    @Test fun rowRangeUsesLayoutOrder() {
        val names = listOf("A", "B", "C", "D", "E", "F", "G", "H", "J", "K")   // no I
        val onlyJ = rowsWithFreeSeatOnly(names, setOf("J"))
        assertEquals(listOf("J2"), match(onlyJ, pref(1, rows = RowRange("H", "K"))))
        assertNull(match(onlyJ, pref(1, rows = RowRange("A", "H"))))
        assertEquals(listOf("J2"), match(onlyJ, pref(1, rows = RowRange("J", "J"))))
    }

    @Test fun rowRangeIsPositionalNotAlphabetical() {
        val names = listOf("Z", "B", "M", "A")
        // Z..M by position is rows Z, B, M; alphabetically B would be outside and A..Z everything
        assertEquals(listOf("B2"), match(rowsWithFreeSeatOnly(names, setOf("B")), pref(1, rows = RowRange("Z", "M"))))
        assertNull(match(rowsWithFreeSeatOnly(names, setOf("A")), pref(1, rows = RowRange("Z", "M"))))
    }

    @Test fun rowRangeWorksBackwards() {
        val names = listOf("A", "B", "C", "D")
        val onlyC = rowsWithFreeSeatOnly(names, setOf("C"))
        assertEquals(listOf("C2"), match(onlyC, pref(1, rows = RowRange("D", "B"))))
    }

    @Test fun rowRangeWithUnknownRowMatchesNothing() {
        val l = rowsWithFreeSeatOnly(listOf("A", "B", "C"), setOf("A", "B", "C"))
        assertNull(match(l, pref(1, rows = RowRange("B", "Q"))))
        assertNull(match(l, pref(1, rows = RowRange("Q", "B"))))
    }

    // ---- Category ----

    @Test fun categoryByName() {
        val l = layout(row("A", "ooo", cat = "A"), row("B", "ooo", cat = "B"))
        assertEquals(listOf("B1", "B2", "B3"), match(l, pref(3, together = true, category = "recliner")))
        assertEquals(listOf("B1", "B2", "B3"), match(l, pref(3, together = true, category = "RECL")))
        assertNull(match(l, pref(1, category = "platinum")))
    }

    @Test fun categoryMatchesLegendNameNotLetter() {
        val l = layout(row("A", "ooo", cat = "A"), row("B", "ooo", cat = "B"))
        assertNull(match(l, pref(1, category = "B")))
    }

    @Test fun categoryFallsBackToLetterWhenLegendLacksIt() {
        val l = layout(row("A", "ooo", cat = "Z"))
        assertEquals(listOf("A2"), match(l, pref(1, category = "z")))
    }

    @Test fun blankCategoryIsNoConstraint() {
        val l = layout(row("A", "ooo", cat = "A"))
        assertNotNull(match(l, pref(1, category = "  ")))
    }

    @Test fun constraintsAreAnded() {
        // recliner row has only edge seats free, gold row has centre seats free
        val l = layout(row("A", "xxxxooxxxx", cat = "A"), row("B", "ooxxxxxxxx", cat = "B"))
        assertNull(match(l, pref(1, centre = true, category = "recliner")))
        assertEquals(listOf("A5"), match(l, pref(1, centre = true, category = "gold")))
        assertNull(match(l, pref(1, rows = RowRange("B", "B"), centre = true)))
    }

    // ---- Picked seats ----

    @Test fun pickedSeatsOverrideChips() {
        val l = layout(row("A", "oooooo", cat = "A"), row("B", "oooooo", cat = "B"))
        // A1 and A2 are edge seats, wrong category and outside the row range: the picks win over all three chips
        val p = pref(2, rows = RowRange("B", "B"), centre = true, category = "recliner", picked = setOf("A1", "A2"))
        assertEquals(listOf("A1", "A2"), match(l, p))
    }

    @Test fun pickedSeatsMustBeFree() {
        val l = layout(row("A", "ooxooo"))
        assertNull(match(l, pref(3, picked = setOf("A2", "A3", "A4"))))
        assertEquals(listOf("A2", "A4"), match(l, pref(2, picked = setOf("A2", "A3", "A4"))))
    }

    @Test fun pickedSeatsStillHonourTogether() {
        val l = layout(row("A", "ooxooo"))
        assertNull(match(l, pref(2, together = true, picked = setOf("A2", "A4"))))
        assertEquals(listOf("A4", "A5"), match(l, pref(2, together = true, picked = setOf("A4", "A5"))))
    }

    @Test fun pickedSeatsOnlyCountThePickedOnes() {
        val l = layout(row("A", "oooooo"))
        assertEquals(listOf("A2"), match(l, pref(1, picked = setOf("A2"))))
        assertNull(match(l, pref(2, picked = setOf("A2"))))
        assertNull(match(l, pref(1, picked = emptySet())))
    }

    @Test fun pickedSeatIdsAreScopedToTheirRow() {
        val l = layout(row("A", "xxoo"), row("B", "oooo"))
        assertEquals(listOf("B1"), match(l, pref(1, picked = setOf("B1"))))
        assertNull(match(l, pref(1, picked = setOf("A1"))))   // A1 is taken even though B1 is free
    }

    // ---- Counts ----

    @Test fun notEnoughSeatsReturnsNull() {
        val l = layout(row("A", "oxo"), row("B", "xxx"))
        assertNull(match(l, pref(3)))
        assertEquals(listOf("A1", "A3"), match(l, pref(2)))
    }

    @Test fun anySeatCountStillApplies() {
        val l = layout(row("A", "oxx"), row("B", "xox"), row("C", "xxo"))
        assertEquals(listOf("A1", "B2", "C3"), match(l, pref(3)))
        assertNull(match(l, pref(4)))
        assertNull(match(layout(row("A", "oxx"), row("B", "xox")), pref(3)))
    }

    @Test fun emptyLayoutMatchesNothing() {
        assertNull(match(layout(), pref(1)))
    }

    @Test fun invalidSeatCountThrows() {
        val l = layout(row("A", "oooooooo"))
        assertThrows(IllegalArgumentException::class.java) { SeatMatcher.match(l, pref(0)) }
        assertThrows(IllegalArgumentException::class.java) { SeatMatcher.match(l, pref(7)) }
        assertThrows(IllegalArgumentException::class.java) { SeatMatcher.match(l, pref(-1, together = true)) }
        assertNotNull(SeatMatcher.match(l, pref(1)))
        assertNotNull(SeatMatcher.match(l, pref(6)))
    }

    // ---- Preference order ----

    @Test fun togetherPrefersGroupClosestToRowCentre() {
        assertEquals(listOf("A5", "A6"), match(layout(row("A", "oooooooooo")), pref(2, together = true)))
        // centre columns 4,5 taken: columns 2-3 and 6-7 are equally far -> lower column wins
        assertEquals(listOf("A3", "A4"), match(layout(row("A", "ooooxxoooo")), pref(2, together = true)))
    }

    @Test fun togetherTieBreaksTowardLowerColumn() {
        // width 9, centre column 4: pairs 3-4 and 4-5 are equally far
        assertEquals(listOf("A4", "A5"), match(layout(row("A", "ooooooooo")), pref(2, together = true)))
    }

    @Test fun centreDistanceOutranksMiddleRow() {
        // B is the middle row but only has edge pairs free; A has a pair next to its centre
        val l = layout(row("A", "oooooooox"), row("B", "ooxxxxxoo"), row("C", "xxxxxxxxx"))
        assertEquals(listOf("A4", "A5"), match(l, pref(2, together = true)))
    }

    @Test fun equalCentreDistancePrefersMiddleRow() {
        val full = "ooooooooo"
        assertEquals(listOf("B4", "B5"), match(layout(row("A", full), row("B", full), row("C", full)), pref(2, together = true)))
    }

    @Test fun middleRowIsOfTheAllowedRowsWhenThereIsARange() {
        val names = listOf("A", "B", "C", "D", "E", "F", "G")
        val l = SeatLayout(legend, names.map { row(it, "ooooooooo") })
        assertEquals(listOf("D4", "D5"), match(l, pref(2, together = true)))                              // middle of A..G
        assertEquals(listOf("E4", "E5"), match(l, pref(2, together = true, rows = RowRange("C", "G"))))   // middle of C..G
    }

    @Test fun middleRowTieGoesToTheEarlierRow() {
        val l = SeatLayout(legend, listOf("A", "B", "C", "D").map { row(it, "ooooooooo") })
        // two middle rows B and C are equally close -> earlier row in layout order
        assertEquals(listOf("B4", "B5"), match(l, pref(2, together = true)))
    }

    @Test fun notTogetherTakesFirstNByPreference() {
        val l = layout(row("A", "oxxxooxxxo"))   // free columns 0, 4, 5, 9; centre is between 4 and 5
        assertEquals(listOf("A5"), match(l, pref(1)))                                  // 4 and 5 tie -> lower column
        assertEquals(listOf("A5", "A6"), match(l, pref(2)))
        assertEquals(listOf("A1", "A5", "A6"), match(l, pref(3)))                      // 0 and 9 tie -> lower column; layout order out
    }

    @Test fun notTogetherSpreadsAcrossRowsByPreference() {
        val l = layout(row("A", "xxxxoxxxx"), row("B", "xxxxoxxxx"), row("C", "xxxxoxxxx"))
        assertEquals(listOf("B5"), match(l, pref(1)))
        assertEquals(listOf("A5", "B5"), match(l, pref(2)))   // A and C equally far from the middle -> A
    }

    // ---- Candidates and dedupe (R26: dedupe over every qualifying free seat, not the chosen N) ----

    /** One poll of a show as the service runs it: all qualifying seats go through the dedupe, the match is shown. */
    private class Poll(val match: List<String>?, val fresh: List<String>) {
        /** A notification is due only for a match with at least one newly opened qualifying seat. */
        val notifies get() = match != null && fresh.isNotEmpty()
    }

    private fun poll(d: SeatDedupe, l: SeatLayout, p: SeatPreference): Poll {
        val free = l.rows.flatMap { it.seats }.filter { it.available }.map { it.id }.toSet()
        val fresh = d.newMatches("show1", SeatMatcher.candidates(l, p), free)
        return Poll(match(l, p), fresh.map { it.id })
    }

    @Test fun candidatesAreEveryQualifyingFreeSeatInLayoutOrder() {
        val l = layout(row("A", "ooxoo", cat = "A"), row("B", "xooxo.", cat = "B"))
        assertEquals(listOf("A1", "A2", "A4", "A5", "B2", "B3", "B5"), ids(SeatMatcher.candidates(l, pref(1))))
        assertEquals(listOf("B2", "B3", "B5"), ids(SeatMatcher.candidates(l, pref(1, category = "recliner"))))
        assertEquals(listOf("A2", "A4"), ids(SeatMatcher.candidates(l, pref(1, centre = true, rows = RowRange("A", "A")))))
        assertEquals(listOf("A2", "B3"), ids(SeatMatcher.candidates(l, pref(1, picked = setOf("A2", "B3", "A3", "B1")))))
        assertEquals(emptyList<String>(), ids(SeatMatcher.candidates(l, pref(1, rows = RowRange("A", "Q")))))
    }

    @Test fun candidatesIgnoreCountAndTogether() {
        // a lone seat that cannot form a group is still a qualifying seat; the chosen group comes from match()
        val l = layout(row("A", "oxoox"))
        assertEquals(listOf("A1", "A3", "A4"), ids(SeatMatcher.candidates(l, pref(2, together = true))))
        assertEquals(listOf("A1", "A3", "A4"), ids(SeatMatcher.candidates(l, pref(6))))
        assertEquals(listOf("A3", "A4"), match(l, pref(2, together = true)))
    }

    @Test fun candidatesRejectInvalidCount() {
        assertThrows(IllegalArgumentException::class.java) { SeatMatcher.candidates(layout(row("A", "oo")), pref(0)) }
        assertThrows(IllegalArgumentException::class.java) { SeatMatcher.candidates(layout(row("A", "oo")), pref(7)) }
    }

    @Test fun matchIsAlwaysChosenFromCandidates() {
        val l = layout(row("A", "ooxoooxxoo"), row("B", "oxooxooooo", cat = "B"))
        for (p in listOf(pref(2, together = true), pref(3), pref(2, centre = true), pref(2, category = "recliner"))) {
            assertEquals(true, SeatMatcher.candidates(l, p).containsAll(SeatMatcher.match(l, p)!!))
        }
    }

    @Test fun subsetShiftDoesNotRenotify() {
        // N=1, Any seat: the centre-most seat is alerted, then booked; the next seat was free all along
        val d = SeatDedupe()
        val p = pref(1)
        val first = poll(d, layout(row("A", "ooooooooo")), p)
        assertEquals(listOf("A5"), first.match)
        assertEquals(true, first.notifies)

        val booked = poll(d, layout(row("A", "ooooxoooo")), p)
        assertEquals(listOf("A4"), booked.match)   // the match moved to another seat...
        assertEquals(emptyList<String>(), booked.fresh)   // ...which has been free all along
        assertEquals(false, booked.notifies)

        val reopened = poll(d, layout(row("A", "ooooooooo")), p)   // the booked centre seat comes back
        assertEquals(listOf("A5"), reopened.fresh)
        assertEquals(true, reopened.notifies)
    }

    @Test fun togetherShiftDoesNotRenotify() {
        // J16..J21 free in a 34-seat row, centre pair is J17-J18
        val d = SeatDedupe()
        val p = pref(2, together = true)
        val freeAll = layout(row("J", "x".repeat(15) + "oooooo" + "x".repeat(13)))
        val first = poll(d, freeAll, p)
        assertEquals(listOf("J17", "J18"), first.match)
        assertEquals(true, first.notifies)

        // J18 is booked: the best pair becomes J16-J17, but J16 was free all along
        val shifted = poll(d, layout(row("J", "x".repeat(15) + "oo" + "x" + "ooo" + "x".repeat(13))), p)
        assertEquals(listOf("J16", "J17"), shifted.match)
        assertEquals(emptyList<String>(), shifted.fresh)
        assertEquals(false, shifted.notifies)
    }

    @Test fun allBookedMarkedAreaRingsWhenFreed() {
        // The app's purpose: every marked seat is booked today, BookMyShow frees some later, and the alert rings then and not before.
        val marked = (1..8).flatMap { listOf("A$it", "B$it") }.toSet()
        val p = pref(2, picked = marked)
        val d = SeatDedupe()
        val today = poll(d, layout(row("A", "xxxxxxxx"), row("B", "xxxxxxxx")), p)
        assertNull(today.match); assertEquals(emptyList<String>(), today.fresh); assertEquals(false, today.notifies)

        val one = poll(d, layout(row("A", "xxxxxxxx"), row("B", "xxoxxxxx")), p)   // one seat freed: N is 2
        assertNull(one.match); assertEquals(false, one.notifies)

        val two = poll(d, layout(row("A", "xxxxxxxx"), row("B", "xxoxxoxx")), p)   // a second one: now it rings, with the seats that opened
        assertEquals(listOf("B3", "B6"), two.match)
        assertEquals("B3 was already seen free by the poll before, B6 is the seat that just opened", listOf("B6"), two.fresh)
        assertEquals(true, two.notifies)

        val unmarked = poll(SeatDedupe(), layout(row("A", "xxxxoxxo"), row("B", "xxxxxxxx")), pref(2, picked = setOf("B1", "B2", "B3")))
        assertNull("freed seats that were never marked do not count", unmarked.match)
    }

    @Test fun allBookedMarkedAreaTogetherRingsOnlyForAdjacentFreedSeats() {
        val marked = (1..6).map { "A$it" }.toSet()
        val p = pref(2, together = true, picked = marked)
        assertNull(match(layout(row("A", "xoxxox")), p))                                 // A2 and A5 are free but apart
        assertEquals(listOf("A2", "A3"), match(layout(row("A", "xooxxx")), p))
    }

    @Test fun markedAccessibleSeatAlwaysCounts() {
        // Owner rule (5.4.1): a seat in the marked set always counts, however it got there; the wheelchair option only decides what the presets build
        // and whether "Any seat" may take wheelchair seats.
        val l = layout(statusRow("A", '7', '1', '8'))
        fun marked(count: Int, vararg ids: String, include: Boolean = false) = SeatPreference(count, false, null, false, null, ids.toSet(), true, includeAccessible = include)
        assertEquals(listOf("A1"), match(l, marked(1, "A1")))
        assertEquals(listOf("A1"), match(l, marked(1, "A1", include = true)))
        assertEquals("a marked wheelchair seat counts next to a plain one", listOf("A1", "A2"), match(l, marked(2, "A1", "A2")))
        assertEquals(listOf("A1", "A2"), ids(SeatMatcher.candidates(l, marked(1, "A1", "A2"))))
        assertEquals("a wheelchair seat that is not marked stays out", listOf("A2"), ids(SeatMatcher.candidates(l, marked(1, "A2"))))
        assertNull("both marked seats are needed and one is a wheelchair seat that is booked", match(layout(statusRow("A", '2', '1')), marked(2, "A1", "A2")))
    }

    @Test fun anySeatMatchesAccessibleOnlyWhenToggled() {
        val onlyChairs = layout(statusRow("A", '7', '8'))
        assertNull(match(onlyChairs, SeatPreference(1, false, null, false, null, null, true, includeAccessible = false)))
        assertEquals(listOf("A1"), match(onlyChairs, SeatPreference(1, false, null, false, null, null, true, includeAccessible = true)))
        val mixed = layout(statusRow("A", '7', '1', '8'))
        assertEquals(listOf("A2"), match(mixed, SeatPreference(1, false, null, false, null, null, true, includeAccessible = false)))
        assertEquals(listOf("A1", "A2", "A3"), ids(SeatMatcher.candidates(mixed, SeatPreference(1, false, null, false, null, null, true, includeAccessible = true))))
    }

    @Test fun newlyFreedSeatFormingGroupNotifies() {
        val d = SeatDedupe()
        val p = pref(2, together = true)
        val split = poll(d, layout(row("A", "oxo")), p)   // two lone seats: no group, nothing to show
        assertNull(split.match)
        assertEquals(false, split.notifies)

        val joined = poll(d, layout(row("A", "ooo")), p)   // A2 frees up and completes a pair
        assertEquals(listOf("A1", "A2"), joined.match)
        assertEquals(listOf("A2"), joined.fresh)
        assertEquals(true, joined.notifies)
    }

    // ---- Real fixture ----

    @Test fun fixturePlatinumTogetherFindsTheOnlyFreePair() {
        // Row A is PLATINUM; its only free seats are columns 22 and 23 (A2, A1), both with 21 taken next to them
        val l = fixture()
        assertEquals(listOf("A2", "A1"), match(l, pref(2, together = true, category = "platinum")))
        assertNull(match(l, pref(3, category = "platinum")))
        assertNull(match(l, pref(2, together = true, category = "platinum", centre = true)))   // edge of the row, not centre
    }

    @Test fun fixtureCentreTogetherSitsAtTheCentreOfTheMiddleRow() {
        // 19 rows, A..S: the middle row is J (position 9). Its non-gap span is columns 0..35, centre pair 17-18.
        val l = fixture()
        val got = SeatMatcher.match(l, pref(2, together = true, centre = true))!!
        assertEquals(listOf("J", "J"), got.map { it.row })
        val cols = got.map { s -> l.rows.first { it.name == "J" }.seats.indexOf(s) }
        assertEquals(listOf(17, 18), cols)
    }

    @Test fun fixtureRowRangeAndCategory() {
        val l = fixture()
        // Range K..S is positions 10..18, so its middle row is O. But O's centre pair (19-20) is taken in this capture,
        // and K's is too; L, M, N, P, Q, R, S have a pair dead centre. Of those N and P are nearest O and tie -> N.
        val got = SeatMatcher.match(l, pref(2, together = true, rows = RowRange("K", "S"), centre = true))!!
        val n = l.rows.first { it.name == "N" }
        assertEquals(listOf("N", "N"), got.map { it.row })
        assertEquals(listOf(19, 20), got.map { n.seats.indexOf(it) })
        assertEquals("DIRECTOR CHOICE", l.categoryNames[l.rows.first { it.name == "J" }.category])
        assertEquals(setOf("J"), SeatMatcher.match(l, pref(2, together = true, category = "director"))!!.map { it.row }.toSet())
    }

    @Test fun fixtureRowZones() {
        val l = fixture()
        val zones = l.rows.associate { it.name to rowZone(l, it.name) }
        assertEquals("ABCDEF".map { RowZone.BACK }, "ABCDEF".map { zones[it.toString()] })
        assertEquals("GHIJKLM".map { RowZone.MIDDLE }, "GHIJKLM".map { zones[it.toString()] })
        assertEquals("NOPQRS".map { RowZone.FRONT }, "NOPQRS".map { zones[it.toString()] })
    }

    // ---- Row zones ----

    private fun zonesOf(n: Int): List<RowZone> {
        val l = SeatLayout(legend, (0 until n).map { row("R$it", "o") })
        return (0 until n).map { rowZone(l, "R$it") }
    }

    private fun zones(front: Int, middle: Int, back: Int) =
        List(back) { RowZone.BACK } + List(middle) { RowZone.MIDDLE } + List(front) { RowZone.FRONT }

    @Test fun rowZoneThirds() {
        // layout order runs away from the screen: the first rows are BACK, the last rows are FRONT
        assertEquals(zones(front = 6, middle = 7, back = 6), zonesOf(19))
        assertEquals(zones(front = 1, middle = 1, back = 1), zonesOf(3))
        assertEquals(zones(front = 1, middle = 0, back = 1), zonesOf(2))
        assertEquals(zones(front = 0, middle = 1, back = 0), zonesOf(1))
        assertEquals(zones(front = 2, middle = 2, back = 2), zonesOf(6))
        assertEquals(zones(front = 2, middle = 3, back = 2), zonesOf(7))
    }

    @Test fun rowZoneUnknownRowThrowsOrDefaults() {
        // defaults to MIDDLE: building an alert's zone text must never be what stops the alarm from ringing
        val l = SeatLayout(legend, listOf(row("A", "o"), row("B", "o"), row("C", "o")))
        assertEquals(RowZone.MIDDLE, rowZone(l, "Q"))
        assertEquals(RowZone.MIDDLE, rowZone(SeatLayout(legend, emptyList()), "A"))
    }

    // ---- Accessible seats ----

    private fun statusRow(name: String, vararg status: Char) = SeatRow(
        "1", name, "A", status.mapIndexed { i, st -> Seat(name, i + 1, i + 1, "A", st) },
    )

    private fun accessiblePref(include: Boolean) =
        SeatPreference(1, false, null, false, null, null, true, includeAccessible = include)

    @Test fun accessibleStatuses() {
        val seats = statusRow("A", '1', '2', '4', '7', '8').seats
        assertEquals(listOf(false, false, false, true, true), seats.map { it.accessible })
        assertEquals(listOf(true, false, true, true, true), seats.map { it.available })
    }

    @Test fun accessibleExcludedByDefault() {
        val l = layout(statusRow("A", '7', '8', '2'))
        assertNull(match(l, accessiblePref(false)))
    }

    @Test fun accessibleIncludedWhenAllowed() {
        val l = layout(statusRow("A", '7', '8', '2'))
        assertTrue(match(l, accessiblePref(true))!!.single() in listOf("A1", "A2"))
    }

    @Test fun rowZoneIgnoresSpacers() {
        val l = SeatLayoutCodec.parse(resource("seatlayout-PVHM-29308.decrypted.txt").trimEnd('\n', '\r'))
        assertEquals(15, l.rows.size)
        assertEquals(zones(front = 5, middle = 5, back = 5), l.rows.map { rowZone(l, it.name) })
    }

    // ---- Newly opened seats (a match must include one) ----

    private fun matchNew(l: SeatLayout, p: SeatPreference, vararg newlyOpened: String) = ids(SeatMatcher.match(l, p, newlyOpened.toSet()))

    @Test fun noNewlyOpenedSetLeavesTheChoiceAlone() {
        val l = layout(row("A", "ooooooooo"), row("B", "oxoxooxoo"))
        listOf(pref(2, together = true), pref(3), pref(1), pref(2, rows = RowRange("B", "B"))).forEach {
            assertEquals(match(l, it), ids(SeatMatcher.match(l, it, null)))
        }
    }

    @Test fun togetherChoiceAlreadyHoldingANewSeatIsKept() {
        val l = layout(row("A", "oooooooooo"))
        assertEquals(match(l, pref(2, together = true)), matchNew(l, pref(2, together = true), "A5"))
    }

    @Test fun togetherMatchMustContainANewSeat() {
        // all ten are free and the best pair is in the middle, but the seat that just opened is A1
        val l = layout(row("A", "oooooooooo"))
        assertEquals(listOf("A5", "A6"), match(l, pref(2, together = true)))
        assertEquals(listOf("A1", "A2"), matchNew(l, pref(2, together = true), "A1"))
    }

    @Test fun togetherPicksTheBestPairAmongThoseWithTheNewSeat() {
        val l = layout(row("A", "oooooooooooo"))
        assertEquals(listOf("A6", "A7"), matchNew(l, pref(2, together = true), "A6"))   // A5-A6 and A6-A7 both qualify: A6-A7 is more central
    }

    @Test fun togetherPairWithAnAlwaysFreeNeighbourCounts() {
        // G10 just opened, G11 was free all along and is the only way to make a pair
        val l = layout(row("G", "xxxxxxxxxoox"))
        assertEquals(listOf("G10", "G11"), matchNew(l, pref(2, together = true), "G10"))
    }

    @Test fun notTogetherSwapsTheNewSeatInForTheLeastPreferredOne() {
        val l = layout(row("A", "ooooo"))
        assertEquals(listOf("A2", "A3"), match(l, pref(2)))
        assertEquals("A3 stays, A5 takes the place of A2", listOf("A3", "A5"), matchNew(l, pref(2), "A5"))
        assertEquals(listOf("A2", "A3"), matchNew(l, pref(2), "A2"))   // already among the best two
    }

    @Test fun nothingMatchesWithoutAFreeNewSeat() {
        val l = layout(row("A", "ooxoo"))
        assertNull(matchNew(l, pref(2)))                    // an empty set: nothing opened
        assertNull(matchNew(l, pref(2), "A3", "Z9"))        // A3 is taken, Z9 is not in the layout
        assertNull(matchNew(l, pref(2, picked = setOf("A1", "A2")), "A5"))   // A5 is free but not one of the marked seats
    }

    @Test fun newSeatMustBeInsideTheChosenGroup() {
        val l = layout(row("A", "ooxoo"))
        assertEquals(listOf("A1", "A2"), match(l, pref(2, together = true)))
        assertEquals(listOf("A4", "A5"), matchNew(l, pref(2, together = true), "A4"))   // the group is the other pair, the one with A4
    }

    // ---- Eligible seats (booked or free) ----

    @Test fun eligibleIdsAreThePickedSeatsWhetherBookedOrFree() {
        val l = layout(row("A", "oxo.xo"), row("B", "oooooo"))
        assertEquals(setOf("A2", "A3"), SeatMatcher.eligibleIds(l, pref(1, picked = setOf("A2", "A3", "A9"))))
    }

    @Test fun eligibleIdsFollowTheFlagsWhenNothingIsPicked() {
        val l = layout(row("A", "oxo.xo"), row("B", "xxoo"))
        assertEquals(setOf("A1", "A2", "A3", "A4", "A5", "B1", "B2", "B3", "B4"), SeatMatcher.eligibleIds(l, pref(1)))
        assertEquals(setOf("B1", "B2", "B3", "B4"), SeatMatcher.eligibleIds(l, pref(1, rows = RowRange("B", "B"))))
    }

    @Test fun candidatesAreTheFreeEligibleSeats() {
        val l = layout(row("A", "oxo.xo"), row("B", "xxoo"))
        val p = pref(1)
        val free = SeatMatcher.candidates(l, p).map { it.id }.toSet()
        assertEquals(setOf("A1", "A3", "A5", "B3", "B4"), free)
        assertTrue(SeatMatcher.eligibleIds(l, p).containsAll(free))
    }

    @Test fun repeatedLettersResolveByUniqueNameInRowZoneAndRange() {
        val l = SeatLayoutCodec.parse(resource("seatlayout-BRKH-12864.decrypted.txt").trimEnd('\n', '\r'))
        val names = l.rows.map { it.name }
        val last = names.indexOf("First Class · A")
        assertTrue(last > names.indexOf("Maharaja Circle · A"))
        assertEquals(RowZone.FRONT, rowZone(l, "First Class · E"))
        assertEquals(RowZone.BACK, rowZone(l, "Box · A"))
        val got = SeatMatcher.match(l, pref(1, rows = RowRange("First Class · A", "First Class · A")))!!
        assertTrue(got.all { it.row == "First Class · A" })
    }

    @Test fun rowZoneOfSeatInMixedClassRowUsesTheHoldingRow() {
        val l = SeatLayoutCodec.parse(resource("seatlayout-CPHY-82466.decrypted.txt").trimEnd('\n', '\r'))
        val b7 = l.rows[0].seats.first { it.id == "Box B · A7" }
        assertEquals(RowZone.BACK, rowZone(l, b7))
        val last = l.rows.last().seats.first { !it.isGap }
        assertEquals(RowZone.FRONT, rowZone(l, last))
    }

    // ---- Rows given as letters at halls that restart the letters per class (final review 2 C2) ----

    private fun parsed(file: String) = SeatLayoutCodec.parse(resource(file).trimEnd('\n', '\r'))
    private fun everySeat(rows: RowRange) = SeatPreference(1, false, rows, false, null, null, true, includeAccessible = true)
    private fun seatsOf(l: SeatLayout, rows: List<SeatRow>) = rows.flatMap { it.seats }.filter { !it.isGap }.map { it.id }.toSet()
    private fun letterRows(l: SeatLayout, from: Char, to: Char) = l.rows.filter { r -> r.label.singleOrNull()?.let { it in from..to } == true }

    @Test fun letterRangeMeansThoseRowsOfEveryClassAtBrkh() {
        val l = parsed("seatlayout-BRKH-12864.decrypted.txt")
        val rows = letterRows(l, 'C', 'E')
        assertEquals(9, rows.size)   // C, D, E of Maharaja Circle, Dress Circle and First Class (Box has only A)
        assertEquals(setOf("Maharaja Circle", "Dress Circle", "First Class"), rows.map { it.name.substringBefore(" · ") }.toSet())
        val eligible = SeatMatcher.eligibleIds(l, everySeat(RowRange("C", "E")))
        assertEquals(278, eligible.size)
        assertEquals(seatsOf(l, rows), eligible)
        assertEquals(eligible, SeatMatcher.eligibleIds(l, everySeat(RowRange("E", "C"))))   // either order
    }

    @Test fun letterRangeMeansThoseRowsOfEveryClassAtSrca() {
        val l = parsed("seatlayout-SRCA-3045.decrypted.txt")
        val rows = letterRows(l, 'C', 'E')
        assertEquals(13, rows.size)   // two Box classes have C and D only; Balcony, Dress Circle and Second Class have C, D, E
        val eligible = SeatMatcher.eligibleIds(l, everySeat(RowRange("C", "E")))
        assertEquals(416, eligible.size)
        assertEquals(seatsOf(l, rows), eligible)
    }

    @Test fun oneBoundByNameAndOneByLetterResolvesAsLetters() {
        val l = parsed("seatlayout-BRKH-12864.decrypted.txt")
        // "B" is a letter of renamed rows ("Maharaja Circle · B" ...), "H" the plain name of a unique row
        val rows = letterRows(l, 'B', 'H')
        assertEquals(16, rows.size)
        val eligible = SeatMatcher.eligibleIds(l, everySeat(RowRange("B", "H")))
        assertEquals(491, eligible.size)
        assertEquals(seatsOf(l, rows), eligible)
    }

    @Test fun letterRangesAllowSeatsAtEveryRepeatedLetterHall() {
        for (file in listOf("BRKH-12864", "SRCA-3045", "SRMO-27809", "CPHY-82466")) {
            val l = parsed("seatlayout-$file.decrypted.txt")
            for ((from, to) in listOf("A" to "C", "C" to "E", "B" to "H")) {
                val expected = seatsOf(l, letterRows(l, from[0], to[0]))
                assertTrue("$file $from-$to has rows", expected.isNotEmpty())
                assertEquals("$file $from-$to", expected, SeatMatcher.eligibleIds(l, everySeat(RowRange(from, to))))
                assertTrue("$file $from-$to", expected.containsAll(SeatMatcher.candidates(l, everySeat(RowRange(from, to))).map { it.id }))
            }
        }
    }

    @Test fun letterRangeChoosesOnlyFromItsRows() {
        val l = parsed("seatlayout-BRKH-12864.decrypted.txt")
        val rows = letterRows(l, 'C', 'E').map { it.name }.toSet()
        val got = SeatMatcher.match(l, SeatPreference(2, true, RowRange("C", "E"), false, null, null, true))!!
        assertEquals(2, got.size)
        assertTrue(got.all { seat -> l.rows.first { it.name == seat.row }.name in rows })
    }

    @Test fun uniqueLetterHallsStayPositional() {
        val l = fixture()   // ALUC: every row letter is unique, so the letters are the row names
        val aluc = l.rows.map { it.name }
        assertEquals(aluc, l.rows.map { it.label })
        val c = aluc.indexOf("C"); val e = aluc.indexOf("E")
        val expected = seatsOf(l, l.rows.subList(minOf(c, e), maxOf(c, e) + 1))
        assertEquals(expected, SeatMatcher.eligibleIds(l, everySeat(RowRange("C", "E"))))
        assertEquals(expected, SeatMatcher.eligibleIds(l, everySeat(RowRange("E", "C"))))
    }

    @Test fun bothBoundsByNameStayPositionalAtRepeatedLetterHalls() {
        val l = parsed("seatlayout-BRKH-12864.decrypted.txt")
        val names = l.rows.map { it.name }
        val from = names.indexOf("Maharaja Circle · C"); val to = names.indexOf("Maharaja Circle · E")
        assertEquals(seatsOf(l, l.rows.subList(from, to + 1)), SeatMatcher.eligibleIds(l, everySeat(RowRange("Maharaja Circle · C", "Maharaja Circle · E"))))
    }

    @Test fun aBoundThatIsNeitherANameNorALetterOfAnyRowAllowsNothing() {
        val l = parsed("seatlayout-BRKH-12864.decrypted.txt")
        assertTrue(SeatMatcher.eligibleIds(l, everySeat(RowRange("C", "Z"))).isEmpty())
        assertTrue(SeatMatcher.eligibleIds(l, everySeat(RowRange("Z", "C"))).isEmpty())
        assertTrue(SeatMatcher.match(l, SeatPreference(1, false, RowRange("C", "Z"), false, null, null, true)) == null)
    }
}
