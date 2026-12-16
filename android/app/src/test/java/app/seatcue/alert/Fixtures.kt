package app.seatcue.alert

import app.seatcue.core.model.Seat
import app.seatcue.core.model.Show
import app.seatcue.data.StoredAlert
import app.seatcue.quietSpec
import java.time.LocalDateTime

internal fun show(session: String = "8083", startsAt: LocalDateTime = LocalDateTime.of(2026, 12, 13, 19, 30), venue: String = "ALLU Cinemas: Kokapet") =
    Show("ALUC", venue, "20261213", session, "ET00526528", "Monsoon Static", "2D", "Telugu", "DOLBY CINEMA", "SCREEN 1", startsAt)

internal fun seat(row: String, n: Int) = Seat(row, 0, n, "A", '1')

internal fun alert(id: Long = 7) = StoredAlert(id, quietSpec().copy(movieTitle = "Monsoon Static"), paused = false, createdAt = 0, endedAt = null)
