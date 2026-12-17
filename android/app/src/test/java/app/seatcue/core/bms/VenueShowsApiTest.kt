package app.seatcue.core.bms

import app.seatcue.core.model.FatalBmsException
import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class VenueShowsApiTest {
    private fun fixture() = javaClass.getResource("/fixtures/byvenue-ALUC-20261216.json")!!.readText()

    @Test fun parsesCapturedByvenueFixture() {
        val day = VenueShowsParser.parse(fixture(), "ALUC", "20261216")
        assertEquals("ALUC", day.venueCode)
        assertEquals("ALLU Cinemas: Kokapet", day.venueName)
        assertEquals("20261216", day.date)
        assertTrue(day.shows.isNotEmpty())
        assertEquals(0, day.skippedMalformed)
        for (s in day.shows) {
            listOf(s.sessionId, s.eventCode, s.title, s.edition, s.language, s.attributes, s.screen, s.venueName)
                .forEach { assertTrue(it.isNotEmpty()) }
            assertEquals("ALUC", s.venueCode); assertEquals("20261216", s.date)
        }
        val first = day.shows.first { it.sessionId == "8083" }
        assertEquals("ET00526528", first.eventCode)
        assertEquals("Idupu Kayitham", first.title)
        assertEquals("2D", first.edition)
        assertEquals("Telugu", first.language)
        assertEquals("DOLBY CINEMA", first.attributes)
        assertEquals("SCREEN 1", first.screen)
        assertEquals(LocalDateTime.of(2026, 12, 16, 11, 0), first.startsAt)
    }

    @Test fun screenNameStrippedFromFormat() {
        assertEquals("AIR COOLED", stripScreenName("CHANDRAKALA AIR COOLED", "3:CHANDRAKALA"))
        assertEquals("AIR CONDITIONED", stripScreenName("LALITHA AIR CONDITIONED", "4:LALITHA"))
        assertEquals("AIR CONDITIONED", stripScreenName("SHASHIKALA AIR CONDITIONED", "2:SHASHIKALA"))
        assertEquals("DOLBY ATMOS BARCO LASER", stripScreenName("LAXMIKALA DOLBY ATMOS BARCO LASER", "1:LAXMIKALA"))
        assertEquals("AIR COOLED", stripScreenName("chandrakala AIR COOLED", "3:CHANDRAKALA"))
    }

    @Test fun formatWithoutScreenPrefixUnchanged() {
        assertEquals("DOLBY CINEMA", stripScreenName("DOLBY CINEMA", "SCREEN 1"))
        assertEquals("DOLBY CINEMA", stripScreenName("DOLBY CINEMA", ""))
    }

    @Test fun prefixMustBeWholeWord() {
        assertEquals("LAXMIKALA DOLBY", stripScreenName("LAXMIKALA DOLBY", "LAXMI"))
    }

    @Test fun nearestDateIsIgnored() {
        val edited = fixture().replaceFirst("\"Date\":\"20261216\"", "\"Date\":\"20261217\"")
        val day = VenueShowsParser.parse(edited, "ALUC", "20261216")
        assertTrue(day.shows.isEmpty())
    }

    @Test fun emptyShowDetailsIsNoShows() {
        val day = VenueShowsParser.parse("""{"ShowDetails":[]}""", "XXXX", "20261216")
        assertTrue(day.shows.isEmpty()); assertEquals("XXXX", day.venueName)
    }

    @Test fun showDetailsNotArrayIsFatal() {
        assertThrows(FatalBmsException::class.java) { VenueShowsParser.parse("""{"ShowDetails":{}}""", "X", "20261216") }
    }

    @Test fun showWithoutAttributesIsSkippedAndCounted() {
        val edited = fixture().replaceFirst("\"Attributes\":\"DOLBY CINEMA\"", "\"AttributesX\":\"DOLBY CINEMA\"")
        val all = VenueShowsParser.parse(fixture(), "ALUC", "20261216")
        val day = VenueShowsParser.parse(edited, "ALUC", "20261216")
        assertEquals(1, day.skippedMalformed)
        assertEquals(all.shows.size - 1, day.shows.size)
    }

    @Test fun nonJsonIsTransient() = runTest {
        assertThrows(TransientBmsException::class.java) { kotlinx.coroutines.runBlocking { VenueShowsApi { "<html>" }.day("ALUC", "20261216") } }
    }

    @Test fun buildsUrl() = runTest {
        var url = ""
        VenueShowsApi { url = it; """{"ShowDetails":[]}""" }.day("A B", "20261216")
        assertEquals("https://in.bookmyshow.com/api/v3/mobile/showtimes/byvenue?dateCode=20261216&venueCode=A+B", url)
    }

    @Test fun exposesOpenDates() {
        val day = VenueShowsParser.parse(fixture(), "ALUC", "20261216")
        assertEquals(8, day.openDates.size)
        assertEquals("20261216", day.openDates.first())
    }
}
