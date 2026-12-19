package app.seatcue.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import kotlin.math.max

/** The glass tint colour: the mocks' dark card fill (#181B22) in dark mode, white in light mode. */
fun glassTint(dark: Boolean): Color = if (dark) Color(0xFF181B22) else Color.White

/** How a glass card looks at one Appearance.glassIntensity: its blur radius, [tintColor] at [tintAlpha], white edge and the faint top highlight (all alphas 0..1). */
data class GlassStyle(val blur: Dp, val tintColor: Color, val tintAlpha: Float, val hairlineAlpha: Float, val highlightAlpha: Float)

/**
 * Glass at [intensity] (clamped to 0..1): the blur grows to [maxBlur]; the tint and edge grow with it (dark #181B22 16 -> 56 % tint (40 % at the default 60 %) and
 * 10 -> 20 % edge, light 30 -> 65 % and 55 -> 85 %); the top highlight only appears over half intensity, up to 10 %.
 */
fun glassStyle(intensity: Float, dark: Boolean, maxBlur: Dp): GlassStyle {
    val i = intensity.coerceIn(0f, 1f)
    fun grow(from: Float, to: Float) = from + (to - from) * i
    val tint = if (dark) grow(0.16f, 0.56f) else grow(0.30f, 0.65f)
    val edge = if (dark) grow(0.10f, 0.20f) else grow(0.55f, 0.85f)
    return GlassStyle(maxBlur * i, glassTint(dark), tint, edge, 0.10f * max(0f, 2f * i - 1f))
}
