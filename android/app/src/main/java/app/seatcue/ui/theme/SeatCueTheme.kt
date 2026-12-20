package app.seatcue.ui.theme

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.seatcue.data.Appearance
import app.seatcue.data.Corners
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import app.seatcue.ui.motion.LocalMotion
import app.seatcue.ui.motion.LocalMotionRunning
import app.seatcue.ui.motion.rememberMotionRunningPolicy
import app.seatcue.ui.motion.rememberMotionPolicy

/** The appearance the enclosing [SeatCueTheme] was built from, for components that need a setting (motion, glass, seat colours). */
val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** The tokens for [a]: dark from Mode (System follows [systemDark]); true black only when dark; corners, grain and title font applied. */
internal fun resolveTokens(a: Appearance, systemDark: Boolean, wallpaper: ColorScheme?): SeatCueTokens {
    val dark = when (a.mode) { Mode.DARK -> true; Mode.LIGHT -> false; Mode.SYSTEM -> systemDark }
    val base = Palettes.tokens(a.theme, dark, a.paletteIndex, a.customSeed, wallpaper)
    val corner = when (a.corners) {
        Corners.ROUND -> base.cornerCard
        Corners.SOFT -> 14.dp
        Corners.SQUARE -> 4.dp
    }
    return base.copy(
        bg = if (dark && a.trueBlack) Color.Black else base.bg,
        cornerCard = corner,
        grainAlpha = if (a.grain) base.grainAlpha else 0f,
        titleFamily = Fonts.title(a.theme, a.titleFont),
    )
}

/** The alarm screen always uses the theme's dark variant (it appears over the lock screen, at night); trueBlack still applies. */
fun Appearance.forAlarm(): Appearance = copy(mode = Mode.DARK)

@Composable
fun SeatCueTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val dark = when (appearance.mode) { Mode.DARK -> true; Mode.LIGHT -> false; Mode.SYSTEM -> isSystemInDarkTheme() }
    val context = LocalContext.current
    val wallpaper = if (appearance.theme == ThemeId.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wallpaperScheme(context, dark) else null
    val tokens = remember(appearance, dark, wallpaper) { resolveTokens(appearance, dark, wallpaper) }
    // System bar icons follow the resolved theme (dark icons on a light theme), also when the mode is switched in Appearance.
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        var c = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        (c as? android.app.Activity)?.window?.let {
            androidx.core.view.WindowCompat.getInsetsController(it, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    val body = Fonts.body(appearance.theme)
    val motion = rememberMotionPolicy(appearance.animations)
    CompositionLocalProvider(LocalSeatCueTokens provides tokens, LocalAppearance provides appearance, LocalMotion provides motion, LocalMotionRunning provides rememberMotionRunningPolicy(motion)) {
        MaterialTheme(
            colorScheme = remember(tokens) { tokens.toColorScheme() },
            typography = remember(tokens, body) { typography(body, tokens.titleFamily) },
            shapes = remember(tokens.cornerCard) { Shapes(medium = RoundedCornerShape(tokens.cornerCard), large = RoundedCornerShape(tokens.cornerCard)) },
            content = content,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun wallpaperScheme(context: android.content.Context, dark: Boolean) =
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

private fun SeatCueTokens.toColorScheme(): ColorScheme {
    val card = card.compositeOver(bg)
    val primary = primaryStops.first()
    return if (isDark) {
        darkColorScheme(
            primary = primary, onPrimary = onPrimary, background = bg, onBackground = text, surface = bg, onSurface = text,
            surfaceVariant = card, onSurfaceVariant = muted, outline = muted, outlineVariant = hairline.compositeOver(bg),
            secondaryContainer = pillSecondaryBg.compositeOver(bg), onSecondaryContainer = pillSecondaryText,
            error = failure, onError = bg, surfaceContainerHigh = card,
        )
    } else {
        lightColorScheme(
            primary = primary, onPrimary = onPrimary, background = bg, onBackground = text, surface = bg, onSurface = text,
            surfaceVariant = card, onSurfaceVariant = muted, outline = muted, outlineVariant = hairline.compositeOver(bg),
            secondaryContainer = pillSecondaryBg.compositeOver(bg), onSecondaryContainer = pillSecondaryText,
            error = failure, onError = bg, surfaceContainerHigh = card,
        )
    }
}

/** Every text style's line height: 1.3 x its font size. */
internal val LINE_HEIGHT = 1.3.em

/** Titles and headlines in the title family (bold), everything else in the body family. */
private fun typography(body: FontFamily, title: FontFamily): Typography {
    val d = Typography()
    // Material's stock styles carry a fixed line height (24 sp for body text) that any Text with its own, smaller fontSize keeps, so wrapped 12-14 sp
    // text came out with nearly double the natural gap between lines. A line height in em follows the size the text actually has: 1.3 x.
    fun TextStyle.b() = copy(fontFamily = body, lineHeight = LINE_HEIGHT)
    fun TextStyle.t() = copy(
        fontFamily = title, fontWeight = if (title == Fonts.InstrumentSerif) FontWeight.Normal else FontWeight.Bold, lineHeight = LINE_HEIGHT,
    )
    return Typography(
        displayLarge = d.displayLarge.t(), displayMedium = d.displayMedium.t(), displaySmall = d.displaySmall.t(),
        headlineLarge = d.headlineLarge.t(), headlineMedium = d.headlineMedium.t(), headlineSmall = d.headlineSmall.t(),
        titleLarge = d.titleLarge.t(), titleMedium = d.titleMedium.t(), titleSmall = d.titleSmall.t(),
        bodyLarge = d.bodyLarge.b(), bodyMedium = d.bodyMedium.b(), bodySmall = d.bodySmall.b(),
        labelLarge = d.labelLarge.b(), labelMedium = d.labelMedium.b(), labelSmall = d.labelSmall.b(),
    )
}
