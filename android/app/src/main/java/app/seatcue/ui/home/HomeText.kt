package app.seatcue.ui.home

import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView

/** "just now", "40s ago", "12m ago", "3h ago", "2d ago". */
fun relativeAgo(then: Long, now: Long): String {
    val s = ((now - then) / 1000).coerceAtLeast(0)
    return when {
        s < 5 -> "just now"
        s < 60 -> "${s}s ago"
        s < 3600 -> "${s / 60}m ago"
        s < 86_400 -> "${s / 3600}h ago"
        else -> "${s / 86_400}d ago"
    }
}

/** "[prefix] 40s ago", or [none] when there is no time to show. */
data class AgeLine(val prefix: String, val at: Long?, val none: String) {
    fun text(now: Long) = at?.let { "$prefix ${relativeAgo(it, now)}" } ?: none
}

fun AlertView.ageLine(): AgeLine = when (effectiveStatus()) {
    AlertStatus.ENDED -> AgeLine("Ended", endedAt, "Ended")
    AlertStatus.MATCH_FOUND -> state?.watchedShows?.mapNotNull { it.lastMatchAt }?.maxOrNull()
        ?.let { AgeLine("Matched", it, "") } ?: AgeLine("Checked", state?.lastCheckedAt, "Not checked yet")
    AlertStatus.FAILING, AlertStatus.STOPPED -> AgeLine("Last good check", state?.subWatches?.values?.mapNotNull { it.lastOkAt }?.maxOrNull(), "No good check yet")
    else -> AgeLine("Checked", state?.lastCheckedAt, "Not checked yet")
}

/** The one line of context under the title, from the watch state. */
fun AlertView.detail(): String = when (effectiveStatus()) {
    AlertStatus.ENDED -> "All dates have passed"
    AlertStatus.PAUSED -> "Paused, not checking"
    AlertStatus.MATCH_FOUND -> state?.watchedShows?.filter { it.lastMatchAt != null }?.maxByOrNull { it.lastMatchAt!! }
        ?.matchedSeatIds?.takeIf { it.isNotEmpty() }?.let { "Seats ${it.take(4).joinToString(", ")} open" } ?: "Seats open"
    AlertStatus.FAILING -> "Trouble checking, retrying"
    AlertStatus.STOPPED -> "Stopped, needs your attention"
    AlertStatus.WATCHING_SEATS -> state?.watchedShows?.size?.let { "Watching $it ${if (it == 1) "show" else "shows"}" } ?: "Watching seats"
    AlertStatus.WAITING_FOR_SHOWS -> "Waiting for shows to be listed"
}
