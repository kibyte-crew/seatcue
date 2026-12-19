package app.seatcue.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.seatcue.ui.kit.PrimaryCta
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** "Samsung: Settings > Battery > ... > add SeatCue." as its path segments ("Settings", "Battery", ..., "Add SeatCue"); the wording is the tip's own. */
internal fun brandSteps(item: SetupItem): List<String> =
    item.label.substringAfter(':').trim().removeSuffix(".").split(" > ").map { it.trim().replaceFirstChar(Char::uppercase) }

internal fun brandReason(item: SetupItem) = "${item.label.substringBefore(':')} can stop apps in the background; adding SeatCue keeps alerts on time."

/**
 * The checklist row's explanation: a one-line title (no repeat in the body), the reason, the optional path as numbered steps with "›" between them,
 * a primary action when there is one to take, and a text "Got it".
 */
@Composable
internal fun SetupExplainDialog(
    title: String, reason: String, steps: List<String>, primaryLabel: String?, primaryTag: String,
    onPrimary: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier.padding(horizontal = 16.dp).widthIn(max = 400.dp), shape = RoundedCornerShape(28.dp), color = t.bg,
            border = BorderStroke(1.dp, t.hairline),
        ) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)) {
                Text(title, color = t.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("setup-explain-title"))
                Spacer(Modifier.height(10.dp))
                Text(reason, color = muted, fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.testTag("setup-explanation"))
                if (steps.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    steps.forEachIndexed { i, step ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(t.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                step, color = t.text, fontSize = 15.sp, modifier = Modifier.weight(1f),
                                fontWeight = if (i == steps.lastIndex) FontWeight.Bold else FontWeight.Normal,
                            )
                            if (i < steps.lastIndex) Text("›", color = muted, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                if (primaryLabel != null) Box(Modifier.testTag(primaryTag)) {
                    PrimaryCta(primaryLabel, true, onPrimary, SymbolIcons.OpenInNew, height = 48.dp)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onClose, Modifier.align(Alignment.CenterHorizontally).testTag("explain-close")) {
                    Text("Got it", color = t.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
