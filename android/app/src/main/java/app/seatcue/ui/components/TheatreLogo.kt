package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.TheatreMark
import app.seatcue.core.bms.monogramFor
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens
import coil3.compose.AsyncImage

/** Monogram tile colours: the accent at low alpha over the card, and accent text pushed to at least 4.5:1 against that tile. */
internal fun monogramColors(t: SeatCueTokens): Pair<Color, Color> {
    val tile = t.accent.copy(alpha = 0.2f).compositeOver(t.card.compositeOver(t.bg))
    return tile to Contrast.ensure(t.accent, tile)
}

/** Logo URLs that loaded once: a row scrolled back into view starts on the logo, not on a monogram flash. */
private val loadedLogos = HashSet<String>()

/**
 * A theatre's logo slot: the chain logo, or a rounded accent-tint tile with the first letters of [venueName].
 * The tile also shows while a logo is loading and stays if it fails to load.
 */
@Composable
fun TheatreLogo(mark: TheatreMark, venueName: String, size: Dp = 32.dp) {
    val t = LocalSeatCueTokens.current
    val (tile, ink) = remember(t.accent, t.card, t.bg) { monogramColors(t) }
    val url = (mark as? TheatreMark.Logo)?.url
    var loaded by remember(url) { mutableStateOf(url != null && url in loadedLogos) }
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).testTag("theatre-logo"), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Box(Modifier.size(size).background(tile), contentAlignment = Alignment.Center) {
                Text(
                    (mark as? TheatreMark.Monogram)?.letters ?: monogramFor(venueName), color = ink,
                    fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold, maxLines = 1,
                )
            }
        }
        if (url != null) {
            AsyncImage(url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size), onSuccess = { loadedLogos += url; loaded = true })
        }
    }
}
