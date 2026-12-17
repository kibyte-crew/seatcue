package app.seatcue.ui.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlin.math.roundToInt

/**
 * A two-handle slider over row letters (A-Z by default): the first and last row of a range. [letters] narrows it to the rows a layout
 * really has. [onChange] gets the new first and last letter, first never after last.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RowRangePicker(from: Char, to: Char, onChange: (Char, Char) -> Unit, modifier: Modifier = Modifier, letters: List<Char> = ('A'..'Z').toList()) {
    if (letters.size < 2) return
    val t = LocalSeatCueTokens.current
    val last = letters.lastIndex
    fun at(c: Char) = letters.indexOf(c).takeIf { it >= 0 } ?: letters.indexOfFirst { it >= c }.takeIf { it >= 0 } ?: last
    val lo = minOf(at(from), at(to)); val hi = maxOf(at(from), at(to))
    val muted = Contrast.ensure(t.muted, t.bg)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(letters.first().toString(), color = muted, fontSize = 13.sp)
            Text("${letters[lo]} – ${letters[hi]}", color = t.text, fontSize = 15.3.sp, fontWeight = FontWeight.Bold)
            Text(letters.last().toString(), color = muted, fontSize = 13.sp)
        }
        RangeSlider(
            value = lo.toFloat()..hi.toFloat(),
            onValueChange = { r -> onChange(letters[r.start.roundToInt().coerceIn(0, last)], letters[r.endInclusive.roundToInt().coerceIn(0, last)]) },
            valueRange = 0f..last.toFloat(), steps = last - 1,
            colors = SliderDefaults.colors(
                thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.accent.copy(alpha = 0.2f),
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
    }
}
