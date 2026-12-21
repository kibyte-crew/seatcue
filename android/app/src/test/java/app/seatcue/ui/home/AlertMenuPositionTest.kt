package app.seatcue.ui.home

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertMenuPositionTest {
    private val window = IntSize(1080, 2400)
    private val popup = IntSize(540, 300)
    private val anchor = IntRect(40, 600, 1040, 900)

    private fun at(touch: IntOffset, anchor: IntRect = this.anchor, popup: IntSize = this.popup) =
        alertMenuPosition(anchor, touch, window, popup, gap = 24, margin = 36, leftOverhang = 48, bottomReserved = 130)

    @Test fun opensBelowThePressPointWithItsLeftEdgeJustLeftOfTheFinger() {
        // finger at window (440, 700): menu top 24 px below it, left edge 48 px left of it
        assertEquals(IntOffset(392, 724), at(IntOffset(400, 100)))
    }

    @Test fun flipsAboveThePressPointWhenItWouldRunIntoTheNavigationBar() {
        val a = IntRect(40, 1900, 1040, 2200)
        // finger at y = 2100: below would end at 2124 + 300 = 2424 > 2400 - 130 - 36
        assertEquals(IntOffset(392, 2100 - 24 - 300), at(IntOffset(400, 200), a))
    }

    @Test fun staysBelowWhenItJustFits() {
        val a = IntRect(40, 1700, 1040, 2000)
        // finger at y = 1900: bottom 1924 + 300 = 2224 <= 2234
        assertEquals(1924, at(IntOffset(400, 200), a).y)
    }

    @Test fun clampsToTheLeftMargin() {
        assertEquals(36, at(IntOffset(0, 100)).x)
    }

    @Test fun clampsToTheRightMargin() {
        assertEquals(1080 - 540 - 36, at(IntOffset(990, 100)).x)
    }

    @Test fun neverGoesAboveTheTopMargin() {
        val a = IntRect(40, 0, 1040, 400)
        val tall = IntSize(540, 2300)   // fits neither below nor above
        assertEquals(36, at(IntOffset(400, 50), a, tall).y)
    }

    @Test fun rightToLeftMirrorsThePlacementAndItsClamps() {
        val rtl = { touch: IntOffset -> alertMenuPosition(anchor, touch, window, popup, gap = 24, margin = 36, leftOverhang = 48, bottomReserved = 130, rtl = true) }
        // finger at window x = 840: the menu's right edge is 48 px right of it
        assertEquals(840 + 48 - 540, rtl(IntOffset(800, 100)).x)
        assertEquals(36, rtl(IntOffset(0, 100)).x)
        assertEquals(1080 - 540 - 36, rtl(IntOffset(990, 100)).x)
    }
}
