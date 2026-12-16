package app.seatcue.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.Motion
import app.seatcue.data.ThemeId
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceScreenTest {
    @get:Rule val rule = createComposeRule()

    private var appearance by mutableStateOf(Appearance(animations = Motion.REDUCED))

    private fun show(initial: Appearance) {
        appearance = initial.copy(animations = Motion.REDUCED)
        rule.mainClock.autoAdvance = true
        rule.setContent { SeatCueTheme(appearance) { AppearanceContent(appearance, onChange = { appearance = it }, onBack = {}) } }
    }

    @Test fun glassIntensityDisabledOutsideFrost() {
        show(Appearance(theme = ThemeId.BOREALIS))
        rule.onNodeWithTag("glass-intensity").assertIsNotEnabled()
        rule.onNodeWithText("Frost theme only").assertExists()
    }

    @Test fun glassIntensityEnabledInFrost() {
        show(Appearance(theme = ThemeId.FROST))
        rule.onNodeWithTag("glass-intensity").assertIsEnabled()
    }

    @Test fun trueBlackDisabledInLight() {
        show(Appearance(mode = Mode.LIGHT))
        rule.onNodeWithTag("true-black").assertIsNotEnabled()
        rule.onNodeWithText("Dark mode only").assertExists()
    }

    @Test fun trueBlackEnabledInDark() {
        show(Appearance(mode = Mode.DARK))
        rule.onNodeWithTag("true-black").assertIsEnabled()
    }

    @Test fun previewButtonNotInsideTile() {
        show(Appearance())
        rule.onNodeWithTag("preview-create-alert").assertExists()
        rule.onNode(hasTestTag("preview-create-alert") and hasAnyAncestor(hasTestTag("preview-tile")), useUnmergedTree = true).assertDoesNotExist()
        val tile = rule.onNodeWithTag("preview-tile").getUnclippedBoundsInRoot()
        val button = rule.onNodeWithTag("preview-create-alert").getUnclippedBoundsInRoot()
        assertTrue("button ${button.top} must sit below the tile's bottom ${tile.bottom}", button.top >= tile.bottom)
    }

    @Test fun choosingAThemeWritesAppearance() {
        show(Appearance())
        rule.onNodeWithTag("theme-Frost").performScrollTo().performClick()
        assertEquals(ThemeId.FROST, appearance.theme)
    }

    @Test fun customColourBecomesTheSeed() {
        show(Appearance())
        rule.onNodeWithTag("palette-custom").performScrollTo().performClick()
        rule.onNodeWithTag("custom-hue").assertExists()
        rule.onNodeWithTag("palette-2").performScrollTo().performClick()
        assertEquals(2, appearance.paletteIndex)
        assertEquals(null, appearance.customSeed)
    }
}
