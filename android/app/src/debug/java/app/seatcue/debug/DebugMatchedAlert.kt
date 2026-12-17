package app.seatcue.debug

import app.seatcue.AppGraph
import app.seatcue.core.match.RowZone
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.SeatRow
import app.seatcue.core.model.Show
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.WatchEvent
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.StoredAlert
import app.seatcue.ui.match.MatchLayoutOverride
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime

/**
 * Debug builds only (src/debug): one stored alert with a finished match (G10, G11 free, H12 taken 30 s before) for checking the Alarm and
 * Match screens on a phone. It is created paused, so the watch engine never polls it, and its seat map is built here, so Match works offline.
 * The movie query marks it as debug; DEBUG_CLEAR removes it with every other alert.
 */
object DebugMatchedAlert {
    const val QUERY = "DEBUG matched alert"
    private const val SESSION = "debug-match"

    val show = Show("ALUC", "ALLU Cinemas: Kokapet", "20251213", SESSION, "ET00000000", "Monsoon Static", "Dolby Cinema", "English", "Dolby", "Screen 1", LocalDateTime.of(2025, 12, 13, 19, 30))
    val matched = listOf("G10", "G11")

    /** The mock's hall: rows A-K (no I), blocks of 3 + 6 + 3 seats numbered from 3, a few booked; G10 and G11 free, H12 booked. */
    fun layout(): SeatLayout {
        val rows = "ABCDEFGHJK".mapIndexed { r, c ->
            val name = c.toString()
            var i = 0
            val seats = (0 until 14).map { col ->
                if (col == 3 || col == 10) Seat(name, col + 1, 0, "A", '0')
                else {
                    val n = i++ + 3
                    val booked = "$name$n" == "H12" || ("$name$n" !in matched && (r * 7 + n * 3) % 5 == 0)
                    Seat(name, col + 1, n, "A", if (booked) '2' else '1')
                }
            }
            SeatRow(name, name, "A", seats)
        }
        return SeatLayout(mapOf("A" to "Gold"), rows)
    }

    fun installLayoutHook() {
        MatchLayoutOverride.layoutFor = { s -> if (s.venueCode == show.venueCode && s.sessionId == SESSION) layout() else null }
    }

    /** Replaces any earlier debug alert with a fresh paused one that holds the match. */
    suspend fun create(graph: AppGraph): StoredAlert {
        graph.repository.observeAlerts().first().filter { it.spec.movieQuery == QUERY }.forEach { graph.repository.delete(it.id) }
        val spec = AlertSpec("hyderabad", "HYD", QUERY, show.title, null, null, emptySet(), emptyList(), emptyList(), emptyList(), show,
            SeatPreference(2, false, null, false, null, matched.toSet(), true))
        val now = System.currentTimeMillis()
        // Paused and with its state in the one write that creates it: the watch loop must never see it active.
        val id = graph.repository.create(spec, paused = true) { id ->
            AlertWatchState(
                id, watchedShows = listOf(WatchedShowState(show, matched, lastMatchAt = now - 30_000, alarmed = true, notifiedSeatIds = matched + "H12", notifiedAt = now - 30_000)),
                status = AlertStatus.MATCH_FOUND, lastCheckedAt = now,
            )
        }
        return StoredAlert(id, spec, paused = true, createdAt = now, endedAt = null)
    }

    fun event(alert: StoredAlert): WatchEvent.SeatsFound {
        val seats = layout().rows.flatMap { it.seats }.filter { it.id in matched }
        return WatchEvent.SeatsFound(alert.id, show, seats, firstForShow = true, zone = RowZone.MIDDLE)
    }
}
