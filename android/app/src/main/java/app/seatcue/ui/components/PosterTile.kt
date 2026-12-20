package app.seatcue.ui.components

import app.seatcue.ui.kit.opticalCentred
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.AlertStatus
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlin.math.roundToInt

/**
 * Artwork with the status pill on top and title + meta at the bottom over a scrim. There is deliberately no action slot and no
 * clickable child: the caller makes the whole tile clickable. Without a poster (or when it fails to load) a title card built
 * from the theme tokens stands in, and carries the title itself so it is not written twice. [titleModifier] lands on whichever
 * title text is shown (shared-element morphs key on it).
 */
@Composable
fun PosterTile(title: String, posterUrl: String?, status: AlertStatus, meta: String, modifier: Modifier = Modifier, hero: Boolean = false,
               titleModifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    var failed by remember(posterUrl) { mutableStateOf(false) }
    val showCard = posterUrl == null || failed
    Box(
        modifier.fillMaxWidth().aspectRatio(if (hero) 0.8f else 2f / 3f).clip(RoundedCornerShape(t.cornerCard)).background(t.card.compositeOver(t.bg)),
    ) {
        if (showCard) TitleCard(title, hero, titleModifier) else AsyncImage(
            model = posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onError = { failed = true },
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        StatusPill(status, statusLabel(status), Modifier.align(Alignment.TopStart).padding(10.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            if (!showCard) Text(
                title, titleModifier, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = if (hero) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            )
            Text(meta, color = Color.White.copy(alpha = 0.82f), fontSize = if (hero) 14.sp else 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Gradient from the theme's glow colours into the background, the title big in the title font. */
@Composable
private fun TitleCard(title: String, hero: Boolean, titleModifier: Modifier) {
    val t = LocalSeatCueTokens.current
    val tint = (t.glow.firstOrNull()?.color ?: t.accent).copy(alpha = 0.45f)
    val tint2 = t.accent.copy(alpha = 0.18f)
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(tint.compositeOver(t.bg), tint2.compositeOver(t.bg), t.bg))).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        val style = if (hero) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge
        Text(
            title, color = t.text, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis, style = style,
            modifier = titleModifier.padding(bottom = 36.dp).opticalCentred(style.fontSize),
        )
    }
}

/**
 * Movie art filling its parent (BookMyShow's 2:1 banner art). The banner when [landscapeUrl] loads; else the portrait shown whole
 * over a blurred, darkened copy of itself; else [fallback]. The tags name the branch for tests.
 *
 * Without a banner there is ONE image request: its painter draws the portrait (Fit) and, once loaded, is also drawn a single time
 * into a small cropped bitmap that is blurred in software ([blurredBackdrop]). Drawing that bitmap scaled up is the backdrop: one
 * bitmap blit per frame (no RenderEffect, so nothing is re-run on the GPU while scrolling), the same on Android 11 as on 12+.
 */
@Composable
fun BannerArt(landscapeUrl: String?, posterUrl: String?, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    var landscapeFailed by remember(landscapeUrl) { mutableStateOf(false) }
    when {
        landscapeUrl != null && !landscapeFailed -> AsyncImage(
            model = landscapeUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxSize().testTag("art-landscape"), onError = { landscapeFailed = true },
        )
        posterUrl != null -> PortraitOverBackdrop(posterUrl, modifier, fallback)
        else -> Box(modifier.fillMaxSize().testTag("art-gradient")) { fallback() }
    }
}

private const val BACKDROP_W = 48
private const val BACKDROP_H = 24

/**
 * [painter] (loaded) covering a [w]x[h] bitmap, centre-cropped without stretching, then blurred (3 box passes of radius 3 at that
 * size, a few microseconds). Built once per loaded image; scaled up smoothly when drawn, so no block edges show at any card size.
 */
private fun blurredBackdrop(painter: Painter, density: Density, w: Int, h: Int): ImageBitmap {
    val bmp = ImageBitmap(w, h)
    val intrinsic = painter.intrinsicSize
    val (dw, dh) = if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
        val scale = maxOf(w / intrinsic.width, h / intrinsic.height)
        intrinsic.width * scale to intrinsic.height * scale
    } else w.toFloat() to h.toFloat()
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bmp), Size(w.toFloat(), h.toFloat())) {
        translate((w - dw) / 2f, (h - dh) / 2f) { with(painter) { draw(Size(dw, dh)) } }
    }
    val px = IntArray(w * h)
    bmp.readPixels(px, 0, 0, w, h)
    return android.graphics.Bitmap.createBitmap(boxBlur(px, w, h, radius = 3, passes = 3), w, h, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Separable box blur of ARGB [px] ([w]x[h]), [passes] times, edges clamped. Returns a new array; the input is left alone. */
internal fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int, passes: Int): IntArray {
    var src = px.copyOf()
    var dst = IntArray(px.size)
    val n = 2 * radius + 1
    repeat(passes) {
        for (horizontal in booleanArrayOf(true, false)) {
            val lines = if (horizontal) h else w
            val len = if (horizontal) w else h
            for (line in 0 until lines) {
                fun idx(i: Int) = (if (horizontal) line * w + i else i * w + line)
                for (shift in intArrayOf(24, 16, 8, 0)) {
                    var sum = 0
                    for (k in -radius..radius) sum += (src[idx(k.coerceIn(0, len - 1))] ushr shift) and 0xFF
                    for (i in 0 until len) {
                        val d = idx(i)
                        dst[d] = if (shift == 24) (sum / n) shl shift else dst[d] or ((sum / n) shl shift)
                        sum += ((src[idx((i + radius + 1).coerceIn(0, len - 1))] ushr shift) and 0xFF) - ((src[idx((i - radius).coerceIn(0, len - 1))] ushr shift) and 0xFF)
                    }
                }
            }
            val t = src; src = dst; dst = t
        }
    }
    return src
}

@Composable
private fun PortraitOverBackdrop(posterUrl: String, modifier: Modifier, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Software bitmaps only: the painter is drawn into an off-screen canvas, which cannot take hardware bitmaps.
    val painter = rememberAsyncImagePainter(remember(posterUrl) { ImageRequest.Builder(context).data(posterUrl).allowHardware(false).build() })
    val state by painter.state.collectAsState()
    if (state is AsyncImagePainter.State.Error) {
        Box(modifier.fillMaxSize().testTag("art-gradient")) { fallback() }
        return
    }
    val loaded = state is AsyncImagePainter.State.Success
    val backdrop = remember(posterUrl, loaded) { if (loaded) blurredBackdrop(painter, density, BACKDROP_W, BACKDROP_H) else null }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().testTag("art-backdrop").drawBehind {
                if (backdrop != null) drawImage(backdrop, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.High)
                drawRect(Color.Black.copy(alpha = 0.55f))
            },
        )
        Image(painter, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().testTag("art-fit"))
    }
}
