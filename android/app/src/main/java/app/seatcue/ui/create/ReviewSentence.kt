package app.seatcue.ui.create

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Date chip label (spec 5.6): "Premiere" before the release date, "Opening day" on it, "Weekend" for another Saturday/Sunday; none when the release date is unknown. */
fun dateLabel(date: LocalDate, releaseDate: LocalDate?): String? = when {
    releaseDate == null -> null
    date < releaseDate -> "Premiere"
    date == releaseDate -> "Opening day"
    date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY -> "Weekend"
    else -> null
}

private val SPEC_DATE = DateTimeFormatter.BASIC_ISO_DATE
private val DAY = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)
private val DAY_MONTH = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "Sat 13–Sun 14 Dec": runs of consecutive dates are collapsed, separate runs are comma separated. Input is YYYYMMDD. */
internal fun datesPhrase(dates: List<String>): String {
    val sorted = dates.mapNotNull { runCatching { LocalDate.parse(it, SPEC_DATE) }.getOrNull() }.distinct().sorted()
    val runs = ArrayList<MutableList<LocalDate>>()
    for (d in sorted) {
        if (runs.isNotEmpty() && runs.last().last().plusDays(1) == d) runs.last() += d else runs += mutableListOf(d)
    }
    return runs.joinToString(", ") { run ->
        val first = run.first(); val last = run.last()
        when {
            run.size == 1 -> first.format(DAY_MONTH)
            first.month == last.month -> "${first.format(DAY)}–${last.format(DAY_MONTH)}"
            else -> "${first.format(DAY_MONTH)}–${last.format(DAY_MONTH)}"
        }
    }
}

private fun clock(t: LocalTime): String {
    val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
    val suffix = if (t.hour < 12) "AM" else "PM"
    return if (t.minute == 0) "$hour $suffix" else "$hour:%02d $suffix".format(t.minute)
}

private val NAMED = mapOf(
    TimeChips.MORNING to "morning", TimeChips.AFTERNOON to "afternoon", TimeChips.EVENING to "evening", TimeChips.NIGHT to "night",
)

private fun customPhrase(w: TimeWindow): String = when {
    w.from != null && w.to != null -> "between ${clock(w.from)} and ${clock(w.to)}"
    w.from != null -> "after ${clock(w.from)}"
    w.to != null -> "before ${clock(w.to)}"
    else -> "at any time"
}

/** "in the evening", "in the morning or evening", "at night", "between 6:30 PM and 9 PM"; null for any time. */
internal fun windowPhrase(windows: List<TimeWindow>): String? {
    if (windows.isEmpty()) return null
    val names = windows.map { NAMED[it] }
    if (names.all { it != null }) {
        if (names.size == 1) return if (names[0] == "night") "at night" else "in the ${names[0]}"
        return "in the " + names.joinToString(" or ")
    }
    return windows.joinToString(" or ") { w -> NAMED[w]?.let { if (it == "night") "at night" else "in the $it" } ?: customPhrase(w) }
}

private fun orList(items: List<String>): String =
    if (items.size <= 1) items.joinToString("") else items.dropLast(1).joinToString(", ") + " or " + items.last()

/** The Review step's one-line summary of an alert. */
object ReviewSentence {
    fun build(spec: AlertSpec, theatreNames: Map<String, String>): String {
        val seats = spec.seats
        val title = spec.movieTitle
        val languages = spec.languages.sorted().joinToString(", ")
        val format = when {
            spec.format != null && languages.isNotEmpty() -> "${spec.format} ($languages)"
            else -> spec.format ?: languages
        }
        val inFormat = if (format.isEmpty()) "" else " in $format"
        val head = if (!seats.watchSeats) {
            "Tell me when $title is listed$inFormat"
        } else {
            val picked = seats.pickedSeatIds
            val what = if (!picked.isNullOrEmpty()) "seats " + picked.sortedWith(compareBy({ it.takeWhile { c -> !c.isDigit() } }, { it.dropWhile { c -> !c.isDigit() }.toIntOrNull() ?: 0 })).joinToString(", ")
            else listOfNotNull(
                "${seats.count} ${if (seats.count == 1) "seat" else "seats"}",
                "together".takeIf { seats.together && seats.count > 1 },
                "in the centre".takeIf { seats.centre },
                seats.rows?.let { if (it.from == it.to) "in row ${it.from}" else "in rows ${it.from}–${it.to}" },
                seats.category?.takeIf { it.isNotBlank() }?.let { "in ${it.trim()}" },
            ).joinToString(" ")
            "Alert me when $what open for $title$inFormat"
        }
        val names = orList(spec.venueCodes.map { theatreNames[it] ?: it })
        val when_ = spec.fixedShow?.let { "${it.startsAt.toLocalDate().format(DAY_MONTH)} at ${clock(it.startsAt.toLocalTime())}" }
            ?: listOfNotNull(datesPhrase(spec.dates).ifEmpty { null }, windowPhrase(spec.windows)).joinToString(" ")
        return head + (if (names.isEmpty()) "" else " at $names") + (if (when_.isEmpty()) "" else ", $when_") + "."
    }
}
