package app.seatcue.ui.create

import app.seatcue.core.bms.SeatLayoutCodec
import app.seatcue.core.match.SeatMatcher
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.SeatRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure functions behind drag, row tap and chips (design 5.4.1), on the three real BookMyShow layouts. */
class SeatSelectionTest {
    private fun layoutOf(file: String) =
        SeatLayoutCodec.parse(javaClass.getResource("/fixtures/$file")!!.readText().trimEnd('\n', '\r'))

    private val aluc get() = layoutOf("seatlayout-ALUC-8083.decrypted.txt")
    private val pvhm get() = layoutOf("seatlayout-PVHM-29308.decrypted.txt")
    private val igmh get() = layoutOf("seatlayout-IGMH-90587.decrypted.txt")

    private fun SeatLayout.seat(row: String, slot: Int) = rows.first { it.name == row }.seats.first { !it.isGap && it.slot == slot }
    private fun SeatLayout.seatsOf(vararg rowNames: String) = rows.filter { it.name in rowNames }.flatMap { it.seats }.filter { !it.isGap }

    // ---- drag rectangle ----

    @Test fun rectAcrossAisleMarksOnlySeats() {
        val l = aluc   // rows G and H: slots 1-10 | aisle 11-13 | 14-27 | aisle 28-29 | 30-40
        val a = l.seat("G", 8)    // left block
        val b = l.seat("H", 32)   // right block
        val ids = SeatSelection.rect(l, a, b)
        assertEquals(l.seatsOf("G", "H").filter { it.slot in 8..32 }.map { it.id }.toSet(), ids)
        assertEquals("2 rows x (slots 8-10, 14-27, 30-32)", 40, ids.size)
        assertTrue("no gap entry (id G0 / H0) is ever marked", ids.none { it == "G0" || it == "H0" })
        // seats on both sides of each aisle are in
        assertTrue("G26" in ids && "G25" in ids && "G12" in ids && "G11" in ids)   // slot 10, 14, 27, 30
        // the same block dragged the other way round, and bottom-left to top-right
        assertEquals(ids, SeatSelection.rect(l, b, a))
        assertEquals(ids, SeatSelection.rect(l, l.seat("H", 8), l.seat("G", 32)))
    }

    @Test fun rectOfOneSeatIsThatSeat() {
        val l = aluc
        val s = l.seat("G", 14)   // slots 11-13 are the aisle
        assertEquals(setOf(s.id), SeatSelection.rect(l, s, s))
    }

    @Test fun rectIncludesBookedSeats() {
        val l = aluc
        val booked = l.seatsOf("H", "J", "K").filter { !it.available }
        assertTrue(booked.isNotEmpty())
        val ids = SeatSelection.rect(l, l.seat("H", 1), l.seat("K", 40))
        assertTrue(booked.all { it.id in ids })
    }

    // ---- rows ----

    @Test fun rowIsEverySeatOfTheRowAndNoGap() {
        val l = aluc
        val i = l.rows.indexOfFirst { it.name == "G" }
        val ids = SeatSelection.row(l, i)
        assertEquals(l.seatsOf("G").map { it.id }.toSet(), ids)
        assertEquals(40 - 5, ids.size)
        assertTrue("G0" !in ids)
        assertEquals(emptySet<String>(), SeatSelection.row(l, -1))
        assertEquals(emptySet<String>(), SeatSelection.row(l, l.rows.size))
    }

    @Test fun rowAndRectAndPresetsIncludeBookedSeats() {
        val l = aluc
        val h = l.rows.indexOfFirst { it.name == "H" }
        val booked = l.rows[h].seats.filter { !it.isGap && !it.available }.map { it.id }
        assertTrue(booked.isNotEmpty())
        assertTrue(SeatSelection.row(l, h).containsAll(booked))
        assertTrue(SeatSelection.rect(l, l.seat("H", 1), l.seat("H", 40)).containsAll(booked))
        assertTrue(SeatSelection.presetRows(l, "G", "K", true).containsAll(booked))
        val everyBooked = l.rows.flatMap { it.seats }.filter { !it.isGap && !it.available }.map { it.id }
        assertTrue(SeatSelection.presetRows(l, l.rows.first().name, l.rows.last().name, true).containsAll(everyBooked))
    }

    // ---- wheelchair seats and the preset panels (owner, 5.4.1) ----

