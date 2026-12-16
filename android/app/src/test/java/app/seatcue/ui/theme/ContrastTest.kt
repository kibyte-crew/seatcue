package app.seatcue.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test fun contrastRatioBlackWhiteIs21() {
        assertEquals(21.0, Contrast.ratio(Color.Black, Color.White), 0.001)
        assertEquals(1.0, Contrast.ratio(Color.White, Color.White), 0.001)
    }

    @Test fun ensureLeavesPassingTextAlone() {
        assertEquals(Color.White, Contrast.ensure(Color.White, Color.Black))
    }

    @Test fun ensureFixesFailingTextAndKeepsAlpha() {
        val bg = Color(0xFFFFFF00)
        val fixed = Contrast.ensure(Color(0xFFFFE066), bg)
        assertTrue(Contrast.ratio(fixed, bg) >= 4.5)
        val translucent = Contrast.ensure(Color(0x80FFE066), bg)
        assertEquals(0x80 / 255f, translucent.alpha, 0.01f)
    }

    @Test fun ensureWorksOnMidTonesBothWays() {
        for (bg in listOf(Color(0xFF777777), Color(0xFF808080), Color(0xFF5A7396), Color(0xFFB4C8E4))) {
            for (fg in listOf(Color(0xFF7A7A7A), Color.Red, Color.Cyan)) {
                assertTrue("$fg on $bg", Contrast.ratio(Contrast.ensure(fg, bg), bg) >= 4.5)
            }
        }
    }
}
