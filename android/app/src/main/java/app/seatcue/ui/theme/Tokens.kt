package app.seatcue.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

/** A soft radial glow behind the content. [x], [y] and [radius] are fractions of the screen width/height/width; [color] carries its alpha. */
data class GlowBlob(val color: Color, val x: Float, val y: Float, val radius: Float)

/**
 * Everything a screen needs to look like the chosen theme. Colours with alpha are meant to be drawn over [bg] (use `compositeOver`
 * for contrast maths). [primaryStops] are the primary button's colours (one = solid), already composited over [bg], and
 * [primaryBrush] draws them.
 */
data class SeatCueTokens(
    val bg: Color, val text: Color, val muted: Color, val accent: Color,
    val primaryBrush: Brush, val primaryStops: List<Color>, val onPrimary: Color,
    val card: Color, val cardBlur: Dp, val hairline: Color,
    val pillSecondaryBg: Color, val pillSecondaryText: Color,
    val glow: List<GlowBlob>, val grainAlpha: Float, val cornerCard: Dp,
    val warning: Color, val failure: Color, val titleFamily: FontFamily, val isDark: Boolean,
    /** True for Material You over a grey wallpaper: one ink colour on the paper, selected = solid [text] fill with [onPrimary] content. */
    val mono: Boolean = false,
)

val LocalSeatCueTokens = staticCompositionLocalOf<SeatCueTokens> { error("SeatCueTheme is not applied") }