    /** Two rows, GOLD A (8 seats, 7 and 8 are wheelchair seats at columns 2 and 5) and PLATINUM B (4 seats, a wheelchair seat at column 3). */
    private fun chairHall(): SeatLayout {
        fun row(name: String, cat: String, vararg st: Char) = SeatRow(name, name, cat, st.mapIndexed { i, c -> Seat(name, i + 1, i + 1, cat, c) })
        return SeatLayout(mapOf("A" to "GOLD", "B" to "PLATINUM"), listOf(row("A", "A", '1', '1', '7', '1', '1', '8', '1', '1'), row("B", "B", '1', '1', '7', '1')))
    }

    @Test fun presetsSkipAccessibleUnlessToggled() {
        val l = chairHall()
        val chairs = setOf("A3", "A6", "B3")
        val every = l.rows.flatMap { it.seats }.map { it.id }.toSet()
        // Rows, Category and Centre build the marked set; the toggle decides whether wheelchair seats are in it
        assertEquals(every, SeatSelection.presetRows(l, "A", "B", true))
        assertEquals(every - chairs, SeatSelection.presetRows(l, "A", "B", false))
        assertEquals(l.rows[0].seats.map { it.id }.toSet(), SeatSelection.presetCategory(l, "GOLD", true))
        assertEquals(setOf("A1", "A2", "A4", "A5", "A7", "A8"), SeatSelection.presetCategory(l, "GOLD", false))
        assertEquals(setOf("B1", "B2", "B4"), SeatSelection.presetCategory(l, "PLATINUM", false))
        assertTrue(chairs.intersect(SeatSelection.presetCentre(l, true)).isNotEmpty())
        assertTrue(chairs.intersect(SeatSelection.presetCentre(l, false)).isEmpty())
        assertEquals(SeatSelection.presetCentre(l, false) + chairs.intersect(SeatSelection.presetCentre(l, true)), SeatSelection.presetCentre(l, true))
        assertEquals(SeatSelection.presetRows(l, "A", "B", false), SeatSelection.area(l, SeatPreset.Rows("A", "B"), false))
        // a drag or a row tap is the user's own choice: it takes the wheelchair seats whatever the toggle says
        assertTrue(chairs.all { it in SeatSelection.row(l, 0) + SeatSelection.row(l, 1) })
        assertTrue("A3" in SeatSelection.rect(l, l.rows[0].seats[0], l.rows[0].seats[3]))
    }

    @Test fun categoryShowsSeatCountInHallOrder() {
        val a = SeatSelection.categoryChips(aluc, includeAccessible = true)
        assertEquals(listOf("PLATINUM" to 22, "GOLD" to 594, "DIRECTOR CHOICE" to 31), a.map { it.name to it.seats })
        assertEquals("a count is what tapping the chip marks", a.map { it.seats }, a.map { SeatSelection.presetCategory(aluc, it.name, true).size })
        // the hall's order is the order its rows come in, not the legend's: here the legend lists SILVER first but the first row is GOLD
        val l = SeatLayout(mapOf("A" to "SILVER", "B" to "GOLD"), listOf(row2("A", "B"), row2("B", "A"), row2("C", "B")))
        assertEquals(listOf("GOLD" to 2, "SILVER" to 1), SeatSelection.categoryChips(l, true).map { it.name to it.seats })
        // and the count follows the wheelchair toggle, like the preset it stands for
        val chairs = chairHall()
        assertEquals(listOf("GOLD" to 8, "PLATINUM" to 4), SeatSelection.categoryChips(chairs, true).map { it.name to it.seats })
        assertEquals(listOf("GOLD" to 6, "PLATINUM" to 3), SeatSelection.categoryChips(chairs, false).map { it.name to it.seats })
    }

    @Test fun categoryChipsSkipCategoriesWithoutSeatsAndDashes() {
        val l = SeatLayout(mapOf("A" to "-", "B" to "GOLD", "C" to "EMPTY"), listOf(row2("A", "A"), row2("B", "B")))
        assertEquals(listOf("GOLD"), SeatSelection.categoryChips(l, true).map { it.name })
    }

    @Test fun categoryWithOnlyWheelchairSeatsIsHiddenWhileTheOptionIsOff() {
        fun row(name: String, cat: String, vararg st: Char) = SeatRow(name, name, cat, st.mapIndexed { i, c -> Seat(name, i + 1, i + 1, cat, c) })
        val l = SeatLayout(mapOf("A" to "GOLD", "B" to "WHEELCHAIR BAYS"), listOf(row("A", "A", '1', '1', '2'), row("B", "B", '7', '8')))
        assertEquals(listOf("GOLD" to 3), SeatSelection.categoryChips(l, includeAccessible = false).map { it.name to it.seats })
        assertEquals(listOf("GOLD" to 3, "WHEELCHAIR BAYS" to 2), SeatSelection.categoryChips(l, includeAccessible = true).map { it.name to it.seats })
    }

