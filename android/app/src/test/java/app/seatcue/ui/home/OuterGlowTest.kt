package app.seatcue.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.seatcue.testutil.SeatCueTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Home hero's glow must never paint inside the (translucent glass) card: an elevation shadow did, as a dark box behind the text. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OuterGlowTest {
    @get:Rule val rule = createComposeRule()

    @Test fun glowIsOutsideTheShapeAndNothingIsPaintedInside() {
        rule.setContent {
            Box(Modifier.size(200.dp).testTag("host")) {
                Box(Modifier.padding(40.dp).size(120.dp).outerGlow(RoundedCornerShape(16.dp), Color.Red, 20.dp))
            }
        }
        val img = rule.onNodeWithTag("host").captureToImage()
        val px = img.toPixelMap()
        // The capture has an opaque page colour; "painted" means different from the far corner, which the glow never reaches.
        val page = px[1, 1]
        fun glowAt(x: Float, y: Float) = px[(img.width * x).toInt(), (img.height * y).toInt()].let { Math.abs(it.green - page.green) + Math.abs(it.blue - page.blue) }
        assertEquals("the card's inside is untouched", 0f, glowAt(0.5f, 0.5f), 0f)
        assertEquals("even next to its edge", 0f, glowAt(0.25f, 0.5f), 0f)
        assertTrue("the glow shows just outside the edge: ${glowAt(0.17f, 0.5f)}", glowAt(0.17f, 0.5f) > 0.02f)
    }
}
