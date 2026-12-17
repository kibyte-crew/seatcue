package app.seatcue.alert

import app.seatcue.core.match.RowZone
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import app.seatcue.ui.create.SeatSelection
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import app.seatcue.testutil.SeatCueTestRunner

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class AlarmContentTest {
    private val show = Show("ALUC", "ALLU Cinemas: Kokapet", "20991231", "0", "ET1", "Monsoon Static", "Dolby Cinema", "English", "", "SCREEN 1", LocalDateTime.of(2099, 12, 13, 19, 30))
    private val seats = listOf(Seat("G", 0, 10, "A", '1'), Seat("G", 0, 11, "A", '1'))

    private fun content(picked: Set<String>?): AlarmContent {
        val spec = AlertSpec("hyderabad", "HYD", "x", "Monsoon Static", null, null, emptySet(), emptyList(), emptyList(), emptyList(), null,
            SeatPreference(2, false, null, false, null, picked, true))
        val event = WatchEvent.SeatsFound(1, show, seats, firstForShow = true, zone = RowZone.MIDDLE)
        return AlarmContent.of(event, StoredAlert(1, spec, paused = false, createdAt = 0, endedAt = null), Messages.of(event, StoredAlert(1, spec, paused = false, createdAt = 0, endedAt = null))!!)
    }

    @Test fun theatreIsTheShortVenueLabel() {
        assertEquals("Sun 13 Dec · 7:30 PM · ALLU Kokapet", content(null).whenLine)
    }

    @Test fun areaAlertSaysAnyNOfMMarked() {
        val area = (1..14).map { "H$it" }.toSet()
        assertEquals(SeatSelection.areaPhrase(2, 14), content(area).areaLine)
        assertEquals("any 2 of 14 marked", content(area).areaLine)
    }

    @Test fun exactOrUnmarkedAlertHasNoAreaLine() {
        assertEquals("", content(setOf("G10", "G11")).areaLine)
        assertEquals("", content(null).areaLine)
    }

    @Test fun areaLineSurvivesTheIntent() {
        val c = content((1..14).map { "H$it" }.toSet())
        assertEquals(c, AlarmContent.from(c.putInto(android.content.Intent())))
    }
}
