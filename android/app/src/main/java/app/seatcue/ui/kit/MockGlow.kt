package app.seatcue.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.components.drawBackdropGrain
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.hazeSource

/** Test tag of the glow canvas. */
const val MOCK_GLOW_TAG = "mock-glow"

/** One elliptical glow: centre and radii as fractions of the frame; [color] carries its alpha and fades to clear by 60% (with [soft], to its own colour at zero alpha, not transparent black). */
internal data class GlowSpec(val color: Color, val cx: Float, val cy: Float, val rx: Float, val ry: Float, val soft: Boolean = false)

/**
 * Static background: the bg colour plus the theme's main-spec 5.4.1 glow tokens. Never animates. Also the Haze source for glass cards when a
 * [LocalHazeState] is provided.
 */
@Composable
fun MockGlow(modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val haze = LocalHazeState.current
    Canvas((if (haze != null) modifier.hazeSource(haze) else modifier).fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.testTag(MOCK_GLOW_TAG)) {
        drawRect(t.bg)
        val specs = t.glow.map { b ->
            // Token blobs are circles whose radius is a fraction of the width (the same ellipse maths with equal pixel radii), or ellipses when they carry a radiusY.
            GlowSpec(b.color, b.x, b.y, b.radius / 0.6f, if (b.radiusY > 0f) b.radiusY / 0.6f else b.radius / 0.6f * size.width / size.height, soft = b.radiusY > 0f)
        }
        specs.forEach { s ->
            val c = Offset(s.cx * size.width, s.cy * size.height)
            val r = s.rx * size.width
            val k = (s.ry * size.height) / r
            scale(1f, k, pivot = c) {
                drawCircle(Brush.radialGradient(0f to s.color, 0.6f to if (s.soft) s.color.copy(alpha = 0f) else Color.Transparent, center = c, radius = r), radius = r, center = c)
            }
        }
        drawBackdropGrain(t.grainAlpha, t.isDark)
    }
}
