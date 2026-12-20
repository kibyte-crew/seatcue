package app.seatcue.ui.settings

import app.seatcue.ui.kit.opticalPadding
import app.seatcue.ui.kit.opticalCentred
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.topFadeEdge
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens

// Mock spec "Settings -> Appearance" geometry (k = 1.44): group margin 17.3, radius 23, row padding 13 / 15.8, text 15.1 / 12.2.
internal val GroupSide = 17.3.dp
private val GroupShape = RoundedCornerShape(23.dp)

/** The shared frame of every settings-style screen: the glow, a muted "‹ <backLabel>" line, the title, then the scrolling body. */
@Composable
fun SettingsScaffold(title: String, onBack: () -> Unit, backLabel: String = "‹ Settings", content: @Composable ColumnScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                backLabel, color = Contrast.ensure(t.muted, t.bg), fontSize = 15.8.sp, maxLines = 1,
                modifier = Modifier.padding(start = 9.2.dp, top = 6.dp).testTag("back").clip(CircleShape).clickable(role = Role.Button, onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
            Text(
                title, color = t.text, fontFamily = t.titleFamily, fontSize = 28.8.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.9.dp, bottom = 11.5.dp).testTag("settings-title"),
            )
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f).fillMaxWidth().topFadeEdge(16.dp) { scroll.value > 0 }.verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp), content = content)
        }
    }
}

/** UPPERCASE label above a group. */
@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(), Modifier.padding(start = 20.dp, end = 20.dp, top = 11.5.dp, bottom = 8.6.dp),
        color = Contrast.ensure(LocalSeatCueTokens.current.muted, LocalSeatCueTokens.current.bg), fontSize = 12.2.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp,
    )
}

/** Collects the rows of a [GroupCard]; [GroupCard] puts a hairline between neighbours and none after the last. */
class GroupScope {
    internal val rows = mutableListOf<@Composable () -> Unit>()
    fun row(content: @Composable () -> Unit) { rows += content }
}

/** A hairline card of rows: the shared card surface (glass in Frost), 1 dp hairline, 23 dp corners, 17.3 dp side margin, 5.8 dp below it. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: GroupScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    val rows = GroupScope().apply(content).rows
    Column(
        modifier.fillMaxWidth().padding(start = GroupSide, end = GroupSide, bottom = 5.8.dp)
            .cardSurface(GroupShape),
    ) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            row()
        }
    }
}

/** A group with one free-form body (Intervals, ntfy, About). */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GroupCard(modifier) { row { Column(Modifier.fillMaxWidth().padding(15.8.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content) } }
}

/** One row: title with its helper line on the left, [trailing] (never shrunk) on the right. A disabled row shows [reason] in place of the helper, dimmed to 40 %. */
@Composable
fun SettingRow(
    title: String, subtitle: String?, modifier: Modifier = Modifier, reason: String? = null,
    leadingIcon: ImageVector? = null, iconTag: String? = null, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().alpha(if (reason == null) 1f else 0.4f).padding(horizontal = 15.8.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.5.dp),
    ) {
        if (leadingIcon == null) RowLabel(title, subtitle, reason, Modifier.weight(1f))
        else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(leadingIcon, contentDescription = null, tint = LocalSeatCueTokens.current.text, modifier = Modifier.size(20.dp).then(if (iconTag != null) Modifier.testTag(iconTag) else Modifier))
            RowLabel(title, subtitle, reason, Modifier.weight(1f))
        }
        trailing?.invoke()
    }
}

/** Title with its helper line; a disabled control shows [reason] in place of the helper ("Frost only"). */
@Composable
fun RowLabel(title: String, subtitle: String?, reason: String?, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Column(modifier) {
        Text(title, color = t.text, fontSize = 15.1.sp, fontWeight = FontWeight.Medium)
        val line = reason ?: subtitle
        if (line != null) Text(line, color = Contrast.ensure(t.muted, t.bg), fontSize = 12.2.sp, lineHeight = 16.sp, modifier = Modifier.opticalPadding(top = 8.dp, bottom = 3.5.dp, fontSize = 12.2.sp).testTag("row-subtitle"))
    }
}

/** 40 x 23 dp switch, drawn: off = grey track and white knob on the left, on = accent track and on-accent knob on the right. */
@Composable
private fun SwitchGlyph(checked: Boolean) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.size(width = 40.3.dp, height = 23.dp).clip(CircleShape).background(if (checked) t.accent else Color(0x4D7F7F7F)).padding(2.9.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(17.3.dp).background(if (checked) Contrast.ensure(t.onPrimary, t.accent) else Color.White, CircleShape)) }
}

/** A row with a switch; the whole row is the switch (one big touch target), tagged [tag]. */
@Composable
fun ToggleRow(
    title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, tag: String, reason: String? = null,
) {
    val view = LocalView.current
    SettingRow(
        title, subtitle, Modifier.testTag(tag).toggleable(checked, reason == null, Role.Switch) { Haptics.tick(view); onChange(it) }, reason,
    ) { SwitchGlyph(checked) }
}

/**
 * Pill-shaped choice between a few options: grey tray, the chosen one filled with the screen background and bold. [tag] prefixes each segment's
 * test tag: `<tag>-<label>`. [fontFor] lets one option draw in its own face (the Titles row shows "Serif" in the serif).
 */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, tag: String, enabled: Boolean = true, fontFor: (T) -> FontFamily? = { null },
    fill: Boolean = false,
) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val muted = Contrast.ensure(t.muted, t.bg)
    // Frost: the chosen segment is the solid ink fill like every other selected control, not the page colour.
    val ink = t.mono && t.isGlass
    Row(Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).background(Color(0x1F7F7F7F), RoundedCornerShape(14.4.dp)).padding(2.9.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Text(
                label,
                Modifier.then(if (fill) Modifier.weight(1f) else Modifier).testTag("$tag-$label").clip(RoundedCornerShape(11.5.dp)).then(if (on) Modifier.background(if (ink) t.primaryStops.first() else t.bg) else Modifier)
                    .selectable(on, enabled, Role.RadioButton) { Haptics.tick(view); onSelect(value) }
                    .padding(horizontal = 11.5.dp, vertical = 7.2.dp),
                color = if (on) (if (ink) t.onPrimary else t.text) else muted, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                fontFamily = fontFor(value), maxLines = 1, textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Row = title + helper on the left, a [Segmented] on the right. With [stacked] (a helper that wraps, e.g. Poster ambience) the title + helper come
 * first and the control goes full width on its own line below.
 */
@Composable
fun <T> ChoiceRow(
    title: String, subtitle: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, tag: String, reason: String? = null,
    fontFor: (T) -> FontFamily? = { null }, stacked: Boolean = false,
) {
    if (!stacked) {
        SettingRow(title, subtitle, reason = reason) { Segmented(options, selected, onSelect, tag, reason == null, fontFor) }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 15.8.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().alpha(if (reason == null) 1f else 0.4f)) { RowLabel(title, subtitle, reason) }
        Box(Modifier.alpha(if (reason == null) 1f else 0.4f)) { Segmented(options, selected, onSelect, tag, reason == null, fontFor, fill = true) }
    }
}

/** The theme's primary action: its gradient, its on-primary text. Dimmed and inert when [enabled] is false. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    Box(
        modifier.alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(50)).background(t.primaryBrush)
            .clickable(enabled, role = Role.Button) { Haptics.tick(view); onClick() }.padding(horizontal = 22.dp, vertical = 15.5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, Modifier.opticalCentred(14.sp), color = t.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}
