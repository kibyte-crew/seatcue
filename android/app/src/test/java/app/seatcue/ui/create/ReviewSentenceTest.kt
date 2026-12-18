package app.seatcue.ui.create

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.RowRange
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSentenceTest {
    private val names = mapOf("A" to "ALLU Cinemas: Kokapet", "B" to "PVR Nexus Mall")

    private fun spec(
        seats: SeatPreference = SeatPreference(2, true, null, true, null, null, true),
        format: String? = "Dolby Cinema", languages: Set<String> = setOf("Telugu"),
        windows: List<TimeWindow> = listOf(TimeChips.EVENING),
        venues: List<String> = listOf("A", "B"), dates: List<String> = listOf("20251213", "20251214"),
    ) = AlertSpec(
        "hyderabad", "HYD", "Monsoon Static", "Monsoon Static", null, format, languages, venues, dates, windows, null, seats,
    )

    @Test fun sentenceExample() = assertEquals(
        "Alert me when 2 seats together in the centre open for Monsoon Static in Dolby Cinema (Telugu) at ALLU Kokapet or PVR Nexus Mall, Sat 13–Sun 14 Dec in the evening.",
        ReviewSentence.build(spec(), names),
    )

    @Test fun reviewUsesShortVenueLabel() {
        // The mock says "ALLU Kokapet", not the chain's full name; a name without a colon is kept, and an unknown venue code stays as it is.
        val one = ReviewSentence.build(spec(venues = listOf("A")), names)
        assertTrue(one, one.contains(" at ALLU Kokapet, "))
        assertFalse(one, one.contains("Cinemas:"))
        assertTrue(ReviewSentence.build(spec(venues = listOf("B", "X9")), names).contains(" at PVR Nexus Mall or X9, "))
        val a = ReviewSentence.annotated(spec(venues = listOf("A")), names, Color.Red)
        assertTrue(a.getStringAnnotations(ReviewSentence.CHOICE, 0, a.length).any { a.text.substring(it.start, it.end) == "ALLU Kokapet" })
    }

    @Test fun reviewHighlightsChoices() {
        val a = ReviewSentence.annotated(spec(), names, Color.Red)
        assertEquals(ReviewSentence.build(spec(), names), a.text)
        val tagged = a.getStringAnnotations(ReviewSentence.CHOICE, 0, a.length).map { a.text.substring(it.start, it.end) }
        assertEquals(
            listOf("2 seats together", "centre", "Monsoon Static", "Dolby Cinema (Telugu)", "ALLU Kokapet", "PVR Nexus Mall", "Sat 13–Sun 14 Dec in the evening"),
            tagged,
        )
        val coloured = a.spanStyles.filter { it.item.color == Color.Red }.map { a.text.substring(it.start, it.end) }
        assertEquals(tagged, coloured)
        assertTrue(a.spanStyles.all { it.item.fontStyle == null })   // accent colour only: not italic, same weight
    }

    @Test fun sentenceFormatOnly() = assertEquals(
        "Tell me when Monsoon Static is listed in Dolby Cinema at ALLU Kokapet or PVR Nexus Mall, Sat 13–Sun 14 Dec after 6 PM.",
        ReviewSentence.build(
            spec(SeatPreference(2, true, null, true, null, null, false), languages = emptySet(), windows = listOf(TimeWindow(LocalTime.of(18, 0), null))),
            names,
        ),
    )

    @Test fun windowPhrases() {
        fun phrase(vararg w: TimeWindow) = windowPhrase(w.toList())
        assertNull(phrase())
        assertEquals("in the morning", phrase(TimeChips.MORNING))
        assertEquals("in the afternoon", phrase(TimeChips.AFTERNOON))
        assertEquals("in the evening", phrase(TimeChips.EVENING))
        assertEquals("at night", phrase(TimeChips.NIGHT))
        assertEquals("in the morning or evening", phrase(TimeChips.MORNING, TimeChips.EVENING))
        assertEquals("between 6:30 PM and 9 PM", phrase(TimeWindow(LocalTime.of(18, 30), LocalTime.of(21, 0))))
        assertEquals("before 11 AM", phrase(TimeWindow(null, LocalTime.of(11, 0))))
    }

    @Test fun dateRanges() {
        assertEquals("Sat 13 Dec", datesPhrase(listOf("20251213")))
        assertEquals("Sat 13–Sun 14 Dec", datesPhrase(listOf("20251214", "20251213")))
        assertEquals("Sat 13 Dec, Mon 15–Tue 16 Dec", datesPhrase(listOf("20251213", "20251215", "20251216")))
        assertEquals("Sun 30 Nov–Mon 1 Dec", datesPhrase(listOf("20251130", "20251201")))
    }

    @Test fun seatPhrases() {
        fun s(p: SeatPreference) = ReviewSentence.build(spec(p, format = null, languages = emptySet(), windows = emptyList(), dates = listOf("20251213")), names)
        assertEquals(
            "Alert me when 1 seat in rows F–H open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.",
            s(SeatPreference(1, false, RowRange("F", "H"), false, null, null, true)),
        )
        assertEquals(
            "Alert me when 4 seats in Recliner open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.",
            s(SeatPreference(4, false, null, false, "Recliner", null, true)),
        )
        assertEquals(
            "Alert me when seats G10, G11 open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.",
            s(SeatPreference(2, true, null, false, null, setOf("G10", "G11"), true)),
        )
    }

    private fun ids(prefix: String, n: Int) = (1..n).map { "$prefix$it" }.toSet()
    private fun marked(count: Int, picked: Set<String>, together: Boolean) =
        ReviewSentence.build(spec(SeatPreference(count, together, null, false, null, picked, true), format = null, languages = emptySet(), windows = emptyList(), dates = listOf("20251213")), names)

    @Test fun reviewMarkedAreaWording() {
        val s = marked(2, ids("G", 14), together = true)
        assertTrue(s, s.contains("any 2 of 14 marked seats, together"))
        assertEquals("Alert me when any 2 of 14 marked seats, together, open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.", s)
        assertEquals("Alert me when any 3 of 20 marked seats open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.", marked(3, ids("H", 20), together = false))
        assertTrue("one seat needed: nothing to be together", marked(1, ids("H", 20), together = true).contains("any 1 of 20 marked seats open for"))
        val a = ReviewSentence.annotated(spec(SeatPreference(2, true, null, false, null, ids("G", 14), true)), names, Color.Red)
        assertTrue("the seat words are one highlighted choice", a.getStringAnnotations(ReviewSentence.CHOICE, 0, a.length).any { a.text.substring(it.start, it.end) == "any 2 of 14 marked seats, together" })
    }

    @Test fun reviewExactSeatsWording() {
        val s = marked(2, setOf("G10", "G11"), together = true)
        assertTrue(s, s.contains("G10, G11"))
        assertEquals("Alert me when seats G10, G11 open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.", s)
        assertFalse("every marked seat is needed: no 'any N of M'", s.contains("marked"))
        assertEquals("Alert me when seat G10 open for Monsoon Static at ALLU Kokapet or PVR Nexus Mall, Sat 13 Dec.", marked(1, setOf("G10"), together = false))
        assertTrue("seats sort by row then number", marked(3, setOf("G10", "G9", "A2"), together = false).contains("seats A2, G9, G10"))
    }

    @Test fun reviewShowsTheCategoryInDisplayCase() {
        fun s(c: String) = ReviewSentence.build(spec(SeatPreference(2, false, null, false, c, null, true), format = null, languages = emptySet(), windows = emptyList(), dates = listOf("20251213")), names)
        assertTrue(s("PLATINUM"), s("PLATINUM").contains("2 seats in Platinum open for"))
        assertTrue(s("DIRECTOR CHOICE").contains("in Director Choice open for"))
        assertTrue(s("Recliner").contains("in Recliner open for"))
        assertTrue(s("RE").contains("in RE open for"))
    }

    @Test fun dateLabels() {
        val release = LocalDate.of(2025, 12, 12)   // a Friday
        assertEquals("Premiere", dateLabel(LocalDate.of(2025, 12, 11), release))
        assertEquals("Opening day", dateLabel(release, release))
        assertEquals("Weekend", dateLabel(LocalDate.of(2025, 12, 13), release))
        assertEquals("Weekend", dateLabel(LocalDate.of(2025, 12, 14), release))
        assertNull(dateLabel(LocalDate.of(2025, 12, 15), release))
        assertNull(dateLabel(LocalDate.of(2025, 12, 13), null))
        assertEquals("Opening day", dateLabel(LocalDate.of(2025, 12, 13), LocalDate.of(2025, 12, 13)))   // a Saturday release: opening day wins
    }

    @Test fun monoReviewPlainWordsMuted() {
        val muted = Color(0xFF999999); val text = Color(0xFFEEEEEE)
        val a = ReviewSentence.annotated(spec(), names, text, plain = muted)
        val picked = a.getStringAnnotations(ReviewSentence.CHOICE, 0, a.length).map { it.start until it.end }
        assertTrue(picked.isNotEmpty())
        for (i in a.text.indices) {
            val isPicked = picked.any { i in it }
            val colours = a.spanStyles.filter { i >= it.start && i < it.end }.mapNotNull { it.item.color.takeIf { c -> c != Color.Unspecified } }
            assertEquals("char $i '${a.text[i]}'", if (isPicked) text else muted, colours.last())
        }
    }
}
