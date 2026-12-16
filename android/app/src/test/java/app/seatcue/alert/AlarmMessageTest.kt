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
}
