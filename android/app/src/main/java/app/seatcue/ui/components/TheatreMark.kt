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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.TheatreMark
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.compose.AsyncImage

/**
 * A theatre's logo slot: the chain logo, or an accent-tinted tile with the chain's first letters.
 * [fallbackLetters] fill the tile while a logo is loading or if it fails to load.
 */
@Composable
fun TheatreLogo(mark: TheatreMark, size: Dp = 32.dp, fallbackLetters: String = "") {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(size * 0.22f)
    var loaded by remember(mark) { mutableStateOf(false) }
    val letters = (mark as? TheatreMark.Monogram)?.letters ?: fallbackLetters
    val tint = t.accent.copy(alpha = 0.15f).compositeOver(t.card.compositeOver(t.bg))
    Box(Modifier.size(size).clip(shape).testTag("theatre-logo"), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Box(Modifier.size(size).background(tint), contentAlignment = Alignment.Center) {
                Text(letters, color = Contrast.ensure(t.accent, tint), fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        if (mark is TheatreMark.Logo) {
            AsyncImage(
                mark.url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size),
                onSuccess = { loaded = true },
            )
        }
    }
}
