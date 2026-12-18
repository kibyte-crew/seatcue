package app.seatcue.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp

/**
 * A soft radial glow behind the content. [x], [y] and [radius] are fractions of the screen width/height/width; [color] carries its alpha.
 * [core] is the fraction of [radius] held at the full colour before a short feathered rim fades it out (a disc with a soft edge);
 * 0 is a linear fade from the centre outwards.
 */
data class GlowBlob(val color: Color, val x: Float, val y: Float, val radius: Float, val core: Float = 0f)

/**
 * The opaque colours a translucent glass card (Frost) can show behind its text, each under the lightest and the heaviest glass tint:
 * [page] is glass over the plain page, [shapes] is glass over a backdrop shape (the worse case: the shape lightens or darkens it).
 */
data class GlassSurfaces(val page: List<Color> = emptyList(), val shapes: List<Color> = emptyList()) {
    val all: List<Color> get() = page + shapes
}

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
    /** True for Frost and for Material You over a grey wallpaper: one ink colour on the paper, selected = solid [text] fill with [onPrimary] content. */
    val mono: Boolean = false,
    /** What a glass card can show behind its text, for readable-text maths; empty when cards are flat. */
    val glass: GlassSurfaces = GlassSurfaces(),
) {
    /** Cards are glass over the backdrop (Frost: [cardBlur] above 0) rather than flat fills. */
    val isGlass: Boolean get() = cardBlur.value > 0f
}

val LocalSeatCueTokens = staticCompositionLocalOf<SeatCueTokens> { error("SeatCueTheme is not applied") }
