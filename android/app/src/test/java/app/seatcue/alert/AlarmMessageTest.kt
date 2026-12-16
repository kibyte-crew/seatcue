package app.seatcue.alert

import app.seatcue.core.match.RowZone
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmMessageTest {
    @Test fun alarmBodyFormat() {
        assertEquals("Seats are open", AlarmText.title(2))
        assertEquals(
            "2 seats · middle rows · Sun 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · G10, G11",
            AlarmText.body(show(), listOf(seat("G", 10), seat("G", 11)), RowZone.MIDDLE),
        )
        assertEquals(
            "1 seat · front rows · Sun 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · A1",
            AlarmText.body(show(), listOf(seat("A", 1)), RowZone.FRONT),
        )
    }

    @Test fun bookingUrlFormat() {
        assertEquals(
            "https://in.bookmyshow.com/movies/hyderabad/seat-layout/ET00526528/ALUC/8083/20261213",
            bookingUrl("hyderabad", show()),
        )
    }

    @Test fun seatIdsAscendWithinARowWhateverTheColumnOrder() {
        // BookMyShow numbers right to left, so layout order gives H19 before H18; rows keep layout order.
        val seats = listOf(seat("H", 19), seat("H", 18), seat("G", 12), seat("G", 11), seat("G", 10))
        assertEquals(
            "5 seats · back rows · Sun 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · H18, H19, G10, G11, G12",
            AlarmText.body(show(), seats, RowZone.BACK),
        )
        assertEquals(listOf("H18", "H19", "G10", "G11", "G12"), seats.inReadingOrder().map { it.id })
    }
}
