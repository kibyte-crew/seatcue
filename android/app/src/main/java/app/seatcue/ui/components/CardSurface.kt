package app.seatcue.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur
import kotlin.math.max

/**
 * The backdrop glass cards blur. One is provided above the NavHost; every screen's background ([MockGlow][app.seatcue.ui.kit.MockGlow],
 * [AmbientBackground], the aurora) marks itself as its source, so a card on any screen frosts what is behind it.
 */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** How a glass card looks at one Appearance.glassIntensity: its blur radius, white tint, white edge and the faint top highlight (all alphas 0..1). */
data class GlassStyle(val blur: Dp, val tintAlpha: Float, val hairlineAlpha: Float, val highlightAlpha: Float)

/**
 * Glass at [intensity] (clamped to 0..1): the blur grows to [maxBlur]; the tint and edge grow with it (dark 4 -> 16 % tint and
 * 10 -> 20 % edge, light 30 -> 65 % and 55 -> 85 %); the top highlight only appears over half intensity, up to 10 %.
 */
fun glassStyle(intensity: Float, dark: Boolean, maxBlur: Dp): GlassStyle {
    val i = intensity.coerceIn(0f, 1f)
    fun grow(from: Float, to: Float) = from + (to - from) * i
    val tint = if (dark) grow(0.04f, 0.16f) else grow(0.30f, 0.65f)
    val edge = if (dark) grow(0.10f, 0.20f) else grow(0.55f, 0.85f)
    return GlassStyle(maxBlur * i, tint, edge, 0.10f * max(0f, 2f * i - 1f))
}

/**
 * The card paint every card shares. A theme without glass ([SeatCueTokens.isGlass] false: Borealis, Material You) gets today's flat `card` fill and
 * [edge] (default the hairline); [opaque] composites the fill over the page first. Frost is glass at Appearance.glassIntensity: white
 * tint, white edge and a top highlight, and, on API 31+ with a [LocalHazeState] backdrop, a Haze blur of the backdrop under them.
 * Without the blur (API 30, or no backdrop in scope) the tint and edge still follow the slider. Also clips the content to [shape].
 */
@Composable
fun Modifier.cardSurface(shape: Shape, opaque: Boolean = false, edge: Color? = null): Modifier {
    val t = LocalSeatCueTokens.current
    if (!t.isGlass) {
        return background(if (opaque) t.card.compositeOver(t.bg) else t.card, shape).border(1.dp, edge ?: t.hairline, shape).clip(shape)
    }
    val g = glassStyle(LocalAppearance.current.glassIntensity, t.isDark, t.cardBlur)
    val haze = LocalHazeState.current
    val frosted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && haze != null && g.blur.value > 0f) {
        clip(shape).hazeBlur(HazeInput.Sources(haze), HazeBlurStyle { blurRadius(g.blur); noiseFactor(0f) })
    } else clip(shape)
    return frosted.background(Color.White.copy(alpha = g.tintAlpha))
        .drawBehind { if (g.highlightAlpha > 0f) drawRect(Color.White.copy(alpha = g.highlightAlpha), size = Size(size.width, 1.dp.toPx())) }
        .border(1.dp, Color.White.copy(alpha = g.hairlineAlpha), shape)
}
