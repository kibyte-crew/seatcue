package app.seatcue.ui.create

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.MockChip
import app.seatcue.ui.kit.icons.SymbolIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.watch.WatchEngine
import app.seatcue.data.Intervals
import app.seatcue.ui.components.FormatLogos
import app.seatcue.ui.kit.HairlineCard
import app.seatcue.ui.kit.SectionLabel
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** The "Right now" value for a live check; the row label already says "right now". */
internal fun reviewLiveValue(shows: Int, coverage: Coverage?): String =
    (if (shows == 1) "1 show live" else "$shows shows live") + (coverage?.let { " (${it.checked} of ${it.total} theatre-dates checked)" } ?: "")

/** How many open seats the "open right now" line names before it says "+N". */
private const val OPEN_SEATS_NAMED = 6

/** The muted line under "Right now" when seats the alert is about are open already: they do not ring, so the owner is told to book them. */
internal fun reviewOpenValue(open: OpenNow): String = when (open) {
    OpenNow.AnySeat -> "Seats are open right now — book them on BookMyShow"
    is OpenNow.Marked -> {
        val more = open.seats.size - OPEN_SEATS_NAMED
        val named = open.seats.take(OPEN_SEATS_NAMED).joinToString(", ") + if (more > 0) " +$more" else ""
        if (open.seats.size == 1) "$named is open right now — book it on BookMyShow" else "$named are open right now — book them on BookMyShow"
    }
}

/** The muted line under the sentence when Together is on and the marked seats can never form a group of the size asked for. */
internal const val REVIEW_CANNOT_SIT_TOGETHER = "These marked seats can't sit together — pick seats in one row or turn off Together"

/** The muted line under "Right now" for an "Any matching show" alert whose shows are already listed: their open seats are the baseline and do not ring. */
internal const val REVIEW_ALREADY_OPEN = "Seats already open in these shows won't ring. Book them now if they suit you."

private fun every(ms: Long) = if (ms % 60_000 == 0L && ms >= 120_000) "every ${ms / 60_000} min" else "every ${ms / 1000} s"

/** Value of the "Then watching seats" row; the cap is the real one the watcher applies. */
internal fun reviewWatchingValue(intervals: Intervals) = "${every(intervals.seatMs)} · up to ${WatchEngine.MAX_WATCHED} shows"

