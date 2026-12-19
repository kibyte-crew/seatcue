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
import androidx.compose.ui.unit.dp
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens
import app.seatcue.ui.theme.glassStyle
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * The backdrop glass cards blur. One is provided above the NavHost; every screen's background ([MockGlow][app.seatcue.ui.kit.MockGlow],
 * [AmbientBackground], the aurora) marks itself as its source, so a card on any screen frosts what is behind it.
 */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * The card paint every card shares. A theme without glass ([SeatCueTokens.isGlass] false: Material You) gets today's flat `card` fill and
 * [edge] (default the hairline); [opaque] composites the fill over the page first. Frost is glass at Appearance.glassIntensity: a dark (light mode: white)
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
    return frosted.background(g.tintColor.copy(alpha = g.tintAlpha))
        .drawBehind { if (g.highlightAlpha > 0f) drawRect(Color.White.copy(alpha = g.highlightAlpha), size = Size(size.width, 1.dp.toPx())) }
        .border(1.dp, edge ?: Color.White.copy(alpha = g.hairlineAlpha), shape)
}
