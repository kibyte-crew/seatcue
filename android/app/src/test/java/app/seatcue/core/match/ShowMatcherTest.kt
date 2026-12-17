package app.seatcue.core.match

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

class ShowMatcherTest {
    private fun show(title: String = "Avengers: Doomsday", attrs: String = "DOLBY  CINEMA", lang: String = "Telugu",
                     h: Int = 20, m: Int = 0) =
        Show("ALUC", "V", "20261216", "1", "ET1", title, "2D", lang, attrs, "S1", LocalDateTime.of(2026, 12, 16, h, m))

    private fun spec(movie: String = "avengers doomsday", format: String? = null, languages: Set<String> = emptySet(),
                     windows: List<TimeWindow> = emptyList()) =
        AlertSpec("hyderabad", "HYD", movie, movie, null, format, languages, listOf("ALUC"), listOf("20261216"), windows, null,
            SeatPreference(2, true, null, false, null, null, false))

    @Test fun titleMatchIgnoresPunctuation() {
        assertEquals("avengers doomsday", ShowMatcher.normalizeTitle("Avengers: Doomsday"))
        assertTrue(ShowMatcher.matches(show(), spec()))
        assertFalse(ShowMatcher.matches(show(title = "Other"), spec()))
    }

    @Test fun formatMatchCollapsesWhitespace() {
        assertTrue(ShowMatcher.matches(show(), spec(format = "dolby cinema")))
        assertFalse(ShowMatcher.matches(show(attrs = "IMAX"), spec(format = "dolby cinema")))
    }

    @Test fun oldAlertWithRawFormatStillMatches() {
        val s = Show("ACPM", "V", "20261216", "1", "ET1", "Avengers: Doomsday", "2D", "Telugu", "AIR COOLED", "3:CHANDRAKALA", LocalDateTime.of(2026, 12, 16, 20, 0))
        assertTrue(ShowMatcher.matches(s, spec(format = "AIR COOLED")))
        assertTrue("saved before the screen name was stripped", ShowMatcher.matches(s, spec(format = "CHANDRAKALA AIR COOLED")))
        assertFalse(ShowMatcher.matches(s, spec(format = "LALITHA AIR COOLED")))
    }

    @Test fun languageFilterExcludesOthers() {
        val s = spec(languages = setOf("Telugu"))
        assertFalse(ShowMatcher.matches(show(lang = "Hindi"), s))
        assertTrue(ShowMatcher.matches(show(lang = "telugu"), s))
    }

    @Test fun anyLanguageMatchesAll() {
        assertTrue(ShowMatcher.matches(show(lang = "Hindi"), spec()))
        assertTrue(ShowMatcher.matches(show(lang = "Telugu"), spec()))
    }

    @Test fun timeWindowAfter6pm() {
        val s = spec(windows = listOf(TimeWindow(LocalTime.of(18, 0), null)))
        assertTrue(ShowMatcher.matches(show(h = 18, m = 0), s))
        assertFalse(ShowMatcher.matches(show(h = 17, m = 59), s))
        val upTo = spec(windows = listOf(TimeWindow(null, LocalTime.of(18, 0))))
        assertFalse(ShowMatcher.matches(show(h = 18, m = 0), upTo))
        assertTrue(ShowMatcher.matches(show(h = 17, m = 59), upTo))
    }

    @Test fun noWindowsMatchesAll() {
        assertTrue(ShowMatcher.matches(show(h = 3), spec(windows = emptyList())))
    }

    @Test fun eveningChip() {
        val s = spec(windows = listOf(TimeChips.EVENING))
        assertTrue(ShowMatcher.matches(show(h = 16, m = 0), s))
        assertFalse(ShowMatcher.matches(show(h = 20, m = 0), s))
    }

    @Test fun nightChipIncludes2330() {
        assertTrue(ShowMatcher.matches(show(h = 23, m = 30), spec(windows = listOf(TimeChips.NIGHT))))
    }

    @Test fun morningOrNight() {
        val s = spec(windows = listOf(TimeChips.MORNING, TimeChips.NIGHT))
        assertTrue(ShowMatcher.matches(show(h = 9), s))
        assertFalse(ShowMatcher.matches(show(h = 14), s))
        assertTrue(ShowMatcher.matches(show(h = 21), s))
    }

    @Test fun formatMatchesEditionToo() {
        val sh = show(attrs = "LASER 4K ATMOS").copy(edition = "DOLBY CINEMA 2D")
        assertTrue(ShowMatcher.matches(sh, spec(format = "dolby cinema")))
    }
}
