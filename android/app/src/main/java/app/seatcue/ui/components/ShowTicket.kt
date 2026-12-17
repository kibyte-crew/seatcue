package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.seatcue.R
import app.seatcue.core.model.Show
import app.seatcue.ui.create.screenLabel
import app.seatcue.ui.create.venueLabel
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Show times are theatre-local; BookMyShow's cities are all in India. */
val THEATRE_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val DATE_SPOKEN = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

/** "in 45 min" under 1 h, "in N h" under 24 h (floored); null at 24 h or more and once the show has started. */
fun startsInLabel(startsAt: Instant, now: Instant): String? {
    // Show times sit on whole minutes, but `now` never does (delays overshoot): count from the minute `now` is in.
    val left = Duration.between(now.truncatedTo(ChronoUnit.MINUTES), startsAt)
    return when {
        left < Duration.ofMinutes(1) -> null
        left < Duration.ofHours(1) -> "in ${left.toMinutes()} min"
        left < Duration.ofHours(24) -> "in ${left.toHours()} h"
        else -> null
    }
}

private fun spoken(label: String): String {
    val n = label.removePrefix("in ").substringBefore(' ')
    val unit = if (label.endsWith(" min")) "minute" else "hour"
    return "in $n $unit${if (n == "1") "" else "s"}"
}

/** One format rule for every ticket: BookMyShow's attributes ("DOLBY CINEMA"), else the edition ("2D"); null when both are blank. */
fun Show.ticketFormat(): String? = attributes.ifBlank { edition }.ifBlank { null }

/** The wall clock, refreshed only at minute boundaries (the ticket's "in N" tag changes no faster) and only while the screen is visible. */
@Composable
fun rememberMinuteClock(): () -> Instant {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val millis = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                millis.longValue = System.currentTimeMillis()
                delay(msUntilNextMinute(millis.longValue))
            }
        }
    }
    return { Instant.ofEpochMilli(millis.longValue) }
}

/** Time to the next whole minute (at least 1 ms, so a loop on it cannot spin). */
internal fun msUntilNextMinute(nowMs: Long): Long = 60_000L - nowMs.mod(60_000L)

/**
 * The ticket's chrome: tinted card with a hairline border, a [stub] on the left, the perforated divider with its two notches, then
 * [right]. Reads as one TalkBack [description]. Shared by [ShowTicket] and the summary ticket of alert details.
 */
@Composable
internal fun TicketFrame(
    description: String, tag: String, surface: Color, modifier: Modifier, stub: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit,
    compact: Boolean = false,
) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(12.dp)
    val second = t.primaryStops.lastOrNull() ?: t.accent
    val line = t.accent.copy(alpha = 0.22f)
    val pad = if (compact) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(horizontal = 15.dp, vertical = 12.dp)
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag(tag).clearAndSetSemantics { contentDescription = description }
            .background(Brush.linearGradient(listOf(t.accent.copy(alpha = 0.12f), second.copy(alpha = 0.10f))), shape).border(1.dp, line, shape),
    ) {
        Column(Modifier.widthIn(min = if (compact) 84.dp else 100.dp).padding(pad), content = stub)
        Box(Modifier.width(1.5.dp).fillMaxHeight().drawBehind {
            val x = size.width / 2f
            drawLine(line.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), strokeWidth = size.width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            // The two notches: a half circle punched into each end, in the screen's background with the ticket's border.
            val r = 6.dp.toPx()
            for ((y, start) in listOf(0f to 0f, size.height to 180f)) {
                val topLeft = Offset(x - r, y - r); val box = Size(2 * r, 2 * r)
                drawArc(surface, start, 180f, true, topLeft, box)
                drawArc(line, start, 180f, false, topLeft, box, style = Stroke(1.dp.toPx()))
            }
        })
        Column(Modifier.weight(1f).padding(pad), verticalArrangement = Arrangement.spacedBy(4.dp), content = right)
    }
}

/**
 * The show as a cinema ticket (mock `show-info-options.html` option B plus the owner's pin and "in N" tag): time, date and the
 * amber tag on the stub; a perforated divider; pin + venue, screen and the format on the right. One TalkBack description.
 * [compact] is the small row of alert details: a smaller time, no "in N" tag and no format badge, and [note] ("checked 40 s ago")
 * after the screen.
 */
@Composable
fun ShowTicket(startsAt: Instant, venueName: String, screen: String, format: String?, now: () -> Instant, modifier: Modifier = Modifier,
    /** The colour behind the ticket, for the notches (the alarm's is darker than the theme's `bg`). */
    surface: Color = LocalSeatCueTokens.current.bg,
    compact: Boolean = false, note: String? = null,
) {
    val t = LocalSeatCueTokens.current
    val at = startsAt.atZone(THEATRE_ZONE)
    val venue = venueLabel(venueName)
    val screenText = screenLabel(screen)
    val formatText = if (compact) null else format?.let(FormatLogos::displayName)?.takeIf { it.isNotBlank() }
    val tag = if (compact) null else startsInLabel(startsAt, now())
    val accent = Contrast.ensure(t.accent, t.bg)
    val screenLine = listOf(screenText, note.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    val description = listOfNotNull(
        TIME.format(at), DATE_SPOKEN.format(at), tag?.let(::spoken), venue.takeIf { it.isNotBlank() }, screenText.takeIf { it.isNotBlank() }, note?.takeIf { it.isNotBlank() }, formatText,
    ).joinToString(", ")
    TicketFrame(description, "ticket", surface, modifier, compact = compact, stub = {
        Text(
            TIME.format(at), Modifier.testTag("ticket-time"), color = accent, fontFamily = t.titleFamily, fontSize = if (compact) 20.sp else 26.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp, maxLines = 1, softWrap = false,
        )
        Text(DATE.format(at), Modifier.padding(top = 4.dp).testTag("ticket-date"), color = Contrast.ensure(t.text, t.bg), fontSize = 13.sp)
        if (tag != null) Text(
            tag, Modifier.padding(top = 6.dp).testTag("ticket-tag").clip(RoundedCornerShape(12.dp)).background(t.warning.copy(alpha = 0.14f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            color = Contrast.ensure(t.warning, t.bg), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }, right = {
        if (venue.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(15.dp).testTag("ticket-pin"), tint = accent)
            Text(venue, Modifier.testTag("ticket-venue"), color = t.text, fontSize = 14.5.sp, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis, maxLines = 2)
        }
        if (screenLine.isNotBlank()) Text(screenLine, Modifier.testTag("ticket-screen"), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.5.sp)
        if (formatText != null) FormatBadge(formatText, format.orEmpty())
    })
}

/** The format as a small pill: its logo followed by what the name adds to it ("HDR BY BARCO" -> Barco logo, "HDR"), else its display name. */
@Composable
internal fun FormatBadge(text: String, raw: String) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg)
    val pill = Modifier.clip(RoundedCornerShape(6.dp)).background(t.text.copy(alpha = 0.12f))
    val name = FormatLogos.chipText(raw)
    if (FormatLogos.forFormat(raw) != null) Row(
        pill.clearAndSetSemantics { contentDescription = text; testTag = "ticket-format" }.padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        FormatMark(raw, ink, 13.dp)
        if (name.isNotEmpty()) Text(
            name, Modifier.testTag("ticket-format-text"), color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    else Text(
        text, pill.testTag("ticket-format").padding(horizontal = 7.dp, vertical = 4.dp), color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.4.sp,
    )
}
