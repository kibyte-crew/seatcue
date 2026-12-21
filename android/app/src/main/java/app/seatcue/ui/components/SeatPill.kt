package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.home.cardMuted
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/**
 * One picked seat: a 24 dp pill as wide as its label plus 10 dp each side, the 12 sp label centred on one line, accent tinted with a 1 dp accent border.
 * The overflow pill ([muted]) has a hairline border and no tint. Shared by the Home spotlight and the alert-details ticket.
 */
@Composable
internal fun SeatPill(id: String, description: String? = null, muted: Boolean = false) = SeatPill(id, { description }, muted)

/** [SeatPill] whose [description] is read late (semantics phase), for the overflow pill whose count is only known after layout. */
@Composable
internal fun SeatPill(id: String, description: () -> String?, muted: Boolean = false) {
    val t = LocalSeatCueTokens.current
    val color = if (muted) t.cardMuted() else Contrast.ensure(t.accent, t.bg)
    Box(
        Modifier.testTag("seat-crumb").semantics { description()?.let { contentDescription = it } }
            .height(24.dp).then(if (muted) Modifier else Modifier.background(color.copy(alpha = 0.14f), CircleShape))
            .border(1.dp, if (muted) t.hairline else color.copy(alpha = 0.6f), CircleShape).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            id, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp, maxLines = 1, softWrap = false,
            style = LocalTextStyle.current.copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)),
        )
    }
}

/** "1 more seat" / "N more seats": what the overflow pill stands for. */
private fun moreSeats(n: Int) = if (n == 1) "1 more seat" else "$n more seats"

/**
 * The picked seats as wrapping [SeatPill]s in at most [maxRows] rows. When they do not all fit, the muted "+N" pill ends the last row and
 * takes the place of as many pills as it needs, so it never starts another row. Widths are measured with the pill's own text style, so the
 * cut adapts to the available width and the font scale.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeatPillRows(seats: List<String>, modifier: Modifier = Modifier, maxRows: Int = 2) {
    val measurer = rememberTextMeasurer()
    val gap: Dp = 6.dp
    val density = LocalDensity.current
    // Not BoxWithConstraints: the card measures this column with intrinsics, which subcomposition does not support. The width arrives after the first layout.
    var avail by remember { mutableIntStateOf(0) }
    Box(modifier.onSizeChanged { avail = it.width }) {
        val gapPx = with(density) { gap.roundToPx() }
        val padPx = with(density) { 20.dp.roundToPx() + 1 }   // 10 dp each side, plus a pixel of safety against rounding
        val style = LocalTextStyle.current.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
        fun width(label: String) = measurer.measure(label, style, softWrap = false, maxLines = 1).size.width + padPx
        fun fits(widths: List<Int>): Boolean {
            var rows = 1; var used = 0
            for (w in widths) {
                if (used == 0) used = w else if (used + gapPx + w <= avail) used += gapPx + w else { rows++; used = w }
                if (rows > maxRows) return false
            }
            return true
        }
        if (avail == 0) return@Box
        val widths = seats.map(::width)
        val shown = if (fits(widths)) seats.size else (seats.size - 1 downTo 0).first { k -> fits(widths.take(k) + width("+${seats.size - k}")) || k == 0 }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            seats.take(shown).forEach { SeatPill(it) }
            if (shown < seats.size) (seats.size - shown).let { n -> SeatPill("+$n", moreSeats(n), muted = true) }
        }
    }
}
