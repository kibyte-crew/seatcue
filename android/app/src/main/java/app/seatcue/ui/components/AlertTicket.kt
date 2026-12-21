package app.seatcue.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.R
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.TimeChips
import app.seatcue.core.model.TimeWindow
import app.seatcue.ui.create.SeatSelection
import app.seatcue.ui.create.venueLabel
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)
private val DAY_SPOKEN = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val SPEC_DATE = DateTimeFormatter.BASIC_ISO_DATE

private fun sortedDistinct(dates: List<LocalDate>) = dates.distinct().sorted()
private fun contiguous(d: List<LocalDate>) = d.zipWithNext().all { (a, b) -> a.plusDays(1) == b }

/**
 * The ticket stub's dates: a contiguous run is a range ("Sat 19–Sun 20"), one date is "Sat 19", two separate dates are listed, and
 * more than two separate ones are a count ("3 dates"). Empty for none.
 */
fun datesLabel(dates: List<LocalDate>): String {
    val d = sortedDistinct(dates)
    return when {
        d.isEmpty() -> ""
        d.size == 1 -> d[0].format(DAY)
        contiguous(d) -> "${d.first().format(DAY)}–${d.last().format(DAY)}"
        d.size == 2 -> d.joinToString(", ") { it.format(DAY) }
        else -> "${d.size} dates"
    }
}

private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/**
 * The stub's date line ([datesLabel]) and the month line under it: the distinct months in date order joined with "–" ("Dec", "Dec–Jan"),
 * followed by the last date's year when it is not [today]'s year ("Dec 2027", "Dec–Jan 2027").
 */
fun stubDateLines(dates: List<LocalDate>, today: LocalDate): Pair<String, String> {
    val d = sortedDistinct(dates)
    if (d.isEmpty()) return "" to ""
    val months = d.map { it.format(MONTH) }.distinct().joinToString("–")
    val year = d.last().year
    return datesLabel(d) to if (year != today.year) "$months $year" else months
}

/** [datesLabel] as TalkBack should read it: full day and month names. */
private fun datesSpoken(dates: List<LocalDate>): String {
    val d = sortedDistinct(dates)
    return when {
        d.isEmpty() -> ""
        d.size == 1 -> d[0].format(DAY_SPOKEN)
        contiguous(d) -> "${d.first().format(DAY_SPOKEN)} to ${d.last().format(DAY_SPOKEN)}"
        d.size == 2 -> d.joinToString(" and ") { it.format(DAY_SPOKEN) }
        else -> "${d.size} dates"
    }
}

/** The year TalkBack adds after the dates, only when the last date is not in [today]'s year. */
private fun yearSpoken(dates: List<LocalDate>, today: LocalDate): String {
    val year = sortedDistinct(dates).lastOrNull()?.year
    return if (year != null && year != today.year) " $year" else ""
}

private val NAMED_WINDOWS = listOf(
    TimeChips.MORNING to "Morning", TimeChips.AFTERNOON to "Afternoon", TimeChips.EVENING to "Evening", TimeChips.NIGHT to "Night",
)

private fun clock(t: LocalTime, meridiem: Boolean): String {
    val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
    val minutes = if (t.minute == 0) "" else ":%02d".format(t.minute)
    return "$hour$minutes" + if (meridiem) " " + (if (t.hour < 12) "AM" else "PM") else ""
}

private fun customLabel(w: TimeWindow): String {
    val from = w.from; val to = w.to
    return when {
        from != null && to != null ->
            if ((from.hour < 12) == (to.hour < 12)) "${clock(from, false)}–${clock(to, true)}" else "${clock(from, true)}–${clock(to, true)}"
        from != null -> "After ${clock(from, true)}"
        to != null -> "Before ${clock(to, true)}"
        else -> "Any"
    }
}

/** The ticket stub's time window: "Any time", "Evening", "Morning, Night", or a custom one as "6–9 PM". */
fun windowLabel(windows: List<TimeWindow>): String =
    if (windows.isEmpty()) "Any time" else windows.joinToString(", ") { w -> NAMED_WINDOWS.firstOrNull { it.first == w }?.second ?: customLabel(w) }

/** The seats badge: "2 together", "any 2 of 14 marked", "G10, G11" (exact picks), "Any seat" / "Any 3 seats", or "Shows only" when seats are not watched. */
fun seatsBadge(spec: AlertSpec): String {
    val s = spec.seats
    val picked = s.pickedSeatIds.orEmpty()
    return when {
        !s.watchSeats -> "Shows only"
        picked.isNotEmpty() && SeatSelection.isExact(picked, s.count) -> SeatSelection.sortedIds(picked).joinToString(", ")
        picked.isNotEmpty() -> SeatSelection.areaPhrase(s.count, picked.size)
        s.together && s.count > 1 -> "${s.count} together"
        s.count > 1 -> "Any ${s.count} seats"
        else -> "Any seat"
    }
}

