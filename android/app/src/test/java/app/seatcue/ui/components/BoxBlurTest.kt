package app.seatcue.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxBlurTest {
    private val w = 16
    private val h = 8
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    private fun red(c: Int) = (c ushr 16) and 0xFF

    private val input = IntArray(w * h) { grey(0) }.also { it[4 * w + 8] = grey(255) }

    @Test fun aSingleWhitePixelSpreadsToItsNeighbours() {
        val out = boxBlur(input, w, h, radius = 2, passes = 2)
        assertTrue("neighbour left lit", red(out[4 * w + 7]) > 0)
        assertTrue("neighbour right lit", red(out[4 * w + 9]) > 0)
        assertTrue("neighbour above lit", red(out[3 * w + 8]) > 0)
        assertTrue("neighbour below lit", red(out[5 * w + 8]) > 0)
        assertTrue("the peak is no longer white", red(out[4 * w + 8]) < 255)
        assertTrue("no pixel keeps the hard 0/255 edge: " + out.map(::red).toSet(), out.none { red(it) == 255 })
        assertEquals("far pixels stay black", 0, red(out[0]))
    }

    @Test fun opaqueStaysOpaqueAndInputIsUntouched() {
        val out = boxBlur(input, w, h, radius = 2, passes = 3)
        assertTrue(out.all { (it ushr 24) == 0xFF })
        assertEquals(grey(255), input[4 * w + 8])
    }

    @Test fun aFlatImageStaysFlat() {
        val flat = IntArray(w * h) { grey(100) }
        assertTrue(boxBlur(flat, w, h, 3, 3).all { it == grey(100) })
    }
}
