package app.seatcue.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.appGraph
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.data.AlarmStyle
import app.seatcue.data.Ambience
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.data.Corners
import app.seatcue.data.Mode
import app.seatcue.data.Motion
import app.seatcue.data.SeatColours
import app.seatcue.data.ThemeId
import app.seatcue.data.TitleFont
import app.seatcue.ui.components.PosterTile
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.components.StatusPill
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.MOTION_PARKED
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.Palettes
import kotlinx.coroutines.launch

/** Stateful wrapper: reads and writes [app.seatcue.data.Prefs.appearance], and keeps the launcher icon in step with the theme. */
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val graph = context.appGraph
    val appearance by graph.prefs.appearance.collectAsState(Appearance())
    val scope = rememberCoroutineScope()
    AppearanceContent(appearance, onBack = onBack, onChange = { new ->
        scope.launch {
            graph.prefs.setAppearance(new)
            // The icon follows the theme (or the explicit pick) as soon as the choice is saved; it converges on the real launcher state, so unrelated edits do nothing.
            AppIcons.sync(context, new)
        }
    })
}

/** Stateless: the whole screen for [appearance]; every edit calls [onChange] with the new value. The live preview is the app itself (it re-themes as prefs change). */
@Composable
fun AppearanceContent(appearance: Appearance, onChange: (Appearance) -> Unit, onBack: () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    SettingsScaffold("Appearance", onBack) {
        Preview()
        SettingsCard {
            ChoiceRow("Mode", null, listOf(Mode.SYSTEM to "System", Mode.DARK to "Dark", Mode.LIGHT to "Light"), appearance.mode,
                { onChange(appearance.copy(mode = it)) }, "mode")
            ToggleRow("True black", "Pure black in dark mode, saves OLED battery", appearance.trueBlack,
                { onChange(appearance.copy(trueBlack = it)) }, "true-black", trueBlackDisabledReason(appearance, systemDark))
        }
        SectionLabel("Theme")
        SettingsCard {
            ChoiceRow("Theme", null, listOf(ThemeId.BOREALIS to "Borealis", ThemeId.FROST to "Frost", ThemeId.MATERIAL_YOU to "Material You"),
                appearance.theme, { onChange(appearance.copy(theme = it)) }, "theme")
        }
        SectionLabel("Palette")
        SettingsCard { PaletteRow(appearance, systemDark, onChange) }
        SectionLabel("Atmosphere")
        SettingsCard {
            ChoiceRow("Poster ambience", "Background glow from the spotlight poster",
                listOf(Ambience.OFF to "Off", Ambience.SUBTLE to "Subtle", Ambience.VIVID to "Vivid"), appearance.posterAmbience,
                { onChange(appearance.copy(posterAmbience = it)) }, "ambience")
            ToggleRow("Film grain", null, appearance.grain, { onChange(appearance.copy(grain = it)) }, "grain")
            GlassIntensity(appearance, onChange)
        }
        // Hidden (not deleted) while motion is parked: flip MOTION_PARKED to bring the controls back.
        if (!MOTION_PARKED) {
            SectionLabel("Motion")
            SettingsCard {
                ChoiceRow("Animations", null, listOf(Motion.SYSTEM to "System", Motion.FULL to "Full", Motion.REDUCED to "Reduced"), appearance.animations,
                    { onChange(appearance.copy(animations = it)) }, "animations")
                ToggleRow("Moving background", "Slow drifting glow. Off saves battery", appearance.movingBackground,
                    { onChange(appearance.copy(movingBackground = it)) }, "moving-background")
            }
        }
        SectionLabel("Shape & type")
        SettingsCard {
            ChoiceRow("Titles", null, listOf(TitleFont.SANS to "Sans", TitleFont.SERIF to "Serif"), appearance.titleFont,
                { onChange(appearance.copy(titleFont = it)) }, "titles")
            ChoiceRow("Corners", null, listOf(Corners.ROUND to "Round", Corners.SOFT to "Soft", Corners.SQUARE to "Square"), appearance.corners,
                { onChange(appearance.copy(corners = it)) }, "corners")
        }
        SectionLabel("Seat map")
        SettingsCard {
            ChoiceRow("Seat colours", null, listOf(SeatColours.THEME to "Theme", SeatColours.HIGH_CONTRAST to "High contrast"), appearance.seatColours,
                { onChange(appearance.copy(seatColours = it)) }, "seat-colours")
            ToggleRow("Colour-blind safe", "Adds shapes and patterns to every seat state", appearance.colourBlindSafe,
                { onChange(appearance.copy(colourBlindSafe = it)) }, "colour-blind")
            SeatPreview(appearance)
        }
        SectionLabel("Seat alarm screen")
        SettingsCard {
            ChoiceRow("Style", "High contrast is hardest to miss", listOf(AlarmStyle.THEME to "Theme", AlarmStyle.HIGH_CONTRAST to "High contrast"),
                appearance.alarmStyle, { onChange(appearance.copy(alarmStyle = it)) }, "alarm-style")
            AlarmPreview(appearance.alarmStyle)
        }
        SectionLabel("App icon")
        SettingsCard { IconPicker(appearance, onChange) }
    }
}

