package app.seatcue.ui.create

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/**
 * "Discard this alert?": asked when the user leaves the first step with something chosen. Drawn in the theme (card surface, 24 dp corners, a hairline,
 * "Discard" in the failure colour) rather than as the stock dialog; it sits over the whole screen with a dim behind it, and Back or a tap on the dim keeps editing.
 */
@Composable
internal fun DiscardDialog(onKeepEditing: () -> Unit, onDiscard: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(24.dp)
    BackHandler(onBack = onKeepEditing)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).testTag("discard-dialog")
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onKeepEditing)
            .padding(horizontal = SidePad + 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.semantics { paneTitle = "Discard this alert?" }
                .background(t.bg, shape).background(t.card, shape).border(1.dp, t.hairline, shape)
                // swallows taps so the card is not the dim
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 10.dp),
        ) {
            Text("Discard this alert?", color = t.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Text("Your movie, theatres and dates will be lost.", Modifier.padding(top = 8.dp, bottom = 12.dp, end = 8.dp), color = Contrast.ensure(t.muted, t.bg), fontSize = 14.sp)
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                DialogButton("Keep editing", Contrast.ensure(t.accent, t.bg), "discard-keep", onKeepEditing)
                DialogButton("Discard", Contrast.ensure(t.failure, t.bg), "discard-confirm", onDiscard)
            }
        }
    }
}

@Composable
private fun DialogButton(label: String, colour: Color, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = colour, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}