    @Test fun rowLettersAreTheHallsOwn() {
        assertEquals(('A'..'S').toList(), SeatSelection.rowLetters(aluc))
        assertEquals("PVR has no I and no O", "QPNMLKJHGFEDCBA".toList().sorted(), SeatSelection.rowLetters(pvhm))
        assertEquals(('A'..'Z').toList(), SeatSelection.rowLetters(null))
        val multi = SeatLayout(emptyMap(), listOf(row2("A", "A"), row2("AA", "A"), row2("B", "A")))
        assertEquals("only single-letter rows can be picked with the slider", listOf('A', 'B'), SeatSelection.rowLetters(multi))
    }

    // ---- labels ----

    @Test fun rowLetterIsRowName() {
        val l = pvhm   // row codes equal names here; in ALUC the codes are numbers (checked below)
        assertTrue("the fixture has spacer rows", l.rows.any { it.spacerBefore })
        val labels = SeatSelection.rowLabels(l)
        assertEquals(l.rows.size, labels.size)
        l.rows.forEachIndexed { i, row ->
            assertEquals(labels[i], row.seats.first { !it.isGap }.id.takeWhile { c -> !c.isDigit() })   // the letter in its seat ids
            assertTrue("a letter, never a number: ${labels[i]}", labels[i].all { it.isLetter() })
        }
        assertEquals("Q", labels.first()); assertEquals("A", labels.last())
        val a = aluc
        assertTrue("ALUC row codes are numbers", a.rows.any { it.code.all { c -> c.isDigit() } })
        assertEquals(a.rows.map { it.name }, SeatSelection.rowLabels(a))
    }

    @Test fun spacerRowsProduceNoLabel() {
        fun row(name: String, vararg n: Int) = SeatRow(name, name, "A", n.mapIndexed { i, number -> Seat(name, i + 1, number, "A", '1') })
        val spacer = SeatRow("", "", "A", List(3) { Seat("", it + 1, 0, "A", '0') })
        val l = SeatLayout(emptyMap(), listOf(row("B", 1, 2), spacer, row("A", 1, 2)))
        assertNull(SeatSelection.rowLabel(spacer))
        assertEquals(listOf("B", "A"), SeatSelection.rowLabels(l))
    }

    @Test fun noDashLabels() {
        val l = igmh
        assertTrue("the fixture has spacer rows", l.rows.any { it.spacerBefore })
        val everything = SeatSelection.rowLabels(l) + SeatSelection.chips(l).map(SeatSelection::label)
        assertTrue(everything.isNotEmpty())
        assertTrue("no label or chip is '-' or empty: $everything", everything.none { it == "-" || it.isBlank() })
        val dashRow = SeatRow("-", "-", "A", listOf(Seat("-", 1, 0, "A", '0')))
        assertNull(SeatSelection.rowLabel(dashRow))
        val dashCategory = SeatLayout(mapOf("A" to "-", "B" to "GOLD"), listOf(row2("A", "A"), row2("B", "B")))
        assertEquals(listOf("GOLD"), SeatSelection.chips(dashCategory).filterIsInstance<SeatPreset.Category>().map { it.name })
    }

    private fun row2(name: String, category: String) = SeatRow(name, name, category, listOf(Seat(name, 1, 1, category, '1')))

    // ---- presets ----

    @Test fun presetsCoverWholeArea() {
        val l = aluc
        val rows = SeatSelection.presetRows(l, "G", "K", true)
        val inRange = l.seatsOf("G", "H", "I", "J", "K")
        assertEquals(inRange.map { it.id }.toSet(), rows)
        val booked = inRange.filter { !it.available }
        assertTrue("G-K has booked seats", booked.isNotEmpty())
        assertTrue("booked seats are in the area", booked.all { it.id in rows })
        assertTrue("no gap entry", rows.none { it.endsWith("0") && it.length == 2 })
        assertEquals("either order, resolved by layout position", rows, SeatSelection.presetRows(l, "K", "G", true))
        assertEquals("a row that is not in the layout leaves nothing", emptySet<String>(), SeatSelection.presetRows(l, "G", "ZZ", true))
    }