/** What an alert watches as one ticket (alert details): dates and time window on the stub; theatres, format and seats on the right. One TalkBack description. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertTicket(
    spec: AlertSpec, theatreNames: Map<String, String>, modifier: Modifier = Modifier, muted: Boolean = false,
    today: LocalDate = LocalDate.now(THEATRE_ZONE),
) {
    val t = LocalSeatCueTokens.current
    val accent = Contrast.ensure(t.accent, t.bg)
    val dates = spec.dates.mapNotNull { runCatching { LocalDate.parse(it, SPEC_DATE) }.getOrNull() }
    val window = windowLabel(spec.windows)
    val (dateLine, monthLine) = stubDateLines(dates, today)
    val venues = spec.venueCodes.map { venueLabel(theatreNames[it] ?: it) }
    val first = venues.firstOrNull().orEmpty()
    val more = when { venues.size == 2 -> "+ ${venues[1]}"; venues.size > 2 -> "+${venues.size - 1} more"; else -> null }
    val format = spec.format?.takeIf { it.isNotBlank() }
    val formatText = format?.let(FormatLogos::displayName)
    val seats = seatsBadge(spec)
    val pickedSeats = spec.seats.takeIf { it.watchSeats }?.pickedSeatIds?.takeIf { it.isNotEmpty() && SeatSelection.isExact(it, spec.seats.count) }?.let(SeatSelection::sortedIds)
    val venuesSpoken = when { venues.size == 2 -> "${venues[0]} and ${venues[1]}"; venues.size > 2 -> "${venues[0]} and ${venues.size - 1} more"; else -> first }
    val description = listOf(
        datesSpoken(dates) + yearSpoken(dates, today), if (window == "Any time") "any time" else window.replace("–", " to "), venuesSpoken, formatText.orEmpty(), seats,
    ).filter { it.isNotBlank() }.joinToString(", ")
    TicketFrame(description, "alert-ticket", modifier.alpha(if (muted) 0.55f else 1f), stub = {
        FittedDateLine(dateLine, accent, t.titleFamily)
        if (monthLine.isNotEmpty()) Text(monthLine, Modifier.testTag("ticket-month"), color = Contrast.ensure(t.text, t.bg), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(window, Modifier.padding(top = 4.dp).testTag("ticket-window"), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.sp)
    }, right = {
        if (first.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(15.dp), tint = accent)
            Text(first, Modifier.testTag("ticket-venue"), color = t.text, fontSize = 14.5.sp, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis, maxLines = 2)
        }
        if (more != null) Text(more, Modifier.testTag("ticket-more"), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (formatText != null) LabelledLine("Format", muted = Contrast.ensure(t.muted, t.bg)) { FormatBadge(formatText, format.orEmpty()) }
            LabelledLine("Seats", muted = Contrast.ensure(t.muted, t.bg)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(painterResource(R.drawable.ic_seat), null, Modifier.size(15.dp), tint = accent)
                    if (pickedSeats != null) {
                        // Every picked seat as a pill in a wrapping row with no row limit, never an ellipsis.
                        FlowRow(Modifier.testTag("ticket-seats"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pickedSeats.forEach { SeatPill(it) }
                        }
                    } else Text(seats, Modifier.testTag("ticket-seats"), color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, overflow = TextOverflow.Ellipsis, maxLines = 2)
                }
            }
        }
    })
}

/** A muted label and its value side by side; when the value does not fit beside the label it drops under it at its full width, never squeezed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelledLine(label: String, muted: Color, value: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Text(label, color = muted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        value()
    }
}

/**
 * The stub's date line on one line, sized in a single measure pass: the largest size from 22 down to 12 sp (1 sp steps) whose line fits the
 * stub width. Only if even 12 sp does not fit (huge font scale) does a range break, and only right after the dash.
 */
@Composable
private fun FittedDateLine(text: String, color: Color, family: FontFamily) {
    val measurer = rememberTextMeasurer()
    val laidOut = remember { arrayOfNulls<TextLayoutResult>(1) }
    fun measure(shown: String, size: Int, maxWidth: Int, maxLines: Int) = measurer.measure(
        AnnotatedString(shown), TextStyle(fontFamily = family, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, fontSize = size.sp, lineHeight = (size + 2).sp),
        softWrap = false, maxLines = maxLines, constraints = Constraints(maxWidth = maxWidth),
    )
    Layout(
        Modifier.testTag("ticket-dates")
            .semantics { this.text = AnnotatedString(text); getTextLayoutResult { r -> laidOut[0]?.let { r.add(it) } != null } }
            .drawBehind { laidOut[0]?.let { drawText(it, color) } },
    ) { _, c ->
        val fitted = (22 downTo 12).firstNotNullOfOrNull { sz -> measure(text, sz, c.maxWidth, 1).takeIf { !it.didOverflowWidth } }
        val r = fitted ?: if ("–" in text) measure(text.replace("–", "–\n"), 12, c.maxWidth, 2) else measure(text, 12, c.maxWidth, 1)
        // Assigned on placement only: intrinsic queries run this block too, with other widths, and must not leave their layout behind.
        layout(r.size.width, r.size.height) { laidOut[0] = r }
    }
}
