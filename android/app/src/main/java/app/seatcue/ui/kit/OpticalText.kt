package app.seatcue.ui.kit

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import kotlin.math.roundToInt

/** Inter's capital height as a fraction of the font size. */
internal const val CapHeightRatio = 0.727f

/**
 * The one rule for text inside a container: a gap is the VISIBLE space, from the top of the capitals / the baseline to the container's edge, never from a text-box edge.
 *
 * A Compose `Text` box carries font ascent, descent and line-height space above the capitals and below the baseline, so equal padding around it gives unequal visible gaps.
 * [opticalCentred] removes that space: the text's layout box shrinks to exactly the capitals of its first line down to the baseline of its last line (descenders and
 * accents may hang outside, as they do in print). Anything built from that box is then optical:
 *  - centred in a fixed-height pill or button (`contentAlignment` / `verticalAlignment` centre) the capital centre sits on the container's centre, so the gap above the capitals equals the gap below the baseline;
 *  - padded by N dp ([opticalPadding]) the capitals start N dp below the container's top and the baseline ends N dp above its bottom.
 *
 * Baselines are forwarded, so `alignByBaseline` still aligns a trimmed label with a neighbouring mark. [fontSize] must be the size the text is set at.
 */
fun Modifier.opticalCentred(fontSize: TextUnit): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val first = placeable[FirstBaseline]
    val last = placeable[LastBaseline]
    if (first == AlignmentLine.Unspecified || last == AlignmentLine.Unspecified) return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    val cap = (fontSize.toPx() * CapHeightRatio).roundToInt()
    val capTop = first - cap
    val height = constraints.constrainHeight(last - capTop)
    val lastBaseline = last - capTop
    layout(placeable.width, height, mapOf(FirstBaseline to cap, LastBaseline to lastBaseline)) { placeable.place(0, -capTop + (height - lastBaseline) / 2) }
}

/**
 * [opticalCentred] text with [top] of visible space above its first line's capitals and [bottom] below its last line's baseline (both in the container the modifier sits in),
 * and plain [start] / [end] insets.
 */
fun Modifier.opticalPadding(top: Dp, bottom: Dp, fontSize: TextUnit, start: Dp = 0.dp, end: Dp = 0.dp): Modifier =
    padding(start = start, top = top, end = end, bottom = bottom).opticalCentred(fontSize)
