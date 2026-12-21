package app.seatcue.ui.settings

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import app.seatcue.ui.theme.Contrast
import app.seatcue.R
import app.seatcue.ui.theme.Fonts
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.appGraph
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
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.MOTION_PARKED
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.Palettes
import app.seatcue.ui.theme.wallpaperScheme
import kotlin.math.roundToInt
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
        GroupCard {
            row {
                ChoiceRow("Mode", null, listOf(Mode.SYSTEM to "System", Mode.DARK to "Dark", Mode.LIGHT to "Light"), appearance.mode,
                    { onChange(if (it == appearance.mode) appearance else appearance.copy(mode = it, trueBlack = appearance.trueBlack || it == Mode.DARK || (it == Mode.SYSTEM && systemDark))) }, "mode")
            }
            row {
                ToggleRow("True black", "Pure black in dark mode, saves OLED battery", appearance.trueBlack,
                    { onChange(appearance.copy(trueBlack = it)) }, "true-black", trueBlackDisabledReason(appearance, systemDark))
            }
        }
        SectionLabel("Theme")
        ThemeTiles(appearance, onChange)
        SectionLabel("Palette")
        PaletteRow(appearance, systemDark, onChange)
        SectionLabel("Atmosphere")
        GroupCard {
            row {
                ChoiceRow("Poster ambience", "Background glow from the spotlight poster",
                    listOf(Ambience.OFF to "Off", Ambience.SUBTLE to "Subtle", Ambience.VIVID to "Vivid"), appearance.posterAmbience,
                    { onChange(appearance.copy(posterAmbience = it)) }, "ambience", stacked = true)
            }
            row { ToggleRow("Film grain", null, appearance.grain, { onChange(appearance.copy(grain = it)) }, "grain") }
            row { GlassIntensity(appearance, onChange) }
        }
        // Hidden (not deleted) while motion is parked: flip MOTION_PARKED to bring the controls back.
        if (!MOTION_PARKED) {
            SectionLabel("Motion")
            GroupCard {
                row {
                    ChoiceRow("Animations", null, listOf(Motion.SYSTEM to "System", Motion.FULL to "Full", Motion.REDUCED to "Reduced"), appearance.animations,
                        { onChange(appearance.copy(animations = it)) }, "animations")
                }
                row {
                    ToggleRow("Moving background", "Slow drifting glow. Off saves battery", appearance.movingBackground,
                        { onChange(appearance.copy(movingBackground = it)) }, "moving-background")
                }
            }
        }
        SectionLabel("Shape & type")
        GroupCard {
            row {
                ChoiceRow("Titles", null, listOf(TitleFont.SANS to "Sans", TitleFont.SERIF to "Serif"), appearance.titleFont,
                    { onChange(appearance.copy(titleFont = it)) }, "titles",
                    fontFor = { if (it == TitleFont.SERIF) Fonts.InstrumentSerif else FontFamily.SansSerif })
            }
            row {
                ChoiceRow("Corners", null, listOf(Corners.ROUND to "Round", Corners.SOFT to "Soft", Corners.SQUARE to "Square"), appearance.corners,
                    { onChange(appearance.copy(corners = it)) }, "corners")
            }
        }
        SectionLabel("Seat map")
        GroupCard {
            row {
                ChoiceRow("Seat colours", null, listOf(SeatColours.THEME to "Theme", SeatColours.HIGH_CONTRAST to "High contrast"), appearance.seatColours,
                    { onChange(appearance.copy(seatColours = it)) }, "seat-colours")
            }
            row {
                ToggleRow("Colour-blind safe", "Adds shapes and patterns to every seat state", appearance.colourBlindSafe,
                    { onChange(appearance.copy(colourBlindSafe = it)) }, "colour-blind")
            }
        }
        SeatPreview(appearance)
        SectionLabel("Seat alarm screen")
        GroupCard {
            row {
                ChoiceRow("Style", "High contrast is hardest to miss", listOf(AlarmStyle.THEME to "Theme", AlarmStyle.HIGH_CONTRAST to "High contrast"),
                    appearance.alarmStyle, { onChange(appearance.copy(alarmStyle = it)) }, "alarm-style")
            }
        }
        SectionLabel("App icon")
        IconPicker(appearance, onChange)
    }
}

private val P1 = listOf(Color(0xFFC98B6B), Color(0xFF6E2A3A), Color(0xFF1A0C12))