    @Test fun categoryPresetIsExactlyThatCategoryEvenWhenBooked() {
        val l = aluc
        val platinum = SeatSelection.presetCategory(l, "PLATINUM", true)
        assertEquals(l.seatsOf("A").map { it.id }.toSet(), platinum)
        val gold = SeatSelection.presetCategory(l, "GOLD", true)   // two legend letters (B and D) share the name
        assertEquals(l.rows.flatMap { it.seats }.filter { !it.isGap && l.categoryNames[it.category] == "GOLD" }.map { it.id }.toSet(), gold)
        assertEquals(emptySet<String>(), SeatSelection.presetCategory(l, "NO SUCH CATEGORY", true))
    }

    @Test fun centreIsTheMatchersCentreAreaIncludingBookedSeats() {
        // 8 seats, the 4th booked: the matcher's middle half of an 8-wide row is offsets 2..5.
        val seats = List(8) { i -> Seat("A", i + 1, i + 1, "A", if (i == 3) '2' else '1') }
        val l = SeatLayout(mapOf("A" to "GOLD"), listOf(SeatRow("A", "A", "A", seats)))
        assertEquals(setOf("A3", "A4", "A5", "A6"), SeatSelection.presetCentre(l, true))
        // the matcher agrees on every free seat of the area (it never offers a taken one)
        val free = SeatMatcher.candidates(l, SeatPreference(1, false, null, true, null, null, true)).map { it.id }.toSet()
        assertEquals(setOf("A3", "A5", "A6"), free)
        assertTrue(free.all { it in SeatSelection.presetCentre(l, true) })
    }

    @Test fun centreSkipsAislesOnTheRealLayouts() {
        for (l in listOf(aluc, pvhm, igmh)) {
            val centre = SeatSelection.presetCentre(l, true)
            assertTrue(centre.isNotEmpty())
            val all = l.rows.flatMap { it.seats }.filter { !it.isGap }.map { it.id }.toSet()
            assertTrue("only real seats", centre.all { it in all })
            assertTrue("a block, not everything", centre.size < all.size)
        }
    }

    @Test fun categoryChipsReadInDisplayCase() {
        fun label(name: String) = SeatSelection.label(SeatPreset.Category(name))
        assertEquals("Platinum", label("PLATINUM")); assertEquals("Gold", label("GOLD")); assertEquals("Director Choice", label("DIRECTOR CHOICE"))
        assertEquals("Recliner", label("Recliner"))                    // the mock's own spelling is left alone
        assertEquals("Non-Recliner", label("NON-RECLINER"))            // each word of a hyphenated name
        assertEquals("CC", label("CC")); assertEquals("RE", label("RE")); assertEquals("VIP", label("VIP"))   // short codes and acronyms stay
        assertEquals("IMAX Lounge", label("IMAX LOUNGE"))              // a known format acronym keeps its form
        val chips = SeatSelection.chips(aluc).filterIsInstance<SeatPreset.Category>()
        assertEquals(listOf("Platinum", "Gold", "Director Choice"), chips.map { SeatSelection.label(it) })
        assertEquals("matching and presets use the raw category", listOf("PLATINUM", "GOLD", "DIRECTOR CHOICE"), chips.map { it.name })
        assertEquals(SeatSelection.presetCategory(aluc, "PLATINUM", true), SeatSelection.area(aluc, chips.first(), true))
    }

    @Test fun chipsListCentreRowsCategoriesAndAnySeat() {
        val chips = SeatSelection.chips(aluc)
        assertEquals(SeatPreset.Centre, chips.first())
        assertEquals(SeatPreset.AnySeat, chips.last())
        assertEquals(listOf("PLATINUM", "GOLD", "DIRECTOR CHOICE"), chips.filterIsInstance<SeatPreset.Category>().map { it.name })
        assertEquals("Any seat", SeatSelection.label(SeatPreset.AnySeat))
        assertEquals("Rows G–K", SeatSelection.label(SeatPreset.Rows("G", "K")))
        assertEquals("Row G", SeatSelection.label(SeatPreset.Rows("G", "G")))
        assertEquals("Centre", SeatSelection.label(SeatPreset.Centre))
        assertTrue(chips.filterIsInstance<SeatPreset.Rows>().size == 1)
        assertFalse(SeatSelection.chips(null).any { it is SeatPreset.Category })
    }

    // ---- can the marked seats ever sit together (final review minor 9) ----

