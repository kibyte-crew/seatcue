package app.seatcue.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

private const val TILE = 128

/** One noise tile for the whole process, seeded so it never changes; generated lazily on first use. */
private val noiseBrush: ShaderBrush by lazy {
    val rnd = Random(7)
    val px = IntArray(TILE * TILE) { val v = rnd.nextInt(256); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
    val bmp = Bitmap.createBitmap(px, TILE, TILE, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** Film grain: the tiled noise bitmap at [alpha] over the whole box. No per-frame work; draws nothing at alpha 0. */
@Composable
fun Grain(alpha: Float, modifier: Modifier = Modifier) {
    if (alpha <= 0f) return
    Canvas(modifier.fillMaxSize()) { drawRect(noiseBrush, alpha = alpha) }
}

/**
 * Frost's film grain, drawn inside the backdrop it grains (so glass blurs it away): the same noise tile blended in as the aurora mesh
 * mock does, overlay on the dark page and soft light on the light one. No per-frame work; draws nothing at alpha 0.
 */
fun DrawScope.drawBackdropGrain(alpha: Float, dark: Boolean) {
    if (alpha <= 0f) return
    drawRect(noiseBrush, alpha = alpha, blendMode = if (dark) BlendMode.Overlay else BlendMode.Softlight)
}
