package app.seatcue.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

/** The backdrop glass surfaces blur. Provide one above the screen and mark the backdrop ([AmbientBackground] does) as its source. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * A frosted card. API 31+ with a [hazeState] in scope: Haze blur of `tokens.cardBlur x Appearance.glassIntensity` under the
 * translucent card colour. API 30 (no RenderEffect) or no backdrop: the translucent card colour alone.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier, hazeState: HazeState? = LocalHazeState.current,
    shape: Shape = RoundedCornerShape(LocalSeatCueTokens.current.cornerCard), content: @Composable () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val intensity = LocalAppearance.current.glassIntensity.coerceIn(0f, 1f)
    val blur = t.cardBlur * intensity
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null && blur.value > 0f
    val base = modifier.clip(shape).let { if (canBlur) it.hazeBlur(HazeInput.Sources(hazeState), HazeBlurStyle { blurRadius(blur) }) else it }
    Box(base.background(t.card).border(1.dp, t.hairline, shape)) { content() }
}
