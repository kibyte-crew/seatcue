package app.seatcue.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.palette.graphics.Palette
import app.seatcue.data.Ambience
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.rememberMotionRunning
import app.seatcue.ui.theme.GlowBlob
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dev.chrisbanes.haze.hazeSource
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each blob's colour moved toward the poster colour (blobs take the colours in turn): OFF 0%, SUBTLE 35%, VIVID 70%. Alpha stays the theme's. */
internal fun tintGlow(glow: List<GlowBlob>, posterColors: List<Color>, ambience: Ambience): List<GlowBlob> {
    val mix = when (ambience) { Ambience.OFF -> 0f; Ambience.SUBTLE -> 0.35f; Ambience.VIVID -> 0.7f }
    if (mix == 0f || posterColors.isEmpty()) return glow
    return glow.mapIndexed { i, b ->
        b.copy(color = lerp(b.color.copy(alpha = 1f), posterColors[i % posterColors.size], mix).copy(alpha = b.color.alpha))
    }
}

/**
 * The app background: the aurora shader on API 33+, the drifting glow blobs below that (see [AuroraBackground]), tinted by
 * [posterColors] per Appearance.posterAmbience. Also the Haze source for glass cards ([cardSurface]) when a [LocalHazeState] is provided.
 */
@Composable
fun AmbientBackground(glow: List<GlowBlob>, posterColors: List<Color>, movingEnabled: Boolean, modifier: Modifier = Modifier) =
    AuroraBackground(glow, posterColors, LocalAppearance.current.posterAmbience, movingEnabled, modifier)

/** The non-shader background: the theme's glow blobs drifting slowly when [movingEnabled] and motion is allowed. */
@Composable
internal fun DriftBackground(glow: List<GlowBlob>, posterColors: List<Color>, ambience: Ambience, movingEnabled: Boolean, modifier: Modifier = Modifier) {
    val blobs = remember(glow, posterColors, ambience) { tintGlow(glow, posterColors, ambience) }
    val tokens = LocalSeatCueTokens.current
    val bg = tokens.bg
    val glass = tokens.isGlass
    val grain = tokens.grainAlpha
    val dark = tokens.isDark
    val drift: State<Float> = if (movingEnabled && rememberMotionRunning()) {
        rememberInfiniteTransition(label = "drift").animateFloat(0f, 1f, infiniteRepeatable(tween(36_000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    } else remember { mutableFloatStateOf(0f) }
    val hazeState = LocalHazeState.current
    val base = if (hazeState != null) modifier.hazeSource(hazeState) else modifier
    Canvas(base.fillMaxSize()) {
        drawRect(bg)
        val angle = drift.value * 2f * Math.PI.toFloat()
        blobs.forEachIndexed { i, b ->
            val r = b.radius * size.width
            val dx = sin(angle + i) * 0.04f * size.width
            val dy = cos(angle + i * 1.7f) * 0.03f * size.height
            val c = Offset(b.x * size.width + dx, b.y * size.height + dy)
            if (b.radiusY > 0f) {
                // An ellipse (Frost's fields): a same-colour clear end keeps the fade from greying toward transparent black.
                val fade = Brush.radialGradient(listOf(b.color, b.color.copy(alpha = 0f)), center = c, radius = r)
                scale(1f, b.radiusY * size.height / r, pivot = c) { drawCircle(fade, radius = r, center = c) }
            } else drawCircle(Brush.radialGradient(listOf(b.color, Color.Transparent), center = c, radius = r), radius = r, center = c)
        }
        if (glass) drawBackdropGrain(grain, dark)
    }
}

/** Up to four dominant colours of the poster at [url] (vibrant first); empty until loaded, or when there is no url or it fails. */
@Composable
fun rememberPosterColors(url: String?): List<Color> {
    val context = LocalContext.current
    return produceState(emptyList(), url) {
        value = emptyList()
        if (url == null) return@produceState
        value = runCatching {
            val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build())
            val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return@runCatching emptyList()
            withContext(Dispatchers.Default) {
                val p = Palette.from(bitmap).maximumColorCount(12).generate()
                listOfNotNull(p.vibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, p.lightVibrantSwatch).map { Color(it.rgb) }
            }
        }.getOrDefault(emptyList())
    }.value
}
