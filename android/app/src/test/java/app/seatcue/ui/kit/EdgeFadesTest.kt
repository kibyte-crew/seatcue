package app.seatcue.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeFadesTest {
    @get:Rule val compose = createComposeRule()

    private fun theme(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED), content = content) }

    @Test fun bottomFadeMarkerIsNotClickable() {
        theme { BottomFadeBox(60.dp, Modifier.size(200.dp)) { } }
        compose.onNodeWithTag("bottom-fade").assertHasNoClickAction()
    }

    @Test fun bottomFadeLetsTouchesReachTheContentUnderIt() {
        var clicks = 0
        theme { BottomFadeBox(60.dp, Modifier.size(200.dp).testTag("host")) { Box(Modifier.fillMaxSize().clickable { clicks++ }) } }
        compose.onNodeWithTag("host").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height - 5f)) }
        assertEquals("a tap inside the faded zone reaches the content", 1, clicks)
    }

    /** Red behind, blue content on top: the fade must let the red show through at the bottom edge rather than paint a colour of its own. */
    @Test fun bottomFadeRevealsWhatIsBehindAndLeavesTheRestAlone() {
        theme { Box(Modifier.size(100.dp).background(Color.Red).testTag("host")) { BottomFadeBox(40.dp, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().background(Color.Blue)) } } }
        val img = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        val h = img.height; val fade = (40 * (h / 100f)).toInt()
        fun px(y: Int) = img[img.width / 2, y]
        assertTrue("above the fade the content is untouched: ${px(h / 4)}", px(h / 4).blue > 0.98f && px(h / 4).red < 0.02f)
        assertTrue("just inside the fade it is still the content: ${px(h - fade - 1)}", px(h - fade - 1).blue > 0.98f)
        val mid = px(h - fade / 2)
        assertTrue("half way it is a mix of content and backdrop: $mid", mid.blue in 0.3f..0.7f && mid.red in 0.3f..0.7f)
        val edge = px(h - 1)
        assertTrue("at the bottom edge the backdrop shows: $edge", edge.red > 0.9f && edge.blue < 0.1f)
    }

    @Test fun noFadeWhenDisabled() {
        theme { Box(Modifier.size(100.dp).background(Color.Red).testTag("host")) { BottomFadeBox(40.dp, Modifier.fillMaxSize(), enabled = false) { Box(Modifier.fillMaxSize().background(Color.Blue)) } } }
        val img = compose.onNodeWithTag("host").captureToImage().toPixelMap()
        assertTrue("content reaches the edge", img[img.width / 2, img.height - 1].blue > 0.98f)
        compose.onAllNodesWithTag("bottom-fade").assertCountEquals(0)
    }
}
