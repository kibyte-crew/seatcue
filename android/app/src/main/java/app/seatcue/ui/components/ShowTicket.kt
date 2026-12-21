package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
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
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.floor
import kotlin.math.sqrt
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

/** The stub notch: a half-circle of this radius, joined to the straight edge by a fillet of [NOTCH_FILLET]. */
private val NOTCH_RADIUS = 7.dp
private val NOTCH_FILLET = 3.5.dp

/** Clear space between a notch and the nearest perforation dot. */
private val PERFORATION_MARGIN = 4.dp

/**
 * The y of each perforation dot's centre (px): dots of diameter [dot], nominally [gap] apart, confined to the span between the two notches
 * (from [margin] below the top notch's bottom to [margin] above the bottom one's top), a full dot at each end and the slack spread evenly.
 */
internal fun perforationDots(height: Float, notchRadius: Float, dot: Float, gap: Float, margin: Float): List<Float> {
    val start = effectiveNotchRadius(notchRadius, height) + margin
    val span = height - 2f * start
    val n = maxOf(2, floor((span - dot) / (dot + gap)).toInt() + 1)
    val pitch = (span - dot) / (n - 1)
    return List(n) { start + dot / 2f + it * pitch }
}

/** The notch radius actually cut: [notchRadius], but never more than a quarter of the ticket's [height]. */
internal fun effectiveNotchRadius(notchRadius: Float, height: Float): Float = minOf(notchRadius, height / 4f)

/**
 * The ticket outline as one path (all values px): a rounded rectangle with a half-circle of [notchRadius] bitten out of the top and bottom edges,
 * centred on [centerX]. Where the straight edge meets the notch the corner is rounded by a fillet arc of radius [fillet] (tangent to the edge and to
 * the notch circle), so the outline has no sharp point. The notch is capped at a quarter of the height; the fillet at half the notch.
 */
internal fun ticketPath(size: Size, centerX: Float, notchRadius: Float, fillet: Float, corner: Float): Path {
    val w = size.width
    val h = size.height
    val r = effectiveNotchRadius(notchRadius, h)
    val f = minOf(fillet, r / 2f)
    val dx = sqrt(r * r + 2f * r * f)      // fillet centre's horizontal distance from the notch centre
    val phi = Math.toDegrees(atan2(f, dx).toDouble()).toFloat()   // the fillet centre's elevation seen from the notch centre
    val fillSweep = 90f - phi
    val notchSweep = -(180f - 2f * phi)
    fun arc(path: Path, cx: Float, cy: Float, rad: Float, start: Float, sweep: Float) = path.arcTo(Rect(Offset(cx, cy), rad), start, sweep, false)
    return Path().apply {
        moveTo(corner, 0f)
        lineTo(centerX - dx, 0f)
        arc(this, centerX - dx, f, f, -90f, fillSweep)                 // fillet into the top notch
        arc(this, centerX, 0f, r, 180f - phi, notchSweep)              // the top notch, through its lowest point
        arc(this, centerX + dx, f, f, -180f + phi, fillSweep)          // fillet out of it
        lineTo(w - corner, 0f)
        arc(this, w - corner, corner, corner, -90f, 90f)
        lineTo(w, h - corner)
        arc(this, w - corner, h - corner, corner, 0f, 90f)
        lineTo(centerX + dx, h)
        arc(this, centerX + dx, h - f, f, 90f, fillSweep)              // bottom notch, right to left
        arc(this, centerX, h, r, -phi, notchSweep)
        arc(this, centerX - dx, h - f, f, phi, fillSweep)
        lineTo(corner, h)
        arc(this, corner, h - corner, corner, 90f, 90f)
        lineTo(0f, corner)
        arc(this, corner, corner, corner, 180f, 90f)
        close()
    }
}

/** The ticket outline: a rounded rectangle with a filleted half-circle bitten out of the top and bottom edges at [dividerX] (px); see [ticketPath]. */
internal class TicketShape(val dividerX: () -> Float, val notchRadius: Float, val corner: Float, val fillet: Float = 0f, val share: Float? = null) : Shape {
    constructor(dividerX: Float, notchRadius: Float, corner: Float, fillet: Float = 0f) : this({ dividerX }, notchRadius, corner, fillet)

    /** With a [share] the notch sits at that fraction of the width, read from the outline's own size: right in the first frame, nothing to measure. */
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(ticketPath(size, share?.let { (size.width * it).roundToInt().toFloat() } ?: dividerX(), notchRadius, fillet, corner))
}

