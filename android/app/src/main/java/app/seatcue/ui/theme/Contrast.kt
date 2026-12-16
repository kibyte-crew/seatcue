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
