package app.seatcue.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

/** WCAG 2.x contrast. Colours are compared as opaque; composite translucent ones over their background first. */
object Contrast {
    private fun channel(c: Float): Double = c.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }

    private fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /**
     * [c] moved the least that reads at [strongMin] on every one of [strong] and at [softMin] on every one of [soft]: the two tiers of
     * a Frost caption (4.5:1 on the page, 3:1 where a glass card sits on a backdrop shape). All the surfaces must be on the same side of
     * the light/dark pivot, as Frost's are, so one direction of travel serves them all.
     */
    fun ensureTwoTier(c: Color, strong: List<Color>, soft: List<Color>, strongMin: Double = 4.5, softMin: Double = 3.0): Color =
        soft.fold(strong.fold(c) { acc, b -> ensure(acc, b, strongMin) }) { acc, b -> ensure(acc, b, softMin) }

    /**
     * [text] if it already reads on [bg]; otherwise [text] moved the least distance towards black (light bg) or white (dark bg)
     * that reaches [min]. Hue and alpha are kept as far as the move allows; the end of the move (pure black/white) always passes.
     */
    fun ensure(text: Color, bg: Color, min: Double = 4.5): Color {
        if (ratio(text, bg) >= min) return text
        val target = if (luminance(bg) > 0.179) Color.Black else Color.White
        fun at(t: Float) = lerp(text, target, t).copy(alpha = text.alpha)
        var lo = 0f
        var hi = 1f
        repeat(20) {
            val mid = (lo + hi) / 2
            if (ratio(at(mid), bg) >= min) hi = mid else lo = mid
        }
        return at(hi)
    }
}
