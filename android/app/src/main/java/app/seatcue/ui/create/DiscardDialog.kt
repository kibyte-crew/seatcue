package app.seatcue.ui.create

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

private const val TITLE = "Discard this alert?"

/**
 * "Discard this alert?": asked when the user leaves the first step with something chosen. A real dialog window (focus stays in it, TalkBack and the
 * keyboard cannot reach the screen behind, Back keeps editing), drawn in the theme (card surface, 24 dp corners, a hairline, "Discard" in the failure
 * colour) rather than as the stock dialog. The dim is the dialog window's own (this draws no scrim, or the two would stack); it is not a control: a tap on
 * it keeps editing, but it has no name or role of its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscardDialog(onKeepEditing: () -> Unit, onDiscard: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onKeepEditing, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(
            Modifier.fillMaxSize().testTag("discard-dialog")
                .pointerInput(Unit) { detectTapGestures { onKeepEditing() } }
                .padding(horizontal = SidePad + 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.testTag("discard-card").semantics { paneTitle = TITLE }.background(t.bg, shape).background(t.card, shape).border(1.dp, t.hairline, shape)
                    .pointerInput(Unit) { detectTapGestures { } }   // a tap on the card is not a tap on the dim
                    .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
            ) {
                Text(TITLE, Modifier.semantics { heading() }, color = t.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("Your movie, theatres and dates will be lost.", Modifier.padding(top = 8.dp, bottom = 12.dp, end = 8.dp), color = Contrast.ensure(t.muted, t.bg), fontSize = 14.sp)
                // side by side when they fit, the second under the first when they don't (large text)
                FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), verticalArrangement = Arrangement.Center) {
                    DialogButton("Keep editing", Contrast.ensure(t.accent, t.bg), "discard-keep", onKeepEditing)
                    DialogButton("Discard", Contrast.ensure(t.failure, t.bg), "discard-confirm", onDiscard)
                }
            }
        }
    }
}

@Composable
private fun DialogButton(label: String, colour: Color, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = colour, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}
