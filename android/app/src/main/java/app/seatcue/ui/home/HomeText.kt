package app.seatcue.ui.home

import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.ui.components.FormatLogos
import app.seatcue.ui.components.ticketFormat
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.create.venueLabel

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
        ?.matchedSeatIds?.takeIf { it.isNotEmpty() }?.let { "Seats ${SeatSelection.sortedIds(it).take(4).joinToString(", ")} open" } ?: "Seats open"
    AlertStatus.FAILING -> "Trouble checking, retrying"
    AlertStatus.STOPPED -> "Stopped, needs your attention"
    AlertStatus.WATCHING_SEATS -> state?.watchedShows?.size?.let { "Watching $it ${if (it == 1) "show" else "shows"}" } ?: "Watching seats"
    AlertStatus.WAITING_FOR_SHOWS -> "Waiting for shows to be listed"
}

private val DAY = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH)
private val CLOCK = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)

private fun showLine(s: app.seatcue.core.model.Show) = listOfNotNull(
    s.startsAt.format(DAY), s.startsAt.format(CLOCK), venueLabel(s.venueName).takeIf { it.isNotBlank() }, s.ticketFormat()?.let(FormatLogos::displayName),
).joinToString(" · ")

private fun AlertView.matchedShow() = state?.watchedShows?.filter { it.lastMatchAt != null }?.maxByOrNull { it.lastMatchAt!! }

/** The spotlight's details line: "Sat 13 Dec · 7:30 PM · ALLU Kokapet · Dolby" for a matched or fixed show, else the status detail. */
fun AlertView.heroLine(): String =
    (if (effectiveStatus() == AlertStatus.MATCH_FOUND) matchedShow()?.show else null)?.let(::showLine)
        ?: spec.fixedShow?.let(::showLine) ?: detail()

/**
 * The seat crumbs under the spotlight: the seats that opened, else the seats the alert waits for, in reading order. A marked area (more
 * marked seats than the alert needs) is one crumb, "any 2 of 14 marked", never a cut-off list of ids.
 */
fun AlertView.heroSeats(): List<String> {
    if (effectiveStatus() == AlertStatus.MATCH_FOUND) matchedShow()?.matchedSeatIds?.takeIf { it.isNotEmpty() }?.let { return SeatSelection.sortedIds(it) }
    val picked = spec.seats.pickedSeatIds.orEmpty()
    return when {
        picked.isEmpty() -> emptyList()
        SeatSelection.isExact(picked, spec.seats.count) -> SeatSelection.sortedIds(picked)
        else -> listOf(SeatSelection.areaPhrase(spec.seats.count, picked.size))
    }
}

/** The status pill text, UPPERCASE as in the mock; [short] trims "Waiting for shows" to fit a strip tile. */
fun AlertView.pillLabel(short: Boolean = false): String = when (effectiveStatus()) {
    AlertStatus.WAITING_FOR_SHOWS -> if (short) "WAITING" else "WAITING FOR SHOWS"
    AlertStatus.WATCHING_SEATS -> "WATCHING"
    AlertStatus.MATCH_FOUND -> "MATCH FOUND"
    AlertStatus.PAUSED -> "PAUSED"
    AlertStatus.FAILING -> "FAILING"
    AlertStatus.STOPPED -> "STOPPED"
    AlertStatus.ENDED -> "ENDED"
}

/** The spotlight pill: "MATCH FOUND · 2m ago" while there is a match time, else [pillLabel]. */
fun AlertView.heroPill(now: Long): String =
    if (effectiveStatus() == AlertStatus.MATCH_FOUND && matchedAt() > 0) "MATCH FOUND · ${relativeAgo(matchedAt(), now)}" else pillLabel()
