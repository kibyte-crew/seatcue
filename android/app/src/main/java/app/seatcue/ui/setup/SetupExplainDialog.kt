package app.seatcue.ui.setup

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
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
    // The mock's lifted dialog: Frost dark is #1E2128 with muted #AAB1BC; light mode lifts to white over the scrim. The inset panel and dividers are white (dark) or black (light) at 6 / 7 %.
    val fill = if (t.isDark) Color(0xFF1E2128) else Color.White
    val muted = Contrast.ensure(if (t.isDark) Color(0xFFAAB1BC) else t.muted, fill)
    val wash = if (t.isDark) Color.White else Color.Black
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0.62f)
        Surface(
            modifier.padding(horizontal = 23.dp).widthIn(max = 400.dp), shape = RoundedCornerShape(33.dp), color = fill,
            shadowElevation = 24.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 23.dp, end = 23.dp, top = 25.dp, bottom = 15.dp)) {
                Text(title, color = t.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("setup-explain-title"))
                Spacer(Modifier.height(8.dp))
                Text(reason, color = muted, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.testTag("setup-explanation"))
                if (steps.isNotEmpty()) {
                    Spacer(Modifier.height(15.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(wash.copy(alpha = 0.06f)).padding(horizontal = 15.dp, vertical = 5.dp)) {
                        steps.forEachIndexed { i, step ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(wash.copy(alpha = 0.07f)))
                            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(23.dp).clip(CircleShape).background(wash.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", color = t.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(12.6.dp))
                                Text(
                                    step, color = t.text, fontSize = 14.5.sp, modifier = Modifier.weight(1f),
                                    fontWeight = if (i == steps.lastIndex) FontWeight.Medium else FontWeight.Normal,
                                )
                                if (i < steps.lastIndex) Text("›", color = muted, fontSize = 19.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                if (primaryLabel != null) Box(Modifier.fillMaxWidth().testTag(primaryTag)) {
                    PrimaryCta(primaryLabel, true, onPrimary, SymbolIcons.OpenInNew, height = 48.dp)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onClose, Modifier.align(Alignment.CenterHorizontally).testTag("explain-close")) {
                    Text("Got it", color = t.text, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
