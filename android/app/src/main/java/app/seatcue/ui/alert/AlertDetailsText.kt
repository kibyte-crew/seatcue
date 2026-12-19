package app.seatcue.ui.alert

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.data.AlertView
import app.seatcue.data.Intervals
import app.seatcue.ui.create.venueLabel
import app.seatcue.ui.home.effectiveStatus
import java.time.LocalDate
import java.time.ZoneId

/** The five states of the mock plus Stopped (a watch that gave up) and, for an alert still showing a match, Watching. */
enum class DetailsKind { WATCHING, WAITING, FAILING, STOPPED, PAUSED, ENDED }

fun AlertView.detailsKind(): DetailsKind = when (effectiveStatus()) {
    AlertStatus.ENDED -> DetailsKind.ENDED
    AlertStatus.PAUSED -> DetailsKind.PAUSED
    AlertStatus.FAILING -> DetailsKind.FAILING
    AlertStatus.STOPPED -> DetailsKind.STOPPED
    AlertStatus.WAITING_FOR_SHOWS -> DetailsKind.WAITING
    AlertStatus.WATCHING_SEATS, AlertStatus.MATCH_FOUND -> DetailsKind.WATCHING
}

private fun AlertView.watchedCount() = state?.watchedShows?.size ?: 0

/** The pill text as the mock writes it. */
fun AlertView.detailsPill(): String = when (detailsKind()) {
    DetailsKind.WATCHING -> "WATCHING · ${watchedCount()} ${if (watchedCount() == 1) "SHOW" else "SHOWS"}"
    DetailsKind.WAITING -> "WAITING FOR SHOWS"
    DetailsKind.FAILING -> "FAILING"
    DetailsKind.STOPPED -> "STOPPED"
    DetailsKind.PAUSED -> "PAUSED"
    DetailsKind.ENDED -> "ENDED · ALL DATES PASSED"
}

/** The pill as TalkBack reads it. */
fun AlertView.detailsPillSpoken(): String = when (detailsKind()) {
    DetailsKind.WATCHING -> "Watching, ${watchedCount()} ${if (watchedCount() == 1) "show" else "shows"}"
    DetailsKind.WAITING -> "Waiting for shows"
    DetailsKind.FAILING -> "Failing"
    DetailsKind.STOPPED -> "Stopped"
    DetailsKind.PAUSED -> "Paused"
    DetailsKind.ENDED -> "Ended, all dates passed"
}

/** "just now", "40 s ago", "12 min ago", "3 h ago", "2 d ago": the mock's wording (Home's own is the compact "40s ago"). */
fun agoLabel(then: Long, now: Long): String {
    val s = ((now - then) / 1000).coerceAtLeast(0)
    return when {
        s < 5 -> "just now"
        s < 60 -> "$s s ago"
        s < 3600 -> "${s / 60} min ago"
        s < 86_400 -> "${s / 3600} h ago"
        else -> "${s / 86_400} d ago"
    }
}

/** "5 min", "30 s": a polling interval. */
fun everyLabel(ms: Long): String = if (ms >= 60_000 && ms % 60_000 == 0L) "${ms / 60_000} min" else "${ms / 1000} s"

/** The seat-check interval as the mock writes it: seconds below two minutes ("60 s"), else [everyLabel]. */
fun seatEveryLabel(ms: Long): String = if (ms < 120_000) "${ms / 1000} s" else everyLabel(ms)

/** "next in 3 min" (rounded up), or "due now" once the time has come. */
fun nextInLabel(dueAt: Long, now: Long): String {
    val left = dueAt - now
    return if (left <= 0) "due now" else "next in ${(left + 59_999) / 60_000} min"
}

/** The newest successful poll of any of the alert's sub-watches. */
fun AlertWatchState.lastGoodCheck(): Long? = subWatches.values.mapNotNull { it.lastOkAt }.maxOrNull()

/** When the alert's seat checks last ran, else its last check of any kind: the "checked 40 s ago" of a watched show. */
fun AlertWatchState.seatsCheckedAt(): Long? = stage2BatchAt ?: lastCheckedAt

/** The failing card's text: what is wrong, the last good check, what SeatCue does, and (when a phone setting is off) which ones may be the cause. */
fun failingText(a: AlertView, now: Long, settingIssues: List<String>): String {
    val good = a.state?.lastGoodCheck()?.let { "Last good check ${agoLabel(it, now)}." } ?: "No good check yet."
    val head = if (a.detailsKind() == DetailsKind.STOPPED) "BookMyShow refused the request, so SeatCue stopped checking." else "Can't reach BookMyShow."
    val tail = if (a.detailsKind() == DetailsKind.STOPPED) "Delete this alert and make a new one." else "SeatCue keeps retrying."
    val settings = if (settingIssues.isEmpty()) "" else " Phone settings that may be in the way: ${settingIssues.joinToString(", ")}."
    return "$head $good $tail$settings"
}

/** How often a failing alert is retried: the seat interval once it watches shows' seats, else the shows-listing interval. */
fun retryEvery(a: AlertView, intervals: Intervals): String {
    val seats = a.state?.subWatches?.values?.any { it.key.startsWith("S2:") && it.consecutiveFailures > 0 } == true
    return "every " + everyLabel(if (seats) intervals.seatMs else intervals.stage1Ms)
}

/** The Waiting rows' "Checking" value: the theatres and how many dates are still ahead ("ALLU Kokapet + PVR Nexus · 2 dates"). */
fun checkingText(a: AlertView, names: Map<String, String>, now: Long): String {
    val v = a.spec.venueCodes.map { venueLabel(names[it] ?: it) }
    val theatres = when { v.size <= 1 -> v.firstOrNull().orEmpty(); v.size == 2 -> "${v[0]} + ${v[1]}"; else -> "${v[0]} + ${v.size - 1} more" }
    val today = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
    val ahead = a.spec.dates.count { runCatching { LocalDate.parse(it, java.time.format.DateTimeFormatter.BASIC_ISO_DATE) >= today }.getOrDefault(true) }
        .takeIf { it > 0 } ?: a.spec.dates.size
    val dates = if (ahead == 0) "" else "$ahead ${if (ahead == 1) "date" else "dates"}"
    return listOf(theatres, dates).filter { it.isNotBlank() }.joinToString(" · ")
}

/** How many different shows the alert ever saw listed or watched (the same set [endedLine] counts). */
fun everListedCount(a: AlertView): Int {
    val s = a.state
    return (s?.watchedShows?.map { "${it.show.venueCode}:${it.show.sessionId}" }.orEmpty().toSet() + s?.listedSessionIds.orEmpty() + s?.alarmedShowKeys.orEmpty()).size
}

/** The ended Status card's "Checked" detail: "N shows were ever listed". */
fun everListedLine(a: AlertView): String = everListedCount(a).let { "$it ${if (it == 1) "show was" else "shows were"} ever listed" }

/** Ended alerts' line: "Watched N shows" (and whether seats ever opened) once it watched any, else that the show's dates passed. */
fun endedLine(a: AlertView): String {
    val s = a.state
    val count = everListedCount(a)
    if (count == 0) return if (a.spec.fixedShow != null) "Ended · the show's date passed" else "Ended · the dates passed"
    val opened = s?.alarmedShowKeys?.isNotEmpty() == true
    return "Watched $count ${if (count == 1) "show" else "shows"} · " + if (opened) "seats opened" else "no seats opened"
}
