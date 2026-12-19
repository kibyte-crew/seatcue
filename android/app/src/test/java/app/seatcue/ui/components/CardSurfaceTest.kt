package app.seatcue.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import app.seatcue.ui.theme.glassStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardSurfaceTest {
    @get:Rule val rule = createComposeRule()

    private val max = 28.dp

    @Test fun glassZeroIsClear() {
        val g = glassStyle(0f, dark = true, maxBlur = max)
        assertEquals(0.dp, g.blur)
        assertEquals(0.16f, g.tintAlpha, 0.001f)
        assertEquals(0.10f, g.hairlineAlpha, 0.001f)
        assertEquals(0f, g.highlightAlpha, 0f)
    }

    @Test fun glassFullIsHeavy() {
        val g = glassStyle(1f, dark = true, maxBlur = max)
        assertEquals(28.dp, g.blur)
        assertEquals(0.56f, g.tintAlpha, 0.001f)
        assertEquals(0.20f, g.hairlineAlpha, 0.001f)
        assertEquals(0.10f, g.highlightAlpha, 0.001f)
    }

    @Test fun glassMidIsFrosted() {
        val g = glassStyle(0.5f, dark = true, maxBlur = max)
        assertEquals(14.dp, g.blur)
        assertEquals(0.36f, g.tintAlpha, 0.001f)
        assertEquals(0.15f, g.hairlineAlpha, 0.001f)
        assertEquals(0f, g.highlightAlpha, 0.001f)
    }

    @Test fun darkGlassTintsWithTheMocksCardColourAndLandsAtFortyPercentByDefault() {
        val g = glassStyle(0.6f, dark = true, maxBlur = max)
        assertEquals(Color(0xFF181B22), g.tintColor)
        assertEquals(0.40f, g.tintAlpha, 0.001f)
        assertEquals(0.16f, g.hairlineAlpha, 0.001f)
        val alphas = (0..10).map { glassStyle(it / 10f, dark = true, maxBlur = max).tintAlpha }
        assertEquals(alphas.sorted(), alphas)
    }

    @Test fun lightGlassStaysWhite() {
        assertEquals(Color.White, glassStyle(0.6f, dark = false, maxBlur = max).tintColor)
        assertEquals(0.30f + 0.35f * 0.6f, glassStyle(0.6f, dark = false, maxBlur = max).tintAlpha, 0.001f)
    }

    @Test fun glassClampsOutOfRange() {
        assertEquals(glassStyle(1f, true, max), glassStyle(1.4f, true, max))
        assertEquals(glassStyle(0f, false, max), glassStyle(-0.3f, false, max))
    }

    @Test fun glassLightMode() {
        assertEquals(0.475f, glassStyle(0.5f, dark = false, maxBlur = max).tintAlpha, 0.001f)
        assertEquals(0.30f, glassStyle(0f, dark = false, maxBlur = max).tintAlpha, 0.001f)
        assertEquals(0.65f, glassStyle(1f, dark = false, maxBlur = max).tintAlpha, 0.001f)
        assertEquals(0.55f, glassStyle(0f, dark = false, maxBlur = max).hairlineAlpha, 0.001f)
        assertEquals(0.85f, glassStyle(1f, dark = false, maxBlur = max).hairlineAlpha, 0.001f)
    }

    /**
     * The Frost card's colour (centre of a card on a plain `bg` page) at each glass intensity, and the page colour. [haze] provides a
     * Haze state and marks a source behind the card (the API 31+ blur path); without it nothing is in scope (the tint-only path).
     */
    private fun frostPixels(vararg intensities: Float, haze: Boolean): Pair<List<Color>, Color> {
        val intensity = mutableFloatStateOf(intensities.first())
        var page = Color.Unspecified
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK, glassIntensity = intensity.floatValue)) {
                page = LocalSeatCueTokens.current.bg
                val state = remember { HazeState() }
                CompositionLocalProvider(LocalHazeState provides if (haze) state else null) {
                    Box(Modifier.size(120.dp).background(page).testTag("page")) {
                        if (haze) Box(Modifier.fillMaxSize().hazeSource(state))
                        Box(Modifier.size(100.dp).cardSurface(RoundedCornerShape(20.dp)))
                    }
                }
            }
        }
        val pixels = intensities.map {
            intensity.floatValue = it
            rule.waitForIdle()
            val img = rule.onNodeWithTag("page").captureToImage()
            img.toPixelMap()[img.width / 4, img.height / 4].copy(alpha = 1f)
        }
        return pixels to page
    }

    @Test fun frostIntensityTintsTheCardWithoutAHazeBackdrop() {
        // No Haze state in scope (API 30 / a screen without the backdrop): the slider still changes the tint.
        val (px, bg) = frostPixels(0f, 1f, haze = false)
        assertTrue("0 % is ${px[0]}, 100 % is ${px[1]}", px[0].red < px[1].red)
        assertEquals(Color(0xFF181B22).copy(alpha = 0.16f).compositeOver(bg).red, px[0].red, 0.02f)
        assertEquals(Color(0xFF181B22).copy(alpha = 0.56f).compositeOver(bg).red, px[1].red, 0.02f)
    }

    @Test fun frostIntensityTintsTheCardOverAMarkedHazeSource() {
        val (px, _) = frostPixels(0f, 1f, haze = true)
        assertTrue("0 % is ${px[0]}, 100 % is ${px[1]}", px[0].red < px[1].red)
    }

    @Test fun frostCardHonoursAnExplicitEdge() {
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, mode = Mode.DARK)) {
                Box(Modifier.size(120.dp).background(LocalSeatCueTokens.current.bg).testTag("page")) {
                    Box(Modifier.size(100.dp).cardSurface(RoundedCornerShape(20.dp), edge = Color.Red))
                }
            }
        }
        val img = rule.onNodeWithTag("page").captureToImage()
        val px = img.toPixelMap()[0, img.height / 2 - 10]   // on the card's left edge, clear of the corner
        assertTrue("edge pixel is $px", px.red > 0.8f && px.green < 0.2f && px.blue < 0.2f)
    }

    @Test fun materialYouCardStaysTheFlatTokenColour() {
        var card = Color.Unspecified
        var bg = Color.Unspecified
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.MATERIAL_YOU, mode = Mode.DARK, glassIntensity = 1f)) {
                card = LocalSeatCueTokens.current.card; bg = LocalSeatCueTokens.current.bg
                Box(Modifier.size(120.dp).background(bg).testTag("page")) { Box(Modifier.size(100.dp).cardSurface(RoundedCornerShape(20.dp))) }
            }
        }
        val img = rule.onNodeWithTag("page").captureToImage()
        val px = img.toPixelMap()[img.width / 4, img.height / 4]
        val want = card.compositeOver(bg)
        assertEquals(want.red, px.red, 0.01f); assertEquals(want.green, px.green, 0.01f); assertEquals(want.blue, px.blue, 0.01f)
        assertNotEquals("glass intensity must not touch Material You", Color.White.copy(alpha = 0.16f).compositeOver(bg).red, px.red, 0.01f)
    }
}