/**
 * The stub, the zero-width divider and the right side in a row as tall as the taller of the two sides. The stub is exactly [STUB_SHARE] of the
 * row's width (the one width rule of every ticket), so its text wraps or shrinks instead of taking the row from the right side, which takes the rest.
 */
@Composable
private fun TicketRow(modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { measurables, constraints ->
    val (stub, divider, right) = measurables
    val dividerWidth = divider.maxIntrinsicWidth(0)
    val stubPlaceable = if (constraints.hasBoundedWidth) {
        val w = (constraints.maxWidth * STUB_SHARE).roundToInt()
        stub.measure(Constraints(minWidth = w, maxWidth = w))
    } else stub.measure(Constraints())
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
    compact: Boolean = false, selected: Boolean = false,
) {
    val t = LocalSeatCueTokens.current
    val density = LocalDensity.current
    var stubWidth by remember { mutableIntStateOf(0) }
    // The divider sits right after the stub; its middle is the notch centre.
    // Read when the outline is drawn, after the layout that measured the stub: right in the first frame, no recomposition.
    val notchR = with(density) { NOTCH_RADIUS.toPx() }
    val shape = TicketShape({ stubWidth + with(density) { 0.75.dp.toPx() } }, notchR, with(density) { 12.dp.toPx() }, with(density) { NOTCH_FILLET.toPx() }, STUB_SHARE)
    val second = t.primaryStops.lastOrNull() ?: t.accent
    val line = t.accent.copy(alpha = 0.22f)
    val dots = if (t.isDark) Color.White.copy(alpha = 0.4f) else t.text.copy(alpha = 0.3f)
    val pad = if (compact) PaddingValues(horizontal = 12.dp, vertical = 8.dp) else PaddingValues(horizontal = 15.dp, vertical = 12.dp)
    val stubPad = PaddingValues(horizontal = 12.dp, vertical = pad.calculateTopPadding())
    TicketRow(
        modifier.fillMaxWidth().testTag(tag).clearAndSetSemantics { contentDescription = description }
            .background(Brush.linearGradient(listOf(t.accent.copy(alpha = 0.12f), second.copy(alpha = 0.10f))), shape).border(if (selected) 2.dp else 1.dp, if (selected) Contrast.ensure(t.text, t.bg) else line, shape),
    ) {
        Column(
            Modifier.testTag("ticket-stub").onSizeChanged { stubWidth = it.width }.padding(stubPad),
            content = stub,
        )
        // The divider has no width: the dots sit on the stub's right edge, the notch centre.
        Box(Modifier.width(0.dp).drawBehind {
            val x = size.width / 2f
            val dot = 2.5.dp.toPx()
            val ys = perforationDots(size.height, notchR, dot, 5.dp.toPx(), PERFORATION_MARGIN.toPx())
            // Round dots between the two notches; the clip is a safety net, nothing is ever drawn above or below the ticket.
            clipRect(left = -dot, top = 0f, right = dot, bottom = size.height) { ys.forEach { drawCircle(dots, dot / 2f, Offset(x, it)) } }
        })
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(4.dp), content = right)
    }
}

/**
 * The show as a cinema ticket (mock `show-info-options.html` option B plus the owner's pin and "in N" tag): time, date and the
 * amber tag on the stub; a perforated divider; pin + venue, screen and the format on the right. One TalkBack description.
 * [compact] is the small row of alert details: no "in N" tag and no format badge, and [note] ("checked 40 s ago")
 * after the screen. The stub is always [STUB_SHARE] of the ticket; [stubScale] sizes its text (the match screen's big ticket). [clearOfTick] (step 3 only)
 * keeps the venue line clear of the selected tick.
 */
