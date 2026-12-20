package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.AlertStatus
import app.seatcue.ui.kit.opticalCentred
import app.seatcue.ui.motion.BreathingDot
import app.seatcue.ui.motion.shakeOnce
import app.seatcue.ui.motion.shimmer
import app.seatcue.ui.theme.LocalSeatCueTokens

fun statusLabel(status: AlertStatus) = when (status) {
    AlertStatus.WAITING_FOR_SHOWS -> "Waiting"
    AlertStatus.WATCHING_SEATS -> "Watching"
    AlertStatus.MATCH_FOUND -> "Match found"
    AlertStatus.PAUSED -> "Paused"
    AlertStatus.FAILING -> "Trouble"
    AlertStatus.STOPPED -> "Stopped"
    AlertStatus.ENDED -> "Ended"
}

/** MATCH_FOUND wears the primary brush, FAILING the failure colour, everything else the secondary pill colours. */
@Composable
fun StatusPill(status: AlertStatus, text: String, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(50)
    val (bg, fg) = when (status) {
        AlertStatus.MATCH_FOUND -> Modifier.background(t.primaryBrush, shape) to t.onPrimary
        AlertStatus.FAILING -> Modifier.background(t.failure.copy(alpha = 0.16f).compositeOver(t.bg), shape) to t.failure
        else -> Modifier.background(t.pillSecondaryBg.compositeOver(t.bg), shape) to t.pillSecondaryText
    }
    // Breathing dot while Watching, a shimmer sweep on Match found, one gentle shake when it turns Failing.
    Row(
        modifier.shakeOnce(status == AlertStatus.FAILING).shimmer(status == AlertStatus.MATCH_FOUND, sheen = Color.White.copy(alpha = 0.4f))
            .then(bg).padding(horizontal = 10.dp, vertical = 6.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status == AlertStatus.WATCHING_SEATS) { BreathingDot(fg); Spacer(Modifier.width(6.dp)) }
        Text(text, Modifier.opticalCentred(11.sp), color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, maxLines = 1)
    }
}
