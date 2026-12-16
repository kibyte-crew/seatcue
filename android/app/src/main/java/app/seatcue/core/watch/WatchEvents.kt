package app.seatcue.core.watch

import app.seatcue.core.match.RowZone
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Seat
import app.seatcue.core.model.Show

/**
 * The outcome of one [WatchEngine.tick]: the new [state] to persist, what happened ([events], in the order it
 * happened), the alert's [status] and when it is next due ([nextDueAtMs], epoch ms; [Long.MAX_VALUE] once ended).
 */
data class TickResult(val state: AlertWatchState, val events: List<WatchEvent>, val status: AlertStatus, val nextDueAtMs: Long)

sealed interface WatchEvent {
    val alertId: Long

    /** Matching shows seen for the first time (all of them, not just the watched five). */
    data class ShowsListed(override val alertId: Long, val shows: List<Show>) : WatchEvent

    /**
     * Newly opened seats in [show]; [seats] is the match to show the user. [firstForShow] is true only for the first
     * match of that show in the alert's lifetime (it rings the alarm; later ones are plain notifications).
     */
    data class SeatsFound(
        override val alertId: Long, val show: Show, val seats: List<Seat>, val firstForShow: Boolean, val zone: RowZone,
    ) : WatchEvent

    /** [part] (a sub-watch key) failed 5 times in a row; sent once per run of failures. */
    data class Failing(override val alertId: Long, val part: String, val error: String) : WatchEvent

    /** [part] hit a fatal error and will not be polled again; sent once. */
    data class Stopped(override val alertId: Long, val part: String, val reason: String) : WatchEvent

    /** All dates are past, the fixed show started, or (format-only) the shows were listed; sent once. */
    data class Ended(override val alertId: Long) : WatchEvent
}