/**
 * The preview card at the mock's size (161 dp, placeholder gradient p1, scrim into the screen background, status pill and title inside);
 * the "Watching" chip and the "Create alert" button live in their own row below it, then the caption.
 */
@Composable
private fun Preview() {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier.padding(horizontal = GroupSide).padding(bottom = 8.6.dp).fillMaxWidth().height(161.dp).testTag("preview-tile")
            .clip(shape).drawBehind {
                drawRect(Brush.linearGradient(0f to P1[0], 0.55f to P1[1], 1f to P1[2], start = Offset.Zero, end = Offset(size.width * 0.27f, size.height)))
                drawRect(Brush.verticalGradient(0.25f to Color.Transparent, 0.95f to t.bg))
            }.border(1.dp, t.hairline, shape),
    ) {
        Column(Modifier.align(Alignment.BottomStart).padding(start = 15.8.dp, end = 15.8.dp, bottom = 13.dp)) {
            Text(
                "MATCH FOUND",
                Modifier.clip(RoundedCornerShape(50)).background(t.primaryBrush).padding(horizontal = 10.dp, vertical = 4.3.dp),
                color = t.onPrimary, fontSize = 10.8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp,
            )
            Text(
                "Monsoon Static", Modifier.padding(top = 5.8.dp), color = t.text, fontFamily = t.titleFamily, fontSize = 21.6.sp, fontWeight = FontWeight.ExtraBold,
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = GroupSide).padding(bottom = 5.8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Watching · 3 shows",
            Modifier.border(1.dp, t.hairline, RoundedCornerShape(50)).padding(horizontal = 11.5.dp, vertical = 5.8.dp),
            color = Contrast.ensure(t.muted, t.bg), fontSize = 12.2.sp, maxLines = 1,
        )
        Box(Modifier.weight(1f))
        val view = LocalView.current
        Text(
            "Create alert",
            Modifier.testTag("preview-create-alert").clip(RoundedCornerShape(50)).background(t.primaryBrush)
                .clickable(role = Role.Button) { Haptics.tick(view) }.padding(horizontal = 14.4.dp, vertical = 8.6.dp),
            color = t.onPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        )
    }
    Text("Live preview", Modifier.fillMaxWidth().padding(bottom = 5.8.dp), color = Contrast.ensure(t.muted, t.bg), fontSize = 11.5.sp, textAlign = TextAlign.Center)
}

private class ThemeTile(val theme: ThemeId, val label: String, val labelColor: Color, val paint: DrawScope.() -> Unit)

private fun DrawScope.glow(color: Color, cx: Float, cy: Float) =
    drawRect(Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(size.width * cx, size.height * cy), radius = size.width * 0.75f))

private val THEME_TILES = listOf(
    ThemeTile(ThemeId.FROST, "Frost", Color(0xFF0F1115)) {
        drawRect(Color(0xFFE9ECF0)); glow(Color(0xFFB4C8E4), 0.2f, 0.3f); glow(Color(0xFFE8DAC6), 0.85f, 0.6f)
    },
    ThemeTile(ThemeId.MATERIAL_YOU, "Material You", Color.White) {
        drawRect(Brush.linearGradient(listOf(Color(0xFF4F378B), Color(0xFFD0BCFF)), start = Offset.Zero, end = Offset(size.width, size.height)))
    },
)

/** The theme name's first glyph sits this far from the tile's left edge and its baseline this far above the bottom edge (what the eye measures, not the text box). */
private val THEME_NAME_INSET = 14.dp
/** The first capital of a name has about 1 dp of empty side space; the left padding gives it back so the visible letter is [THEME_NAME_INSET] from the edge, like the baseline. */
private val THEME_NAME_BEARING = 1.dp