@Composable
fun ShowTicket(startsAt: Instant, venueName: String, screen: String, format: String?, now: () -> Instant, modifier: Modifier = Modifier,
    compact: Boolean = false, note: String? = null, selected: Boolean = false, clearOfTick: Boolean = false, stubScale: Float = 1f,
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
    TicketFrame(description, "ticket", modifier, compact = compact, selected = selected, stub = {
        val time = TIME.format(at)
        val clock = time.substringBeforeLast(' ')
        FitStubText(
            { k -> buildAnnotatedString { append(clock); withStyle(SpanStyle(fontSize = 11.sp * stubScale * k, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)) { append(time.removePrefix(clock)) } } },
            Modifier.testTag("ticket-time"), baseSize = 20.sp * stubScale, color = accent, fontFamily = t.titleFamily, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, oneLine = true,
        )
        // One line ("Mon 21 Dec"), shrunk a little to fit the quarter-width stub rather than wrapped into two lines with a gap between them.
        FitStubText(
            { AnnotatedString(DATE.format(at)) },
            Modifier.padding(top = 3.dp).testTag("ticket-date"), baseSize = 11.5.sp * stubScale, color = Contrast.ensure(t.text, t.bg), oneLine = true,
        )
        if (tag != null) FitStubText(
            { AnnotatedString(tag) }, Modifier.padding(top = 6.dp).testTag("ticket-tag").clip(RoundedCornerShape(12.dp)).background(t.warning.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 3.dp),
            baseSize = 11.sp * stubScale, color = Contrast.ensure(t.warning, t.bg), fontWeight = FontWeight.Bold, oneLine = true,
        )
    }, right = {
        if (venue.isNotBlank()) Row(Modifier.padding(end = if (clearOfTick) 22.dp else 0.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(15.dp).testTag("ticket-pin"), tint = accent)
            // Step 3's fixed stub leaves a narrow column: two lines at most, word breaks, end ellipsis (only an over-long single word is cut).
            Text(venue, Modifier.testTag("ticket-venue"), color = t.text, fontSize = 14.5.sp, lineHeight = 19.sp, overflow = TextOverflow.Ellipsis, maxLines = 2)
        }
        if (screenLine.isNotBlank()) Text(screenLine, Modifier.testTag("ticket-screen"), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.5.sp)
        if (formatText != null) FormatBadge(formatText, format.orEmpty())
    })
}

/** The ticket's stub is exactly this share of its width; the right part has the rest. */
internal const val STUB_SHARE = 0.30f

/**
 * Stub text in the narrow stub: wraps at spaces and, when a single word (or a one-line [oneLine] tag) is still wider than the stub, shrinks in 6 % steps
 * (down to exactly 60 %) instead of clipping. [build] makes the text for the current shrink factor, so spans scale with it. The factor is chosen in one
 * measure pass (the largest that fits the width it is given), so the first frame is already right and it grows back when the room or the text allows.
 */
@Composable
private fun FitStubText(
    build: (Float) -> AnnotatedString, modifier: Modifier, baseSize: TextUnit, color: Color, fontFamily: FontFamily? = null, fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified, oneLine: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current.merge(TextStyle(color = color, fontFamily = fontFamily, fontWeight = fontWeight, letterSpacing = letterSpacing))
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    val plain = build(1f).text
    Layout(
        modifier.semantics { text = AnnotatedString(plain); getTextLayoutResult { r -> laidOut?.let { r.add(it) } != null } }
            .drawBehind { laidOut?.let { drawText(it, color) } },
    ) { _, c ->
        val fitted = stubFitFactors().firstNotNullOfOrNull { k ->
            measurer.measure(
                build(k), base.copy(fontSize = baseSize * k), softWrap = !oneLine, maxLines = if (oneLine) 1 else 2, constraints = Constraints(maxWidth = c.maxWidth),
            ).takeIf { !it.breaksAWord() }
        } ?: measurer.measure(
            build(STUB_FIT_FLOOR), base.copy(fontSize = baseSize * STUB_FIT_FLOOR), softWrap = !oneLine, maxLines = if (oneLine) 1 else 2, constraints = Constraints(maxWidth = c.maxWidth),
        )
        // Assigned on placement only: intrinsic queries run this block too, with other widths, and must not leave their layout behind.
        layout(
            c.constrainWidth(fitted.size.width), c.constrainHeight(fitted.size.height),
            mapOf(FirstBaseline to fitted.firstBaseline.roundToInt(), LastBaseline to fitted.lastBaseline.roundToInt()),
        ) { laidOut = fitted }
    }
}

private const val STUB_FIT_FLOOR = 0.6f

/** The shrink factors tried in order: 1, then 6 % smaller each step, ending exactly at [STUB_FIT_FLOOR]. */
internal fun stubFitFactors(): Sequence<Float> = generateSequence(1f) { if (it <= STUB_FIT_FLOOR) null else maxOf(STUB_FIT_FLOOR, it * 0.94f) }

/** True when the text does not fit as it is: wider than its box, clipped below, or a line broken inside a word (a break not at a space). */
private fun TextLayoutResult.breaksAWord(): Boolean {
    val s = layoutInput.text.text
    return didOverflowWidth || didOverflowHeight || (0 until lineCount - 1).any { i -> getLineEnd(i).let { it < s.length && s[it - 1] != ' ' && s[it] != ' ' } }
}

