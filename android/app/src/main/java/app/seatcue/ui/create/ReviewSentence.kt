package app.seatcue.ui.create

import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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

/** The Review step's one-line summary of an alert. */
object ReviewSentence {
    /** String annotation tag on each highlighted choice, so tests (and Task 8's seat wording) can find the spans. */
    const val CHOICE = "choice"

    /** A piece of the sentence; [choice] pieces are the words the user picked, drawn in the accent colour. */
    private class Seg(val text: String, val choice: Boolean = false)

    private fun segments(spec: AlertSpec, theatreNames: Map<String, String>): List<Seg> {
        val seats = spec.seats
        val languages = spec.languages.sorted().joinToString(", ")
        val format = when {
            spec.format != null && languages.isNotEmpty() -> "${spec.format} ($languages)"
            else -> spec.format ?: languages
        }
        val out = ArrayList<Seg>()
        if (!seats.watchSeats) {
            out += Seg("Tell me when "); out += Seg(spec.movieTitle, true); out += Seg(" is listed")
        } else {
            out += Seg("Alert me when ")
            val picked = seats.pickedSeatIds
            if (!picked.isNullOrEmpty() && SeatSelection.isExact(picked, seats.count)) {
                // Every marked seat is needed: name them.
                out += Seg((if (picked.size == 1) "seat " else "seats ") + SeatSelection.sortedIds(picked).joinToString(", "), true)
            } else if (!picked.isNullOrEmpty()) {
                // A marked area: any N of its seats (adjacent when Together), design 5.4.1.
                val together = seats.together && seats.count > 1
                out += Seg(SeatSelection.areaPhrase(seats.count, picked.size) + " seats" + if (together) ", together" else "", true)
                if (together) out += Seg(",")
            } else {
                out += Seg("${seats.count} ${if (seats.count == 1) "seat" else "seats"}" + if (seats.together && seats.count > 1) " together" else "", true)
                if (seats.centre) { out += Seg(" in the "); out += Seg("centre", true) }
                seats.rows?.let { out += Seg(" "); out += Seg(if (it.from == it.to) "in row ${it.from}" else "in rows ${it.from}–${it.to}", true) }
                seats.category?.takeIf { it.isNotBlank() }?.let { out += Seg(" "); out += Seg("in ${SeatSelection.categoryLabel(it)}", true) }
            }
            out += Seg(" open for "); out += Seg(spec.movieTitle, true)
        }
        if (format.isNotEmpty()) { out += Seg(" in "); out += Seg(format, true) }
        val names = spec.venueCodes.map { venueLabel(theatreNames[it] ?: it) }
        if (names.isNotEmpty()) {
            out += Seg(" at ")
            names.forEachIndexed { i, n ->
                if (i > 0) out += Seg(if (i == names.lastIndex) " or " else ", ")
                out += Seg(n, true)
            }
        }
        val when_ = spec.fixedShow?.let { "${it.startsAt.toLocalDate().format(DAY_MONTH)} at ${clock(it.startsAt.toLocalTime())}" }
            ?: listOfNotNull(datesPhrase(spec.dates).ifEmpty { null }, windowPhrase(spec.windows)).joinToString(" ")
        if (when_.isNotEmpty()) { out += Seg(", "); out += Seg(when_, true) }
        out += Seg(".")
        return out
    }

    fun build(spec: AlertSpec, theatreNames: Map<String, String>): String = segments(spec, theatreNames).joinToString("") { it.text }

    /** The sentence with every picked choice in [accent] (colour only: not italic, same weight) and tagged [CHOICE]; the other words take [plain] when given (mono: muted words, ink choices). */
    fun annotated(spec: AlertSpec, theatreNames: Map<String, String>, accent: Color, plain: Color? = null): AnnotatedString = buildAnnotatedString {
        for (seg in segments(spec, theatreNames)) {
            if (!seg.choice) {
                if (plain != null) withStyle(SpanStyle(color = plain)) { append(seg.text) } else append(seg.text)
                continue
            }
            pushStringAnnotation(CHOICE, seg.text)
            pushStyle(SpanStyle(color = accent))
            append(seg.text)
            pop(); pop()
        }
    }
}