/** The sentence the alert will be saved as, the format-fit warnings, the Stage 1 "already open" result, and how and how often it will watch (mock "Review"). */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun ReviewStep(state: CreateState, intervals: Intervals, ntfyTopic: String?, onEdit: (Step) -> Unit = {}) {
    val t = LocalSeatCueTokens.current
    val d = state.draft
    val spec = d.toSpec()
    val muted = Contrast.ensure(t.muted, t.bg)
    HairlineCard {
        val accent = Contrast.ensure(t.accent, t.bg)
        Text(
            spec?.let { if (t.mono) ReviewSentence.annotated(it, d.theatreNames, t.text, plain = muted) else ReviewSentence.annotated(it, d.theatreNames, accent) } ?: androidx.compose.ui.text.AnnotatedString("Something is missing: go back and finish the earlier steps."),
            Modifier.padding(21.dp).testTag("review-sentence"), color = t.text, fontFamily = t.titleFamily, fontWeight = FontWeight.SemiBold, fontSize = 21.4.sp, lineHeight = 31.sp,
        )
        // Jump-back chips: each returns to the step that sets that part of the sentence (dates are set with the theatres).
        FlowRow(
            Modifier.padding(start = 21.dp, end = 21.dp, bottom = 18.dp).testTag("review-chips"),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Movie" to Step.MOVIE, "Theatres" to Step.THEATRES, "Dates" to Step.THEATRES, "Seats" to Step.SEATS).forEach { (label, step) ->
                MockChip(
                    label, selected = false, onClick = { onEdit(step) }, action = true, modifier = Modifier.testTag("review-chip-${label.lowercase()}"),
                    accessibleName = "Edit $label",
                    leading = { Icon(SymbolIcons.Edit, null, Modifier.size(16.dp).testTag("review-chip-${label.lowercase()}-icon"), tint = Contrast.ensure(t.muted, t.bg)) },
                )
            }
        }
    }
    val format = d.format
    if (format != null && d.fixedShow == null) {
        val shown = FormatLogos.displayName(format)
        val missing = state.formatFit(format).notListing
        d.theatres.filter { it.code in missing }.forEach {
            val warn = t.warning
            Row(
                Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, top = 12.dp).testTag("format-fit-callout")
                    .cardSurface(RoundedCornerShape(18.dp), edge = warn.copy(alpha = 0.45f)).background(warn.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SymbolIcons.Warning, null, Modifier.size(20.dp).testTag("format-fit-icon"), tint = warn)
                Spacer(Modifier.width(14.dp))
                Text(
                    "${it.name} hasn't listed $shown, so it rings there only if $shown shows appear.",
                    Modifier.testTag("format-fit-line"), color = Contrast.ensure(t.text, t.bg), fontSize = 14.5.sp,
                )
            }
        }
    }
    val seats = spec?.seats
    val picked = seats?.pickedSeatIds
    val layout = state.layout
    if (seats != null && seats.together && seats.count > 1 && picked != null && layout != null && d.fixedShow != null && !SeatSelection.canSitTogether(layout, picked, seats.count)) {
        Text(
            REVIEW_CANNOT_SIT_TOGETHER, Modifier.padding(start = SidePad, end = SidePad, top = 9.dp).testTag("review-together-hint"), color = muted, fontSize = 14.5.sp,
        )
    }
    Column(Modifier.padding(top = 12.dp)) {
        when (val r = state.review) {
            ReviewCheck.Idle, ReviewCheck.Checking -> SkeletonCard(Modifier.padding(horizontal = SidePad, vertical = 7.dp).testTag("skeleton"))
            is ReviewCheck.Live -> KvRow(
                "Right now",
                reviewLiveValue(r.shows, state.reviewCoverage),
                valueColor = t.accent, tag = "review-check", icon = SymbolIcons.Schedule, iconTag = "review-icon-now",
            )
            ReviewCheck.None -> KvRow(
                "Right now",
                state.reviewCoverage?.let { "No shows yet in the ${it.checked} theatre-dates checked (of ${it.total}) — we'll keep checking" } ?: "No shows yet, we'll keep checking",
                tag = "review-check", icon = SymbolIcons.Schedule, iconTag = "review-icon-now",
            )
            ReviewCheck.Failed -> KvRow("Right now", "Couldn't check, we'll keep trying", valueColor = t.warning, tag = "review-check", icon = SymbolIcons.Schedule, iconTag = "review-icon-now")
        }
        state.reviewOpen?.let {
            Text(
                reviewOpenValue(it), Modifier.padding(start = SidePad, end = SidePad, top = 9.dp, bottom = 3.dp).testTag("review-open"), color = muted, fontSize = 14.5.sp,
            )
        }
        if (state.review is ReviewCheck.Live && d.fixedShow == null && d.watchSeats) {
            Text(
                REVIEW_ALREADY_OPEN, Modifier.padding(start = SidePad, end = SidePad, top = 9.dp, bottom = 3.dp).testTag("review-already-open"), color = muted, fontSize = 14.5.sp,
            )
        }
        KvRow("Waiting for shows", every(intervals.stage1Ms), icon = SymbolIcons.HourglassEmpty, iconTag = "review-icon-waiting")
        if (d.watchSeats) {
            KvRow("Then watching seats", reviewWatchingValue(intervals), icon = SymbolIcons.EventSeat, iconTag = "review-icon-seats")
            KvRow("Seat alert", "Alarm, rings until dismissed", icon = SymbolIcons.Alarm, iconTag = "review-icon-seat-alert")
        }
        KvRow("Format alert", "Notification", icon = SymbolIcons.Notifications, iconTag = "review-icon-format-alert")
        ntfyTopic?.let { KvRow("Also sent to", "ntfy topic $it", icon = SymbolIcons.Notifications, iconTag = "review-icon-ntfy") }
    }
    Text(
        "If BookMyShow is down, the alert is saved and keeps checking", Modifier.padding(start = SidePad, end = SidePad, top = 12.dp), color = muted, fontSize = 13.sp,
    )
    if (state.saveFailed) Notice("Couldn't save the alert. Try again.", Modifier.padding(horizontal = SidePad, vertical = 12.dp))
}

/**
 * One mock `.kv` row: muted key at the start, bold value at the end, a hairline under it. Both wrap (as the mock: "Then watching / seats" beside
 * "every 60 s · up to 5 / shows") and nothing is ellipsized. When both fit on a line each takes its natural width, the value at the end; otherwise
 * the key keeps at least 40% of the row (or what the value leaves it) and the value takes the rest, every line of it flush with the row's right edge.
 */
@Composable
internal fun KvRow(
    label: String, value: String, valueColor: androidx.compose.ui.graphics.Color? = null, tag: String? = null, icon: ImageVector? = null, iconTag: String? = null,
) {
    val t = LocalSeatCueTokens.current
    val line = t.hairline
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SidePad).drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(vertical = 7.6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
    if (icon != null) {
        Icon(icon, null, Modifier.size(20.dp).then(if (iconTag != null) Modifier.testTag(iconTag) else Modifier), tint = Contrast.ensure(t.muted, t.bg))
        Spacer(Modifier.width(14.dp))
    }
    Layout(
        {
            Text(label, color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp, style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading))
            Text(
                value, Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier),
                color = Contrast.ensure(valueColor ?: t.text, t.bg), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End,
                // Balanced lines: a wrapped value splits in two halves ("every 60 s · / up to 5 shows"), never a lone last word.
                style = LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
            )
        },
        Modifier.weight(1f),
    ) { ms, c ->
        val gap = 12.dp.roundToPx()
        val w = c.maxWidth
        val keyNat = ms[0].maxIntrinsicWidth(Int.MAX_VALUE)
        val valueNat = ms[1].maxIntrinsicWidth(Int.MAX_VALUE)
        val keyW = if (keyNat + gap + valueNat <= w) keyNat else minOf(keyNat, maxOf((w * 0.4f).toInt(), w - gap - valueNat))
        val valueW = minOf(valueNat, w - gap - keyW)
        val key = ms[0].measure(Constraints(maxWidth = keyW))
        val value = ms[1].measure(Constraints(maxWidth = valueW))
        val h = maxOf(key.height, value.height)
        layout(w, h) {
            key.placeRelative(0, (h - key.height) / 2)
            value.placeRelative(w - value.width, (h - value.height) / 2)
        }
    }
    }
}