/** A baseline of this placeable, or its height when the line is [AlignmentLine.Unspecified] (intrinsic / natural-size queries): never Int.MIN_VALUE in the maths. */
private fun Placeable.baselineOr(line: AlignmentLine): Int = this[line].let { if (it == AlignmentLine.Unspecified) height else it }

/** The words' text style: the theme's current style (font family, line height) with only the line-height trim and alignment changed. */
@Composable
@ReadOnlyComposable
internal fun formatWordsStyle(): TextStyle = LocalTextStyle.current.copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))

/** The gap from the badge's top to the top of its first row's visible glyphs, and from its last row's baseline to its bottom: equal. */
private val FORMAT_BADGE_INK_GAP = 7.dp

/**
 * The format as a small pill: its logo followed by what the name adds to it ("HDR BY BARCO" -> Barco logo, "HDR"), else its display name. The words wrap
 * under the logo (up to two lines) when the pill is narrower than both; on one line logo and words share one centre line. What the eye measures is
 * ink, not boxes: the gap from the pill's top to the first row's visible top (the logo's cap line, or the words' cap line) equals the gap from the
 * last row's baseline to the pill's bottom ([FORMAT_BADGE_INK_GAP] each; descenders may hang into the lower one).
 */
@Composable
internal fun FormatBadge(text: String, raw: String) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg)
    val pill = Modifier.clip(RoundedCornerShape(6.dp)).background(t.text.copy(alpha = 0.12f))
    val name = FormatLogos.chipText(raw)
    val stacked = FormatLogos.forFormat(raw)?.stacked == true
    val capHeight = capHeightOf(11.5.sp)
    if (FormatLogos.forFormat(raw) != null) {
        val markHeight = if (name.isEmpty()) (if (stacked) 18.dp else 13.dp) else formatMarkHeight(raw, capHeight, 13.dp, if (stacked) 18.dp else 0.dp, Dp.Infinity)
        val capTop = FormatLogos.capTopOf(raw)
        val markBaseline = FormatLogos.baselineOf(raw)
        Layout(
            content = {
                FormatMarkAtHeight(raw, ink, markHeight, Modifier.testTag("ticket-format-mark"))
                if (name.isNotEmpty()) Text(
                    name, Modifier.testTag("ticket-format-text"), color = ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp,
                    lineHeight = 14.sp, style = formatWordsStyle(),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = pill.clearAndSetSemantics { contentDescription = text; testTag = "ticket-format" }.padding(horizontal = 7.dp),
        ) { measurables, constraints ->
            val gap = 5.dp.roundToPx()
            val rowGap = 2.dp.roundToPx()
            val edge = FORMAT_BADGE_INK_GAP.roundToPx()
            val loose = Constraints(maxWidth = constraints.maxWidth)
            val mark = measurables[0].measure(loose)
            val words = measurables.getOrNull(1)?.measure(loose)
            val markInkTop = (mark.height * capTop).roundToInt()
            val markBase = (mark.height * markBaseline).roundToInt()
            var markY = 0
            var wordsY = 0
            val inkTop: Int
            val lastBase: Int
            var bottomMin = 0   // a lone logo's caption may hang below its baseline; the pill never clips it
            var width = mark.width
            var wordsX = 0
            if (words == null) {
                inkTop = markInkTop; lastBase = markBase; bottomMin = mark.height
            } else {
                val wordsCapTop = words.baselineOr(FirstBaseline) - capHeight.roundToPx()
                if (mark.width + gap + words.width <= constraints.maxWidth) {
                    val rowH = maxOf(mark.height, words.height)
                    markY = (rowH - mark.height) / 2; wordsY = (rowH - words.height) / 2
                    inkTop = minOf(markY + markInkTop, wordsY + wordsCapTop)
                    width = mark.width + gap + words.width
                    wordsX = mark.width + gap
                } else {
                    wordsY = mark.height + rowGap
                    inkTop = markInkTop
                    width = maxOf(mark.width, words.width)
                }
                lastBase = wordsY + words.baselineOr(LastBaseline)
            }
            val top = edge - inkTop
            val height = maxOf(top + lastBase + edge, top + bottomMin)
            layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {
                mark.placeRelative(0, top + markY)
                words?.placeRelative(wordsX, top + wordsY)
            }
        }
    }
    else Text(
        text, pill.testTag("ticket-format").padding(horizontal = 7.dp).paddingFromBaseline(top = FORMAT_BADGE_INK_GAP + capHeight, bottom = FORMAT_BADGE_INK_GAP), color = ink, fontSize = 11.5.sp,
        fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp,
    )
}
