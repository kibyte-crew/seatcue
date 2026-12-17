package app.seatcue.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugMatchedAlertTest {
    private val seats = DebugMatchedAlert.layout().rows.flatMap { it.seats }.filter { !it.isGap }.associateBy { it.id }

    @Test fun matchedSeatsAreFreeAndTheTakenOneIsBooked() {
        assertTrue(seats.getValue("G10").available); assertTrue(seats.getValue("G11").available)
        assertFalse(seats.getValue("H12").available)
    }

    @Test fun hallIsTenRowsAToKWithoutI() {
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H", "J", "K"), DebugMatchedAlert.layout().rows.map { it.name })
    }

    @Test fun alarmEventCarriesTheMatchedSeats() {
        val alert = app.seatcue.data.StoredAlert(1, app.seatcue.core.model.AlertSpec("h", "HYD", DebugMatchedAlert.QUERY, "t", null, null, emptySet(), emptyList(), emptyList(), emptyList(), null,
            app.seatcue.core.model.SeatPreference(2, false, null, false, null, null, true)), false, 0, null)
        assertEquals(listOf("G10", "G11"), DebugMatchedAlert.event(alert).seats.map { it.id })
    }
}
