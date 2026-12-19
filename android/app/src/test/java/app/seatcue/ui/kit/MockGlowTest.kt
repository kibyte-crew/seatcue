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

    @Test fun frostFieldsHaveNoCoreAndFadeSmoothlyFromTheirCentreToClearAtTheirEdge() {
        var blob = app.seatcue.ui.theme.GlowBlob(Color.Unspecified, 0f, 0f, 0f)
        var bg = Color.Unspecified
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK, grain = false)) {
                // The second field sits on the left edge, so sample the first (top right) towards the screen's inside.
                blob = LocalSeatCueTokens.current.glow.first(); bg = LocalSeatCueTokens.current.bg
                Box(Modifier.size(300.dp, 600.dp).testTag("glow")) { MockGlow() }
            }
        }
        val img = rule.onNodeWithTag("glow").captureToImage()
        val px = img.toPixelMap()
        val w = img.width.toFloat(); val h = img.height.toFloat()
        fun at(f: Float) = px[((blob.x - blob.radius * f) * w).toInt().coerceIn(0, img.width - 1), ((blob.y) * h).toInt().coerceIn(0, img.height - 1)].copy(alpha = 1f)
        fun dist(c: Color) = Math.abs(c.red - bg.red) + Math.abs(c.green - bg.green) + Math.abs(c.blue - bg.blue)
        val steps = listOf(0.05f, 0.25f, 0.5f, 0.75f, 0.95f).map { dist(at(it)) }
        assertTrue("the centre shows over the page: ${dist(at(0.05f))}", steps[0] > 0.1f)
        assertTrue("colour decreases strictly outwards, no plateau: $steps", steps.zipWithNext().all { (a, b) -> b < a - 0.01f })
        assertTrue("clear past the radius: ${dist(at(1.05f))}", dist(at(1.05f)) < 0.03f)
    }

    @Test fun frostFieldsAreFourFieldsWithAnElliptical() {
        var glow = emptyList<app.seatcue.ui.theme.GlowBlob>()
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK)) {
                glow = LocalSeatCueTokens.current.glow
                Box(Modifier.size(300.dp, 600.dp)) { MockGlow() }
            }
        }
        rule.waitForIdle()
        assertEquals(4, glow.size)
        assertTrue(glow.all { it.radiusY > 0f })
    }

    /** How rough a 40 px square of a theme's backdrop is: the mean change in colour between neighbouring pixels. A smooth gradient has almost none. */
    private fun roughness(grain: Boolean, theme: ThemeId = ThemeId.FROST): Float {
        rule.setContent {
            SeatCueTheme(Appearance(theme = theme, mode = Mode.DARK, grain = grain)) { Box(Modifier.size(300.dp, 600.dp).testTag("glow")) { MockGlow() } }
        }
        val px = rule.onNodeWithTag("glow").captureToImage().toPixelMap()
        var sum = 0f
        for (x in 150 until 190) for (y in 300 until 340) sum += Math.abs(px[x, y].green - px[x + 1, y].green)
        return sum / (40 * 40)
    }

    @Test fun frostGrainIsPaintedIntoTheBackdropWhenFilmGrainIsOn() {
        val r = roughness(true)
        assertTrue("grain adds texture: $r", r > 0.004f)
    }

    @Test fun frostBackdropIsSmoothWhenFilmGrainIsOff() {
        val r = roughness(false)
        assertTrue("no grain: $r", r < 0.002f)
    }

    @Test fun borealisGrainIsPaintedIntoTheBackdropWhenFilmGrainIsOn() {
        val r = roughness(true, ThemeId.BOREALIS)
        assertTrue("grain adds texture: $r", r > 0.003f)
    }

    @Test fun borealisBackdropIsSmoothWhenFilmGrainIsOff() {
        val r = roughness(false, ThemeId.BOREALIS)
        assertTrue("no grain: $r", r < 0.002f)
    }

    @Test fun materialYouBackdropStaysSmoothBecauseItsGrainTokenIsZero() {
        val r = roughness(true, ThemeId.MATERIAL_YOU)
        assertTrue("no grain token: $r", r < 0.002f)
    }
}