/** Two theme tiles in a row; the chosen one gets a 2.9 dp ring in the accent colour. */
@Composable
private fun ThemeTiles(a: Appearance, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.fillMaxWidth().padding(start = GroupSide, end = GroupSide, bottom = 5.8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        THEME_TILES.forEach { tile ->
            val on = a.theme == tile.theme
            Box(
                Modifier.weight(1f).height(101.dp).testTag("theme-${tile.label}").clip(shape).drawBehind(tile.paint)
                    .border(if (on) 2.9.dp else 1.dp, if (on) t.accent else t.hairline, shape)
                    .selectable(on, role = Role.RadioButton) { Haptics.tick(view); onChange(a.copy(theme = tile.theme)) }.padding(start = THEME_NAME_INSET - THEME_NAME_BEARING),
                contentAlignment = Alignment.BottomStart,
            ) { Text(tile.label, Modifier.paddingFromBaseline(bottom = THEME_NAME_INSET).testTag("theme-name-${tile.label}"), color = tile.labelColor, fontSize = 12.2.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

/** Title and value on one line, the helper under them, then the slider full width. Off Frost the value and slider are dimmed and inert and the helper reads "Frost only". */
@Composable
private fun GlassIntensity(a: Appearance, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    val reason = glassDisabledReason(a)
    var value by remember(a.glassIntensity) { mutableFloatStateOf(a.glassIntensity) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 15.8.dp, vertical = 13.dp)) {
        Row(Modifier.fillMaxWidth().alpha(if (reason == null) 1f else 0.4f), verticalAlignment = Alignment.Bottom) {
            Text("Glass intensity", Modifier.weight(1f), color = t.text, fontSize = 15.1.sp)
            Text("${(value * 100).roundToInt()} %", Modifier.testTag("glass-intensity-value"), color = muted, fontSize = 12.2.sp)
        }
        Text(reason ?: "How frosted the cards look", Modifier.padding(top = 1.dp), color = muted, fontSize = 12.2.sp)
        Slider(value, { value = it }, Modifier.fillMaxWidth().alpha(if (reason == null) 1f else 0.4f).testTag("glass-intensity"), enabled = reason == null,
            onValueChangeFinished = { onChange(a.copy(glassIntensity = value)) }, colors = SliderDefaults.colors())
    }
}

/**
 * The colours around palette [index]'s round swatch: the palette's own colours (Frost: the four mesh colours of its backdrop, drawn opaque,
 * as the mock's conic swatches show them, not faded into the page like the backdrop). Material You's first
 * palette is the [wallpaper]'s colours, when there are any.
 */
internal fun paletteSwatchStops(theme: ThemeId, dark: Boolean, index: Int, wallpaper: ColorScheme?): List<Color> {
    val tokens = Palettes.tokens(theme, dark, index, null, wallpaper)
    return if (theme == ThemeId.FROST) tokens.glow.map { it.color.copy(alpha = 1f) } else tokens.primaryStops
}

/** Five curated palettes of the current theme plus a custom colour: the picked colour is the seed, the app derives the rest. */
@Composable
private fun PaletteRow(a: Appearance, systemDark: Boolean, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val dark = when (a.mode) { Mode.DARK -> true; Mode.LIGHT -> false; Mode.SYSTEM -> systemDark }
    val context = LocalContext.current
    // Material You's palette 1 is the wallpaper's colours, so its swatch is drawn from the same scheme the theme uses.
    val wallpaper = if (a.theme == ThemeId.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wallpaperScheme(context, dark) else null
    var picking by remember { mutableStateOf(a.customSeed != null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = GroupSide, vertical = 5.8.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 5.8.dp), horizontalArrangement = Arrangement.spacedBy(11.5.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0..4) {
                val stops = paletteSwatchStops(a.theme, dark, i, wallpaper)
                Swatch(Brush.sweepGradient(stops + stops.first()), a.customSeed == null && a.paletteIndex == i, "Palette ${i + 1}", Modifier.testTag("palette-$i")) {
                    onChange(a.copy(paletteIndex = i, customSeed = null))
                }
            }
            val seed = a.customSeed
            Swatch(
                if (seed != null) SolidColor(Color(seed)) else null, seed != null, "Custom colour", Modifier.testTag("palette-custom"), label = if (seed == null) "＋" else null,
            ) { picking = !picking }
        }
        if (picking) HueSlider(a, onChange)
    }
}

/** 40 dp round swatch; chosen = a 2.9 dp ring in the text colour with a 2.9 dp gap. A null [fill] is the dashed "add" circle. */
@Composable
private fun Swatch(fill: Brush?, selected: Boolean, description: String, modifier: Modifier, label: String? = null, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    Box(
        modifier.size(40.dp)
            .drawBehind {
                if (selected) drawCircle(t.text, radius = size.minDimension / 2 + 5.8.dp.toPx(), style = Stroke(2.9.dp.toPx()))
                if (fill == null) drawCircle(muted, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            }
            .clip(CircleShape).then(if (fill != null) Modifier.background(fill) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { if (label != null) Text(label, color = muted, fontSize = 20.sp) }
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
    Column(Modifier.padding(top = 5.8.dp)) {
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

/** Four icons in one card, then "match theme automatically". Picking an icon turns matching off; the actual switch happens in [AppIcons.apply]. */
@Composable
private fun IconPicker(a: Appearance, onChange: (Appearance) -> Unit) {
    val t = LocalSeatCueTokens.current
    val matching = a.appIcon == AppIcon.MATCH_THEME
    val current = AppIcons.aliasFor(a, isSystemInDarkTheme())
    val muted = Contrast.ensure(t.muted, t.bg)
    GroupCard {
        row {
            Row(Modifier.fillMaxWidth().padding(horizontal = 15.8.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ICONS.forEach { tile ->
                    val on = tile.alias == current
                    val shape = RoundedCornerShape(17.3.dp)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(
                            Modifier.size(57.6.dp).testTag("icon-${tile.name}").clip(shape).background(tile.bg)
                                .border(if (on) 2.9.dp else 1.dp, if (on) t.accent else t.hairline, shape)
                                .selectable(on, role = Role.RadioButton) { onChange(a.copy(appIcon = tile.icon)) }.semantics { contentDescription = "${tile.name} icon" },
                            contentAlignment = Alignment.Center,
                        ) { Image(painterResource(tile.mark), contentDescription = null, Modifier.fillMaxSize()) }
                        Text(tile.name, Modifier.testTag("icon-caption-${tile.name}"), color = if (on) t.text else muted, fontSize = 12.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
        row {
            ToggleRow("Match theme automatically", null, matching,
                { on -> onChange(a.copy(appIcon = if (on) AppIcon.MATCH_THEME else iconOf(current))) }, "icon-match")
        }
    }
}

private fun iconOf(alias: String) = ICONS.first { it.alias == alias }.icon

/** The launcher artwork itself: the adaptive icon's foreground drawable over its background colour. */
private class IconTile(val alias: String, val icon: AppIcon, val bg: Color, @DrawableRes val mark: Int) {
    val name = AppIcons.labelFor(alias)
}

private val ICONS = listOf(
    IconTile(AppIcons.BOREALIS, AppIcon.BOREALIS, Color(0xFF0E9F87), R.drawable.ic_fg_borealis),
    IconTile(AppIcons.FROST, AppIcon.FROST, Color.White, R.drawable.ic_fg_frost),
    IconTile(AppIcons.MATERIAL_YOU, AppIcon.MATERIAL_YOU, Color(0xFF121417), R.drawable.ic_fg_material_you),
    IconTile(AppIcons.MONO, AppIcon.MONO, Color(0xFF101010), R.drawable.ic_fg_mono),
)

private fun previewSeat(row: String, n: Int, status: Char) = Seat(row, n, n, "c", status)

/** Two rows of ten: free, booked, wanted ("A3"), matched ("A4") and, on the second row, accessible seats, so the legend shows every real state. */
private val PREVIEW_LAYOUT = SeatLayout(
    mapOf("c" to "Preview"),
    listOf(
        SeatRow("A", "A", "c", listOf('1', '2', '1', '1', '1', '1', '2', '2', '1', '1').mapIndexed { i, st -> previewSeat("A", i + 1, st) }),
        SeatRow("B", "B", "c", listOf('7', '7', '1', '1', '1', '1', '1', '1', '7', '7').mapIndexed { i, st -> previewSeat("B", i + 1, st) }),
    ),
)

/**
 * The seat map as a full-width card: the real seat map (screen arc, free / booked / wanted / matched / accessible seats) with its own legend under it;
 * the card's state description names the active options.
 */
@Composable
private fun SeatPreview(a: Appearance) {
    val description = (if (a.seatColours == SeatColours.HIGH_CONTRAST) "High contrast" else "Theme colours") +
        if (a.colourBlindSafe) ", colour-blind shapes" else ""
    GroupCard(Modifier.padding(top = 8.dp)) {
        row {
            Box(Modifier.fillMaxWidth().testTag("seat-preview").semantics { stateDescription = description }.padding(start = 14.dp, end = 14.dp, top = 14.dp)) {
                SeatMap(PREVIEW_LAYOUT, marked = setOf("A3"), matched = setOf("A4"), zoomable = false, reveal = false, rippleFrom = emptySet())
            }
        }
    }
}
