package app.seatcue.ui.home

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Show
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.SubWatchState
import app.seatcue.core.watch.WatchedShowState
import app.seatcue.data.AlertView
import app.seatcue.quietSpec
import java.time.LocalDateTime

internal val NOW = 1_000_000_000_000L

internal fun show(startsAt: LocalDateTime) =
    Show("V1", "ALLU Kokapet", "20991231", "S${startsAt.hour}", "ET1", "Film", "2D", "Hindi", "", "Screen 1", startsAt)

/** An alert as the repository would hand it out. [matchAt] gives it a matched show; [nextShow] a watched show starting then. */
internal fun alertView(
    id: Long, status: AlertStatus = AlertStatus.WATCHING_SEATS, title: String = "Film $id", paused: Boolean = false, endedAt: Long? = null,
    matchAt: Long? = null, nextShow: LocalDateTime? = null, lastCheckedAt: Long? = NOW - 40_000, lastOkAt: Long? = null,
    matchSeats: List<String> = listOf("G10", "G11"),
): AlertView {
    val shows = buildList {
        if (matchAt != null) add(WatchedShowState(show(LocalDateTime.of(2099, 1, 1, 18, 0)), matchSeats, lastMatchAt = matchAt))
        if (nextShow != null) add(WatchedShowState(show(nextShow)))
    }
    val state = AlertWatchState(
        id, subWatches = mapOf("S1:V1:20991231" to SubWatchState("S1:V1:20991231", lastOkAt = lastOkAt)),
        watchedShows = shows, status = status, lastCheckedAt = lastCheckedAt,
    )
    return AlertView(id, quietSpec().copy(movieTitle = title), paused, endedAt, state)
}
