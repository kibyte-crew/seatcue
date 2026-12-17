package app.seatcue.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlin.math.roundToInt

/**
 * A two-handle slider over row letters (A-Z by default): the first and last row of a range, under a "Rows G – K" title and with up to five letters
 * marked along the track. [letters] narrows it to the rows a layout really has. [onChange] gets the new first and last letter, first never after last.
 * [applied] says whether the range is the one in force (the range is accent-coloured then, muted before the first move); [onTitleTap], when given, makes
 * the title a button that puts the range shown into force without moving a handle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RowRangePicker(
    from: Char, to: Char, onChange: (Char, Char) -> Unit, modifier: Modifier = Modifier, letters: List<Char> = ('A'..'Z').toList(),
    applied: Boolean = true, onTitleTap: (() -> Unit)? = null,
) {
    if (letters.size < 2) return
    val t = LocalSeatCueTokens.current
    val last = letters.lastIndex
    fun at(c: Char) = letters.indexOf(c).takeIf { it >= 0 } ?: letters.indexOfFirst { it >= c }.takeIf { it >= 0 } ?: last
    val lo = minOf(at(from), at(to)); val hi = maxOf(at(from), at(to))
    val muted = Contrast.ensure(t.muted, t.bg)
    val range = "${letters[lo]} – ${letters[hi]}"
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.then(if (onTitleTap != null) Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onTitleTap).semantics { contentDescription = "Mark rows $range" } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Rows", color = t.text, fontSize = 14.5.sp)
            Text(range, color = if (applied) Contrast.ensure(t.accent, t.bg) else muted, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            tickIndices(letters.size).forEach { Text(letters[it].toString(), color = muted, fontSize = 11.sp) }
        }
    }
}

/** Up to five evenly spread positions, first and last included. */
internal fun tickIndices(count: Int): List<Int> = if (count <= 5) (0 until count).toList() else (0..4).map { it * (count - 1) / 4 }.distinct()
