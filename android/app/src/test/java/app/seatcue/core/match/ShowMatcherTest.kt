package app.seatcue.core.match

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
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
                     window: TimeWindow = TimeWindow(null, null)) =
        AlertSpec("hyderabad", "HYD", movie, null, format, languages, listOf("ALUC"), listOf("20261216"), window, null,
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
        val s = spec(window = TimeWindow(LocalTime.of(18, 0), null))
        assertTrue(ShowMatcher.matches(show(h = 18, m = 0), s))
        assertFalse(ShowMatcher.matches(show(h = 17, m = 59), s))
        val upTo = spec(window = TimeWindow(null, LocalTime.of(18, 0)))
        assertFalse(ShowMatcher.matches(show(h = 18, m = 0), upTo))
        assertTrue(ShowMatcher.matches(show(h = 17, m = 59), upTo))
    }
}
