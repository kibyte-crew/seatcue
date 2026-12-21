package app.seatcue.ui.home

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider

/**
 * Where the long-press menu's top-left goes (all px, window coordinates): [gap] below the press point [touch] (which is relative to [anchor]'s top-left),
 * its left edge [leftOverhang] left of the finger (its right edge that far right of it when [rtl]), kept [margin] inside the window sides. If it would not fit above [bottomReserved] (0 on a phone: the popup window already excludes the system bars, measured on a Samsung S25-class device: 2915 px of 3120)
 * it goes [gap] ABOVE the press point instead. Never above [margin] from the top.
 */
internal fun alertMenuPosition(
    anchor: IntRect, touch: IntOffset, window: IntSize, popup: IntSize, gap: Int, margin: Int, leftOverhang: Int, bottomReserved: Int, rtl: Boolean = false,
): IntOffset {
    val tx = anchor.left + touch.x
    val ty = anchor.top + touch.y
    val maxX = maxOf(margin, window.width - popup.width - margin)
    // Right-to-left mirrors the placement: the menu's RIGHT edge sits [leftOverhang] right of the finger.
    val x = (if (rtl) tx + leftOverhang - popup.width else tx - leftOverhang).coerceIn(margin, maxX)
    val below = ty + gap
    val fitsBelow = below + popup.height <= window.height - bottomReserved - margin
    val y = if (fitsBelow) below else maxOf(margin, ty - gap - popup.height)
    return IntOffset(x, y)
}

internal class AlertMenuPositionProvider(
    private val touch: IntOffset, private val gap: Int, private val margin: Int, private val leftOverhang: Int, private val bottomReserved: Int,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        alertMenuPosition(anchorBounds, touch, windowSize, popupContentSize, gap, margin, leftOverhang, bottomReserved, layoutDirection == LayoutDirection.Rtl)
}
