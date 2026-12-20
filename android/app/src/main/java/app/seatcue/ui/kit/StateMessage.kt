package app.seatcue.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** Outlined pill with a leading [icon] (18 dp, 8 dp gap) in the text colour. [compact] = 36 dp tall, for inline rows; otherwise 48 dp. A disabled button ignores clicks and reports itself disabled; the caller dims it. */
@Composable
fun OutlinedKitButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false, enabled: Boolean = true) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg)
    Row(
        modifier.heightIn(min = if (compact) 36.dp else 48.dp).clip(CircleShape)
            .border(BorderStroke(1.5.dp, t.accent.copy(alpha = 0.3f)), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 14.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp).testTag("button-icon"))
        Spacer(Modifier.width(8.dp))
        Text(text, Modifier.opticalCentred(if (compact) 14.sp else 15.5.sp), color = ink, fontSize = if (compact) 14.sp else 15.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Empty / error / not-found state: [icon] in a soft glass circle, [title], one-line [body] and an optional [action], centred. [compact] drops the icon and tightens the padding (for a short viewport, e.g. above the keyboard). */
@Composable
fun StateMessage(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, compact: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val t = LocalSeatCueTokens.current
    Column(modifier.fillMaxWidth().padding(horizontal = SidePad + 11.dp, vertical = if (compact) 14.dp else 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!compact) Box(Modifier.size(64.dp).cardSurface(CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Contrast.ensure(t.text, t.bg), modifier = Modifier.size(28.dp))
        }
        Text(
            title, color = t.text, fontFamily = t.titleFamily, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = if (compact) 0.dp else 18.dp),
        )
        Text(body, color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (action != null) Box(Modifier.padding(top = if (compact) 12.dp else 22.dp)) { action() }
    }
}

/** Network / BookMyShow failure for a whole section. */
@Composable
fun ErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    StateMessage(SymbolIcons.CloudOff, "Couldn't reach BookMyShow", "Check your connection and try again.", modifier) {
        OutlinedKitButton("Retry", SymbolIcons.Refresh, onRetry)
    }
}

/** A movie search with no results; [onUseAsTyped] keeps [query] as the typed name. */
@Composable
fun NotFoundState(query: String, onUseAsTyped: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    StateMessage(SymbolIcons.MovieOff, "No movies match '$query'", "Not listed yet? You can still set an alert with the title as typed.", modifier, compact) {
        OutlinedKitButton("Use '$query' as typed", SymbolIcons.SearchOff, onUseAsTyped)
    }
}

/** Compact error row for a small section (e.g. "Couldn't load languages"). */
@Composable
fun InlineErrorRow(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Row(modifier.testTag("inline-error-row").fillMaxWidth().padding(horizontal = SidePad, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(SymbolIcons.CloudOff, contentDescription = null, tint = Contrast.ensure(t.muted, t.bg), modifier = Modifier.size(20.dp))
        Text(message, color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp, modifier = Modifier.padding(horizontal = 10.dp).weight(1f), maxLines = 2)
        OutlinedKitButton("Retry", SymbolIcons.Refresh, onRetry, compact = true)
    }
}
