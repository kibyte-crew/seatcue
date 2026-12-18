package app.seatcue.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import dev.chrisbanes.haze.HazeState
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
class MockGlowTest {
    @get:Rule val rule = createComposeRule()

    /** How many backdrop areas (sources) the Haze state has registered; Haze keeps them behind an internal accessor. */
    private fun HazeState.sources(): Int = (HazeState::class.java.getMethod("getAreas\$haze_root_haze").invoke(this) as List<*>).size

    @Test fun marksItselfAsTheHazeSourceWhenAStateIsProvided() {
        val state = HazeState()
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK)) {
                CompositionLocalProvider(LocalHazeState provides state) { Box(Modifier.size(200.dp)) { MockGlow() } }
            }
        }
        rule.waitForIdle()
        assertEquals("the parked background is the backdrop glass cards blur", 1, state.sources())
    }

    @Test fun withoutAHazeStateItRegistersNothing() {
        val state = HazeState()
        rule.setContent { SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK)) { Box(Modifier.size(200.dp)) { MockGlow() } } }
        rule.waitForIdle()
        assertEquals(0, state.sources())
    }

    private fun Color.near(o: Color, eps: Float = 0.02f) = Math.abs(red - o.red) < eps && Math.abs(green - o.green) < eps && Math.abs(blue - o.blue) < eps

    @Test fun frostShapesAreSolidAcrossTheirCoreAndFadeOnlyAtTheRim() {
        var blob = app.seatcue.ui.theme.GlowBlob(Color.Unspecified, 0f, 0f, 0f)
        var bg = Color.Unspecified
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK)) {
                blob = LocalSeatCueTokens.current.glow.first(); bg = LocalSeatCueTokens.current.bg
                Box(Modifier.size(300.dp, 600.dp).testTag("glow")) { MockGlow() }
            }
        }
        val img = rule.onNodeWithTag("glow").captureToImage()
        val px = img.toPixelMap()
        val w = img.width.toFloat(); val h = img.height.toFloat()
        fun at(dx: Float) = px[((blob.x + dx) * w).toInt(), (blob.y * h).toInt()].copy(alpha = 1f)
        val centre = at(0f)
        assertTrue("the shape shows over the page: $centre vs $bg", !centre.near(bg, 0.05f))
        // Halfway to the rim and at the core's edge it is still the full colour: a disc, so the blur has an edge to work on.
        assertTrue("plateau at 50 % of the radius: ${at(-blob.radius * 0.5f)} vs $centre", at(-blob.radius * 0.5f).near(centre))
        assertTrue("plateau at 85 % of the radius: ${at(-blob.radius * 0.85f)} vs $centre", at(-blob.radius * 0.85f).near(centre))
        // Past the radius it is the page again, and the rim between is a short fade, not a hard cut: a mid-rim point is in between.
        assertTrue("clear beyond the radius: ${at(-blob.radius * 1.05f)} vs $bg", at(-blob.radius * 1.05f).near(bg, 0.03f))
        val rim = at(-blob.radius * (blob.core + 1f) / 2f)
        assertTrue("mid-rim $rim is neither the full colour nor the page", !rim.near(centre, 0.01f) && !rim.near(bg, 0.01f))
    }
}
