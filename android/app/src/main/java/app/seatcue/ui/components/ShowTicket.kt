package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import kotlin.math.roundToInt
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

/** The ticket outline: a rounded rectangle with a half-circle bitten out of the top and bottom edges at [dividerX] (px). */
internal class TicketShape(val dividerX: () -> Float, val notchRadius: Float, val corner: Float) : Shape {
    constructor(dividerX: Float, notchRadius: Float, corner: Float) : this({ dividerX }, notchRadius, corner)

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val body = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner))) }
        val notches = Path().apply {
            for (y in listOf(0f, size.height)) addOval(Rect(Offset(dividerX(), y), notchRadius))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, body, notches))
    }
}

/**
 * The stub, the 1.5 dp divider and the right side in a row as tall as the taller of the two sides. The stub takes its natural width, at most
 * [stubMaxShare] of the row, so its text wraps instead of taking the row from the right side; the right side takes the rest.
 * Measured directly rather than through `IntrinsicSize.Min`: a Row asks the stub's natural width without knowing the cap, so it sized the
 * right side's height at a width it never gets (and the stub at half of its own natural width) and left the ticket far taller than its content.
 */
@Composable
private fun TicketRow(stubMaxShare: Float, modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { measurables, constraints ->
    val (stub, divider, right) = measurables
    val dividerWidth = divider.maxIntrinsicWidth(0)
    val stubCap = if (stubMaxShare >= 1f || !constraints.hasBoundedWidth) constraints.maxWidth else (constraints.maxWidth * stubMaxShare).roundToInt()
    val stubPlaceable = stub.measure(Constraints(maxWidth = stubCap))
    val rightWidth = (constraints.maxWidth - stubPlaceable.width - dividerWidth).coerceAtLeast(0)
    val rightPlaceable = right.measure(Constraints(minWidth = rightWidth, maxWidth = rightWidth))
    val height = maxOf(stubPlaceable.height, rightPlaceable.height).coerceIn(constraints.minHeight, constraints.maxHeight)
    val dividerPlaceable = divider.measure(Constraints.fixed(dividerWidth, height))
    layout(stubPlaceable.width + dividerWidth + rightWidth, height) {
        stubPlaceable.place(0, 0)
        dividerPlaceable.place(stubPlaceable.width, 0)
        rightPlaceable.place(stubPlaceable.width + dividerWidth, 0)
    }
}

/**
 * The ticket's chrome: tinted card with a hairline border, a [stub] on the left, the perforated divider with its two notches, then
 * [right]. Reads as one TalkBack [description]. Shared by [ShowTicket] and the summary ticket of alert details.
 */
@Composable
internal fun TicketFrame(
    description: String, tag: String, modifier: Modifier, stub: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit,
    compact: Boolean = false, stubMaxShare: Float = 1f, selected: Boolean = false, fixedStubWidth: Dp? = null,
) {
    val t = LocalSeatCueTokens.current
    val density = LocalDensity.current
    var stubWidth by remember { mutableIntStateOf(0) }
    // The divider sits right after the stub; its middle is the notch centre.
    // Read when the outline is drawn, after the layout that measured the stub: right in the first frame, no recomposition.
    val notchR = with(density) { 8.dp.toPx() }
    val shape = TicketShape({ stubWidth + with(density) { 0.75.dp.toPx() } }, notchR, with(density) { 12.dp.toPx() })
    val second = t.primaryStops.lastOrNull() ?: t.accent
    val line = t.accent.copy(alpha = 0.22f)
    val pad = if (compact) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(horizontal = 15.dp, vertical = 12.dp)
    TicketRow(
        stubMaxShare,
        modifier.fillMaxWidth().testTag(tag).clearAndSetSemantics { contentDescription = description }
            .background(Brush.linearGradient(listOf(t.accent.copy(alpha = 0.12f), second.copy(alpha = 0.10f))), shape).border(if (selected) 2.dp else 1.dp, if (selected) Contrast.ensure(t.text, t.bg) else line, shape),
    ) {
        Column(
            Modifier.testTag("ticket-stub").onSizeChanged { stubWidth = it.width }
                .then(if (fixedStubWidth != null) Modifier.width(fixedStubWidth) else Modifier.widthIn(min = if (compact) 84.dp else 100.dp)).padding(pad),
            content = stub,
        )
        Box(Modifier.width(1.5.dp).drawBehind {
            val x = size.width / 2f
            // Stops short of the notches at both ends.
            drawLine(line.copy(alpha = 0.35f), Offset(x, notchR), Offset(x, size.height - notchR), strokeWidth = size.width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        })
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(4.dp), content = right)
    }
}

/**
 * The show as a cinema ticket (mock `show-info-options.html` option B plus the owner's pin and "in N" tag): time, date and the
 * amber tag on the stub; a perforated divider; pin + venue, screen and the format on the right. One TalkBack description.
 * [compact] is the small row of alert details: a smaller time, no "in N" tag and no format badge, and [note] ("checked 40 s ago")
 * after the screen. [fixedStubWidth] (step 3 only) gives every ticket the same stub width and keeps the venue line clear of the selected tick.
 */
@Composable
fun ShowTicket(startsAt: Instant, venueName: String, screen: String, format: String?, now: () -> Instant, modifier: Modifier = Modifier,
    compact: Boolean = false, note: String? = null, selected: Boolean = false, fixedStubWidth: Dp? = null,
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
    TicketFrame(description, "ticket", modifier, compact = compact, selected = selected, fixedStubWidth = fixedStubWidth, stub = {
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
        if (venue.isNotBlank()) Row(Modifier.padding(end = if (fixedStubWidth != null) 22.dp else 0.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(15.dp).testTag("ticket-pin"), tint = accent)
            // Step 3's fixed stub leaves a narrow column: two lines at most, word breaks, end ellipsis (only an over-long single word is cut).
            Text(venue, Modifier.testTag("ticket-venue"), color = t.text, fontSize = 14.5.sp, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis, maxLines = 2)
        }
        if (screenLine.isNotBlank()) Text(screenLine, Modifier.testTag("ticket-screen"), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.5.sp)
        if (formatText != null) FormatBadge(formatText, format.orEmpty())
    })
}

/**
 * The format as a small pill: its logo followed by what the name adds to it ("HDR BY BARCO" -> Barco logo, "HDR"), else its display name. The words wrap
 * under the logo (up to two lines) when the pill is narrower than both; on one line they share the logo's baseline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormatBadge(text: String, raw: String) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg)
    val pill = Modifier.clip(RoundedCornerShape(6.dp)).background(t.text.copy(alpha = 0.12f))
    val name = FormatLogos.chipText(raw)
    val stacked = FormatLogos.forFormat(raw)?.stacked == true
    if (FormatLogos.forFormat(raw) != null) FlowRow(
        pill.clearAndSetSemantics { contentDescription = text; testTag = "ticket-format" }.padding(horizontal = 7.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (name.isEmpty()) FormatMarkAtHeight(raw, ink, if (stacked) 18.dp else 13.dp)
        else FormatMark(raw, ink, capHeightOf(11.5.sp), tileHeight = 13.dp, minHeight = if (stacked) 18.dp else 0.dp)
        if (name.isNotEmpty()) Text(
            name, Modifier.alignByBaseline().testTag("ticket-format-text"), color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
    else Text(
        text, pill.testTag("ticket-format").padding(horizontal = 7.dp, vertical = 4.dp), color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.4.sp,
    )
}