    /** One row per entry: `o` seat, `x` seat, `_` aisle; seats are numbered from 1 in each row. */
    private fun rows(vararg patterns: Pair<String, String>) = SeatLayout(emptyMap(), patterns.map { (name, p) ->
        var n = 0
        SeatRow(name, name, "A", p.mapIndexed { i, c -> if (c == '_') Seat(name, i + 1, 0, "A", '0') else Seat(name, i + 1, ++n, "A", if (c == 'o') '1' else '2') })
    })

    @Test fun marksInOneRowNextToEachOtherCanSitTogether() {
        val l = rows("A" to "oooo")
        assertTrue(SeatSelection.canSitTogether(l, setOf("A2", "A3"), 2))
        assertTrue(SeatSelection.canSitTogether(l, setOf("A1", "A2", "A3", "A4"), 3))
    }

    @Test fun marksInDifferentRowsNeverSitTogether() {
        val l = rows("G" to "oooooooooo", "H" to "oooooooooo")
        assertFalse(SeatSelection.canSitTogether(l, setOf("G10", "H10"), 2))
        assertFalse("two rows of two are still no group of three", SeatSelection.canSitTogether(l, setOf("G1", "G2", "H1", "H2"), 3))
        assertTrue(SeatSelection.canSitTogether(l, setOf("G1", "G2", "H1", "H2"), 2))
    }

    @Test fun anAisleOrAnUnmarkedSeatBetweenBreaksTheGroup() {
        val l = rows("A" to "oo_oo", "B" to "ooxo")
        assertFalse("the aisle", SeatSelection.canSitTogether(l, setOf("A2", "A3"), 2))
        assertFalse("B3 is not marked", SeatSelection.canSitTogether(l, setOf("B2", "B4"), 2))
        assertTrue("a booked seat that is marked counts: it may be released", SeatSelection.canSitTogether(l, setOf("B2", "B3", "B4"), 3))
    }

    @Test fun oneSeatAlwaysSitsAlone() {
        assertTrue(SeatSelection.canSitTogether(rows("G" to "ooo", "H" to "ooo"), setOf("G1", "H3"), 1))
        assertFalse("nothing marked, nothing to sit", SeatSelection.canSitTogether(rows("G" to "ooo"), emptySet(), 1))
    }

    // ---- halls whose row letters repeat per class / whose own slot digits are unreliable ----

    @Test fun sreeRamuluDragSelectsDrawnColumns() {
        val l = layoutOf("seatlayout-SRMO-27809.decrypted.txt")
        val b = l.rows.first { it.label == "B" }
        val c = l.rows.first { it.label == "C" }
        val a = b.seats[11]; val z = c.seats[11]
        assertEquals(12, a.slot)
        assertEquals(setOf("Balcony · B11", "Balcony · C11"), SeatSelection.rect(l, a, z))
        assertEquals(setOf(a.id, z.id), SeatSelection.rect(l, z, a))
    }

    @Test fun rowRangeAndZoneResolveSecondAreaByUniqueName() {
        val l = layoutOf("seatlayout-BRKH-12864.decrypted.txt")
        val second = l.rows.first { it.name == "Maharaja Circle · A" }
        val dress = l.rows.first { it.name == "Dress Circle · A" }
        assertEquals("A", SeatSelection.rowLabel(dress))
        assertEquals(l.rows.indexOf(dress), l.rows.indexOfFirst { it.name == dress.name })
        val ids = SeatSelection.rect(l, dress.seats.first { !it.isGap }, dress.seats.last { !it.isGap })
        assertTrue(ids.isNotEmpty() && ids.all { it.startsWith("Dress Circle · A") })
        assertEquals(setOf(second.seats.first { !it.isGap }.id), SeatSelection.rect(l, second.seats.first { !it.isGap }, second.seats.first { !it.isGap }))
        val range = SeatSelection.presetRows(l, dress.name, dress.name, includeAccessible = true)
        assertEquals(dress.seats.filter { !it.isGap }.map { it.id }.toSet(), range)
    }

    @Test fun dragAcrossMixedCategoryRowsSelectsTheirBoxBSeats() {
        val l = layoutOf("seatlayout-CPHY-82466.decrypted.txt")
        val r1 = l.rows[0]; val r2 = l.rows[1]
        val a = r1.seats.first { !it.isGap && it.category == "B" }
        val z = r2.seats.last { !it.isGap && it.category == "B" }
        val expected = (r1.seats + r2.seats).filter { !it.isGap && it.slot in minOf(a.slot, z.slot)..maxOf(a.slot, z.slot) }.map { it.id }.toSet()
        val got = SeatSelection.rect(l, a, z)
        assertEquals(expected, got)
        assertTrue("Box B · A7" in got)
    }
}
