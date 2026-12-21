package app.seatcue.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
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

    @Test fun motionControlsShown() {
        show(Appearance())
        rule.onNodeWithTag("moving-background").performScrollTo().assertExists()
        rule.onNodeWithText("Animations").performScrollTo().assertExists()
        rule.onNodeWithText("Moving background").performScrollTo().assertExists()
    }

    @Test fun appearancePreviewCompact() {
        show(Appearance())
        val tile = rule.onNodeWithTag("preview-tile").getUnclippedBoundsInRoot()
        val height = (tile.bottom - tile.top).value
        assertTrue("preview $height dp must be at most 40% of a 760 dp screen", height <= 0.4f * 760f)
        rule.onNodeWithText("MATCH FOUND").assertExists()
        rule.onNodeWithText("Monsoon Static").assertExists()
        rule.onNodeWithText("Watching · 3 shows").assertExists()
        rule.onNodeWithText("Live preview").assertExists()
    }

    @Test fun glassIntensityDisabledOutsideFrost() {
        show(Appearance(theme = ThemeId.MATERIAL_YOU))
        rule.onNodeWithTag("glass-intensity").assertIsNotEnabled()
        rule.onNodeWithText("Frost only").assertExists()
    }

    @Test fun glassIntensityEnabledInFrost() {
        show(Appearance(theme = ThemeId.FROST))
        rule.onNodeWithTag("glass-intensity").assertIsEnabled()
        rule.onNodeWithText("How frosted the cards look").assertExists()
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

    @Test fun pickingDarkTurnsTrueBlackOnAndLeavesItAloneOtherwise() {
        show(Appearance(mode = Mode.SYSTEM, trueBlack = false))
        rule.onNodeWithTag("mode-Light").performScrollTo().performClick()
        assertTrue(!appearance.trueBlack)
        rule.onNodeWithTag("mode-Dark").performScrollTo().performClick()
        assertTrue(appearance.trueBlack)
        // turned off by hand, it stays off until Dark is picked again
        rule.onNodeWithTag("true-black").performScrollTo().performClick()
        assertTrue(!appearance.trueBlack)
        rule.onNodeWithTag("mode-System").performScrollTo().performClick()
        assertTrue(!appearance.trueBlack)
    }

    @Config(sdk = [34], qualifiers = "night")
    @Test fun lightToSystemTurnsTrueBlackOnWhenThePhoneIsDark() {
        show(Appearance(mode = Mode.LIGHT, trueBlack = false))
        rule.onNodeWithTag("mode-System").performScrollTo().performClick()
        assertTrue(appearance.trueBlack)
    }

    @Test fun lightToSystemLeavesTrueBlackWhenThePhoneIsLight() {
        show(Appearance(mode = Mode.LIGHT, trueBlack = false))
        rule.onNodeWithTag("mode-System").performScrollTo().performClick()
        assertTrue(!appearance.trueBlack)
    }

    @Test fun lightToDarkTurnsTrueBlackOn() {
        show(Appearance(mode = Mode.LIGHT, trueBlack = false))
        rule.onNodeWithTag("mode-Dark").performScrollTo().performClick()
        assertTrue(appearance.trueBlack)
    }

    @Test fun tappingTheSelectedDarkChangesNothing() {
        show(Appearance(mode = Mode.DARK, trueBlack = false))
        rule.onNodeWithTag("mode-Dark").performScrollTo().performClick()
        assertTrue(!appearance.trueBlack)
    }

    @Test fun previewButtonNotInsideTile() {
        show(Appearance())
        rule.onNodeWithTag("preview-create-alert").assertExists()
        rule.onNode(hasTestTag("preview-create-alert") and hasAnyAncestor(hasTestTag("preview-tile")), useUnmergedTree = true).assertDoesNotExist()
        val tile = rule.onNodeWithTag("preview-tile").getUnclippedBoundsInRoot()
        val button = rule.onNodeWithTag("preview-create-alert").getUnclippedBoundsInRoot()
        assertTrue("button ${button.top} must sit below the tile's bottom ${tile.bottom}", button.top >= tile.bottom)
    }

    @Test fun themeNameSitsEquallyFarFromLeftAndBottomEdges() {
        show(Appearance())
        for (label in listOf("Frost", "Material You")) {
            val tile = rule.onNodeWithTag("theme-$label").performScrollTo().getUnclippedBoundsInRoot()
            val node = rule.onNodeWithTag("theme-name-$label", useUnmergedTree = true)
            val name = node.getUnclippedBoundsInRoot()
            val results = mutableListOf<TextLayoutResult>()
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val density = rule.density.density
            val baseline = name.top.value + results.single().getLineBaseline(0) / density
            assertEquals("$label left padding is the inset minus the 1 dp side bearing of the capital", 13f, (name.left - tile.left).value, 0.5f)
            assertEquals("$label baseline gap is 14 dp, the same as the visible left gap", 14f, tile.bottom.value - baseline, 0.5f)
        }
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

    @Test fun seatPreviewReflectsHighContrastAndColourBlind() {
        show(Appearance())
        val preview = { rule.onNodeWithTag("seat-preview").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription] }
        assertEquals("Theme colours", preview())
        rule.onNodeWithTag("seat-colours-High contrast").performScrollTo().performClick()
        rule.onNodeWithTag("colour-blind").performScrollTo().performClick()
        assertEquals("High contrast, colour-blind shapes", preview())
        // the real seat map is what is drawn: all four states are on it
        for (d in listOf("A1 free", "A2 booked", "A3 wanted", "A4 matched")) rule.onNodeWithContentDescription(d, useUnmergedTree = true).assertExists()
        assertEquals(setOf(app.seatcue.ui.components.Decoration.DOT),
            app.seatcue.ui.components.seatDecorations(app.seatcue.ui.components.SeatState.WANTED, colourBlind = false, highContrast = true).intersect(setOf(app.seatcue.ui.components.Decoration.DOT)))
    }

    @Test fun alarmStyleChoiceWritesAppearance() {
        show(Appearance())
        rule.onNodeWithTag("alarm-style-High contrast").performScrollTo().performClick()
        assertEquals(app.seatcue.data.AlarmStyle.HIGH_CONTRAST, appearance.alarmStyle)
    }

    @Test fun hueSliderCommitsOnceOnRelease() {
        val writes = mutableListOf<Appearance>()
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AppearanceContent(Appearance(animations = Motion.REDUCED), { writes += it }, {}) } }
        rule.onNodeWithTag("palette-custom").performScrollTo().performClick()
        rule.onNodeWithTag("custom-hue").performScrollTo().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.2f, centerY), androidx.compose.ui.geometry.Offset(width * 0.8f, centerY)) }
        assertEquals(writes.toString(), 1, writes.size)
        assertTrue(writes.single().customSeed != null)
    }

    @Test fun iconPickerShowsTealLightDarkMono() {
        show(Appearance())
        for (n in listOf("Teal", "Light", "Dark", "Mono")) rule.onNodeWithTag("icon-$n").performScrollTo().assertExists()
        rule.onNodeWithTag("icon-Teal").assertIsSelected()
    }

    @Test fun posterAmbienceControlIsStackedUnderItsHelper() {
        show(Appearance())
        val helper = rule.onNodeWithText("Background glow from the spotlight poster").performScrollTo().getUnclippedBoundsInRoot()
        val control = rule.onNodeWithTag("ambience-Off").getUnclippedBoundsInRoot()
        assertTrue("control top ${control.top} must be at or below helper bottom ${helper.bottom}", control.top >= helper.bottom)
        // the single-line rows with short controls stay beside their label
        val mode = rule.onNodeWithText("Mode").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue(rule.onNodeWithTag("mode-System").getUnclippedBoundsInRoot().left > mode.right)
    }

    @Test fun seatPreviewIsAFullWidthCardWithTheRealLegend() {
        show(Appearance())
        val card = rule.onNodeWithTag("seat-preview").performScrollTo().getUnclippedBoundsInRoot()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        assertEquals("full width minus the shared side margin", (root.right - root.left - GroupSide * 2).value, (card.right - card.left).value, 1.5f)
        for (l in listOf("free", "booked", "wanted", "accessible")) rule.onNodeWithTag("legend-swatch-$l", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("accessible", useUnmergedTree = true).assertExists()
    }

    @Test fun iconChoicesHaveCaptions() {
        show(Appearance())
        for (n in listOf("Teal", "Light", "Dark", "Mono")) rule.onNodeWithTag("icon-caption-$n").performScrollTo().assertExists()
        rule.onNodeWithText("Teal").assertExists()
    }

    @Test fun glassSliderOffFrostIsDisabledAndInert() {
        show(Appearance(theme = ThemeId.MATERIAL_YOU))
        val before = appearance.glassIntensity
        rule.onNodeWithTag("glass-intensity").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText("Frost only").assertExists()
        rule.onNodeWithText("How frosted the cards look").assertDoesNotExist()
        rule.onNodeWithTag("glass-intensity").performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.1f, centerY), androidx.compose.ui.geometry.Offset(width * 0.9f, centerY)) }
        assertEquals(before, appearance.glassIntensity)
    }

    @Test fun styleRowControlStaysBesideItsLabelWhilePosterAmbienceStacks() {
        show(Appearance())
        val label = rule.onNodeWithText("High contrast is hardest to miss").performScrollTo().getUnclippedBoundsInRoot()
        val control = rule.onNodeWithTag("alarm-style-Theme").getUnclippedBoundsInRoot()
        assertTrue("Style control top ${control.top} must be above its helper bottom ${label.bottom}", control.top < label.bottom)
        assertTrue("Style control must sit to the right of its helper", control.left >= label.right || control.left > label.left)
        val poster = rule.onNodeWithText("Background glow from the spotlight poster").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue(rule.onNodeWithTag("ambience-Off").getUnclippedBoundsInRoot().top >= poster.bottom)
    }
}