/** The preview card: the tile shows a poster with its status; the status chip and the "Create alert" button live in their own row below it. */
@Composable
private fun Preview() {
    val t = LocalSeatCueTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PosterTile("Monsoon Static", null, AlertStatus.MATCH_FOUND, "Sat 6 PM · ALLU", Modifier.testTag("preview-tile"), hero = false)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPill(AlertStatus.WATCHING_SEATS, "Watching · 3 shows")
            Box(Modifier.weight(1f))
            val view = LocalView.current
            Text(
                "Create alert",
                Modifier.testTag("preview-create-alert").clip(RoundedCornerShape(50)).background(t.primaryBrush)
                    .clickable(role = Role.Button) { Haptics.tick(view) }.padding(horizontal = 18.dp, vertical = 10.dp),
                color = t.onPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            )
        }
        Text("Live preview", color = t.muted, fontSize = 11.sp)
    }
}

@Composable
private fun GlassIntensity(a: Appearance, onChange: (Appearance) -> Unit) {
    val reason = glassDisabledReason(a)
    var value by remember(a.glassIntensity) { mutableFloatStateOf(a.glassIntensity) }
    Column(Modifier.alpha(if (reason == null) 1f else 0.5f)) {
        RowLabel("Glass intensity", "How strongly cards blur what is behind them", reason)
        Slider(value, { value = it }, Modifier.testTag("glass-intensity"), enabled = reason == null,
            onValueChangeFinished = { onChange(a.copy(glassIntensity = value)) }, colors = SliderDefaults.colors())
    }
}

/** Five curated palettes of the current theme plus a custom colour: the picked colour is the seed, the app derives the rest. */
@Composable
private fun PaletteRow(a: Appearance, systemDark: Boolean, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val dark = when (a.mode) { Mode.DARK -> true; Mode.LIGHT -> false; Mode.SYSTEM -> systemDark }
    var picking by remember { mutableStateOf(a.customSeed != null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            for (i in 0..4) {
                val tokens = Palettes.tokens(a.theme, dark, i, null, null)
                // Frost's identity is its backdrop, the rest are known by their primary colours.
                val fill = if (a.theme == ThemeId.FROST) SolidColor(tokens.glow.first().color.compositeOver(tokens.bg)) else tokens.primaryBrush
                Swatch(fill, a.customSeed == null && a.paletteIndex == i, "Palette ${i + 1}", Modifier.testTag("palette-$i")) {
                    onChange(a.copy(paletteIndex = i, customSeed = null))
                }
            }
            val seed = a.customSeed
            Swatch(
                if (seed != null) SolidColor(Color(seed)) else SolidColor(t.pillSecondaryBg.compositeOver(t.bg)), seed != null, "Custom colour",
                Modifier.testTag("palette-custom"), label = if (seed == null) "＋" else null,
            ) { picking = !picking }
        }
        if (picking) HueSlider(a, onChange)
    }
}

@Composable
private fun Swatch(fill: Brush, selected: Boolean, description: String, modifier: Modifier, label: String? = null, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Box(
        modifier.size(38.dp).clip(CircleShape).background(fill).border(if (selected) 2.dp else 1.dp, if (selected) t.text else t.hairline, CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { if (label != null) Text(label, color = t.text, fontSize = 18.sp) }
}

/**
 * One slider for the hue: the app turns that single colour into the palette and keeps the text readable. The hue lives in local state
 * while dragging (the strip below previews it); the appearance is written once, on release.
 */
@Composable
private fun HueSlider(a: Appearance, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    fun seedOf(h: Float) = Color.hsv(h, 0.55f, 0.85f)
    var hue by remember {
        mutableFloatStateOf(a.customSeed?.let { FloatArray(3).also { hsv -> android.graphics.Color.colorToHSV(it, hsv) }[0] } ?: 160f)
    }
    Column {
        Text("Pick one colour; SeatCue builds the palette and checks contrast", color = t.muted, fontSize = 12.sp)
        Box(
            Modifier.padding(vertical = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient((0..6).map { seedOf(it * 60f) })),
        )
        Box(Modifier.testTag("custom-hue-preview").fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)).background(seedOf(hue)))
        Slider(hue, { hue = it }, Modifier.testTag("custom-hue"), valueRange = 0f..360f,
            onValueChangeFinished = { onChange(a.copy(customSeed = seedOf(hue).toArgb())) })
    }
}

