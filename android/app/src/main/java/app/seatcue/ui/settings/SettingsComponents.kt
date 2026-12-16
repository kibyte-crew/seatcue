package app.seatcue.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.GlassSurface
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.HazeState

/** The shared frame of every settings-style screen: living background (also the glass blur source), back arrow, title, scrolling body. */
@Composable
fun SettingsScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val haze = remember { HazeState() }
    CompositionLocalProvider(LocalHazeState provides haze) {
        Box(Modifier.fillMaxSize()) {
            AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "‹", Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onBack).padding(horizontal = 14.dp, vertical = 2.dp)
                            .semantics { contentDescription = "Back" },
                        color = t.text, fontSize = 28.sp,
                    )
                    Text(title, color = t.text, style = MaterialTheme.typography.headlineSmall)
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
                )
            }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 4.dp, top = 8.dp), color = LocalSeatCueTokens.current.muted, fontSize = 11.sp, letterSpacing = 1.2.sp)
}

/** A glass card whose rows are stacked with a little air between them. */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassSurface(modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content) }
}

/** Title with its helper line; a disabled control shows [reason] in place of the helper ("Frost theme only"). */
@Composable
fun RowLabel(title: String, subtitle: String?, reason: String?, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Column(modifier) {
        Text(title, color = t.text, fontSize = 15.sp)
        val line = reason ?: subtitle
        if (line != null) Text(line, color = if (reason != null) t.warning else t.muted, fontSize = 12.sp)
    }
}

@Composable
fun ToggleRow(
    title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, tag: String, reason: String? = null,
) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val enabled = reason == null
    Row(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f), verticalAlignment = Alignment.CenterVertically) {
        RowLabel(title, subtitle, reason, Modifier.weight(1f))
        Switch(
            checked, { Haptics.tick(view); onChange(it) }, Modifier.testTag(tag), enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.bg),
        )
    }
}

/** A row of mutually exclusive pills. [tag] prefixes each pill's test tag: `<tag>-<label>`. */
@Composable
fun <T> ChoiceRow(
    title: String, subtitle: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, tag: String, reason: String? = null,
) {
    val enabled = reason == null
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RowLabel(title, subtitle, reason)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) -> Pill(label, value == selected, enabled, Modifier.testTag("$tag-$label")) { onSelect(value) } }
        }
    }
}

@Composable
fun Pill(label: String, selected: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    Text(
        label,
        modifier.clip(RoundedCornerShape(50))
            .background(if (selected) t.accent.copy(alpha = 0.22f) else t.pillSecondaryBg)
            .selectable(selected, enabled, Role.RadioButton) { Haptics.tick(view); onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (selected) t.accent else t.pillSecondaryText, fontSize = 13.sp,
    )
}

/** The theme's primary action: its gradient, its on-primary text. Dimmed and inert when [enabled] is false. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    Text(
        text,
        modifier.alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(50)).background(t.primaryBrush)
            .clickable(enabled, role = Role.Button) { Haptics.tick(view); onClick() }.padding(horizontal = 22.dp, vertical = 12.dp),
        color = t.onPrimary, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    )
}