/** Four icons, or "match theme automatically". Picking an icon turns matching off; the actual switch happens in [AppIcons.apply]. */
@Composable
private fun IconPicker(a: Appearance, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val matching = a.appIcon == AppIcon.MATCH_THEME
    val current = AppIcons.aliasFor(a)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().alpha(if (matching) 0.5f else 1f), horizontalArrangement = Arrangement.SpaceBetween) {
            ICONS.forEach { (alias, icon, name, fill) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(role = Role.RadioButton) { onChange(a.copy(appIcon = icon)) }
                    .testTag("icon-$name").width(64.dp)) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(fill)
                            .border(if (alias == current) 2.dp else 1.dp, if (alias == current) t.text else t.hairline, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Text("S", color = if (icon == AppIcon.MONO) Color.White else Color(0xFF08120F), fontWeight = FontWeight.Bold, fontSize = 22.sp) }
                    Text(name, color = t.muted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        ToggleRow("Match theme automatically", "On Android 13 the themed icon follows your wallpaper", matching,
            { on -> onChange(a.copy(appIcon = if (on) AppIcon.MATCH_THEME else iconOf(current))) }, "icon-match")
    }
}

private fun iconOf(alias: String) = ICONS.first { it.alias == alias }.icon

private data class IconTile(val alias: String, val icon: AppIcon, val name: String, val fill: Brush)

private val ICONS = listOf(
    IconTile(AppIcons.BOREALIS, AppIcon.BOREALIS, "Borealis", Brush.linearGradient(listOf(Color(0xFF9FE3CF), Color(0xFFB9A8F5)))),
    IconTile(AppIcons.FROST, AppIcon.FROST, "Frost", Brush.linearGradient(listOf(Color(0xFF5A7396), Color(0xFF50646E)))),
    IconTile(AppIcons.MATERIAL_YOU, AppIcon.MATERIAL_YOU, "Material You", Brush.linearGradient(listOf(Color(0xFF6750A4), Color(0xFF8B7BC8)))),
    IconTile(AppIcons.MONO, AppIcon.MONO, "Mono", SolidColor(Color(0xFF101010))),
)

private val PREVIEW_LAYOUT = SeatLayout(
    mapOf("c" to "Preview"),
    listOf(SeatRow("A", "A", "c", listOf(Seat("A", 1, 1, "c", '1'), Seat("A", 2, 2, "c", '2'), Seat("A", 3, 3, "c", '1'), Seat("A", 4, 4, "c", '1')))),
)

/** The four seat states (free, booked, wanted, match) drawn by the real seat map; the container's state description names the active options. */
@Composable
private fun SeatPreview(a: Appearance) {
    val t = LocalSeatCueTokens.current
    val description = (if (a.seatColours == SeatColours.HIGH_CONTRAST) "High contrast" else "Theme colours") +
        if (a.colourBlindSafe) ", colour-blind shapes" else ""
    Column(Modifier.testTag("seat-preview").semantics { stateDescription = description }) {
        SeatMap(PREVIEW_LAYOUT, marked = setOf("A3"), matched = setOf("A4"), reveal = false, rippleFrom = emptySet(), legend = false)
        Text("free · booked · wanted · match", color = t.muted, fontSize = 11.sp)
    }
}

/** A small stand-in for the alarm's seat-count badge in the chosen style. */
@Composable
private fun AlarmPreview(style: AlarmStyle) {
    val t = LocalSeatCueTokens.current
    val hc = style == AlarmStyle.HIGH_CONTRAST
    Box(
        Modifier.testTag("alarm-preview").semantics { stateDescription = if (hc) "High contrast" else "Theme" }
            .clip(RoundedCornerShape(14.dp)).background(if (hc) Color.Black else t.bg.compositeOver(t.card))
            .border(2.dp, if (hc) Color.White else t.hairline, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
    ) { Text("2 seats open", color = if (hc) Color.White else t.accent, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}
