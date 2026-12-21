package app.seatcue.ui.kit

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.text.TextLayoutResult
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.data.ThemeId
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.motion.LocalMotion
import app.seatcue.ui.motion.LocalMotionRunning
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.Palettes
import app.seatcue.ui.theme.SeatCueTheme
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class MockKitTest {
    @get:Rule val rule = createComposeRule()

    @Test fun chipExposesSelectedState() {
        rule.setContent {
            SeatCueTheme(Appearance()) {
                MockChip("On", true, {}); MockChip("Off", false, {})
            }
        }
        assertEquals(true, rule.onNodeWithText("On").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, rule.onNodeWithText("Off").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected))
    }

    @Test fun searchFieldHasALabelForScreenReaders() {
        rule.setContent { SeatCueTheme(Appearance()) { SearchField("", "Search movies", {}); SearchField("mon", "Search theatres", {}) } }
        val labels = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.ContentDescription) }
        assertEquals("empty or typed, the field is named by its placeholder", listOf(listOf("Search movies"), listOf("Search theatres")), labels)
    }

    /** What a screen reader gets for a node: the platform node info Compose builds from its semantics. */
    private fun nodeInfo(text: String): android.view.accessibility.AccessibilityNodeInfo {
        val n = rule.onNodeWithText(text).fetchSemanticsNode()
        return (n.root as android.view.View).accessibilityNodeProvider.createAccessibilityNodeInfo(n.id)!!
    }

    @Test fun chipAndCheckRowStateReachesScreenReaders() {
        rule.setContent { SeatCueTheme(Appearance()) { MockChip("ChipOn", true, {}); MockChip("ChipOff", false, {}); CheckRow("RowOn", null, true, {}); CheckRow("RowOff", null, false, {}) } }
        for ((text, on) in listOf("ChipOn" to true, "ChipOff" to false, "RowOn" to true, "RowOff" to false)) {
            val info = nodeInfo(text)
            assertTrue("$text is checkable: the state is announced", info.isCheckable)
            assertEquals("$text checked = selected", on, info.isChecked)
            assertEquals("$text says its state", if (on) "Selected" else "Not selected", info.stateDescription)
            assertTrue("$text is clickable", info.isClickable)
        }
    }

    @Test fun actionChipIsAButtonNotAToggle() {
        rule.setContent { SeatCueTheme(Appearance()) { MockChip("More dates", false, {}, action = true); MockChip("Dec 13", false, {}) } }
        val more = rule.onNodeWithText("More dates").fetchSemanticsNode().config
        assertEquals(androidx.compose.ui.semantics.Role.Button, more.getOrNull(SemanticsProperties.Role))
        assertEquals("no 'not selected' for a button", null, more.getOrNull(SemanticsProperties.Selected))
        assertEquals(androidx.compose.ui.semantics.Role.Checkbox, rule.onNodeWithText("Dec 13").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
    }

    @Test fun chipStaysOneLine() {
        val label = "Asian Lakshmikala Cinepride: Moosapet and a very long suffix 12345"
        rule.setContent { SeatCueTheme(Appearance()) { MockChip(label, false, {}) } }
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(label).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
            .action?.invoke(results)
        assertEquals(1, results.single().lineCount)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun crumbsWrapInsteadOfScrollingOff() {
        // The test font is narrow, so each crumb is made long enough that only two fit a 360 dp line.
        val items = listOf("A", "B", "C", "D").map { it.repeat(95) }
        rule.setContent { SeatCueTheme(Appearance()) { CrumbStrip(items) } }
        val bounds = items.map { rule.onNodeWithText(it).getUnclippedBoundsInRoot() }
        bounds.forEach { assertTrue("crumb inside 360 dp: $it", it.right <= 360.dp && it.left >= 0.dp) }
        assertTrue("the last crumb is on a second line: $bounds", bounds.last().top > bounds.first().bottom)
        assertEquals("the first ones share a line", bounds[0].top, bounds[1].top)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun aLongCrumbStaysOneEllipsizedLineAndDoesNotMakeExtraRows() {
        val long = "Indra Venkataramana Padmavati Kachiguda ".repeat(6).trim()
        rule.setContent { SeatCueTheme(Appearance()) { CrumbStrip(listOf("Avengers", long, "Sun 20 Dec")) } }
        val b = rule.onNodeWithText(long).getUnclippedBoundsInRoot()
        assertEquals("one 24.4 dp line", 24.4f, (b.bottom - b.top).value, 0.6f)
        assertTrue("no wider than the row: $b", b.right <= 360.dp - 21.dp + 0.5.dp && b.left >= 21.dp - 0.5.dp)
    }

    @Test fun crumbsScrollWithTheContentInsteadOfPinning() {
        rule.setContent {
            SeatCueTheme(Appearance()) {
                StepScaffold(3, "T", "Step 3 of 4", "Back", {}, listOf("Pinned?"), "Next", true, {}) { androidx.compose.foundation.layout.Column { repeat(40) { Text("row $it", androidx.compose.ui.Modifier.height(60.dp)) } } }
            }
        }
        val before = rule.onNodeWithText("Pinned?").getUnclippedBoundsInRoot().top
        rule.onNodeWithText("row 0").performTouchInput { swipeUp() }
        rule.waitForIdle()
        val after = rule.onNodeWithText("Pinned?").getUnclippedBoundsInRoot().top
        assertTrue("the crumb moved up with the content: $before -> $after", after < before)
    }

    @Test fun radioCardDrawsRingAndDotWhenSelected() {
        rule.setContent { SeatCueTheme(Appearance()) { RadioCard("On", null, true, {}); RadioCard("Off", null, false, {}) } }
        rule.onAllNodesWithTag("radio-on", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("radio-off", useUnmergedTree = true).assertCountEquals(1)
        val b = rule.onNodeWithTag("radio-on", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("a visible ring, not a glyph dot: $b", b.right - b.left >= 16.dp)
    }

    @Test fun stepScaffoldShowsSegments() {
        rule.setContent {
            SeatCueTheme(Appearance()) {
                StepScaffold(2, "Theatres & dates", "Step 2 of 4", "Back", {}, listOf("Monsoon Static"), "Next", true, {}) { Text("body") }
            }
        }
        rule.onAllNodesWithTag("seg-on").assertCountEquals(2)
        rule.onAllNodesWithTag("seg-off").assertCountEquals(2)
        rule.onNodeWithText("Step 2 of 4").assertExists()
        rule.onNodeWithContentDescription("Next").assertExists()
    }

    @Test fun busyOrbSaysSaving() {
        rule.setContent { SeatCueTheme(Appearance()) { StepOrb(1f, false, true, StepCtaIcon.Check, "Saving…", {}) } }
        rule.onNodeWithContentDescription("Saving…").assertExists()
    }

    @Test fun stepOrbSemanticsCarryTheTargetNotTheAnimatedRing() {
        var progress by mutableFloatStateOf(0.25f)
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.FULL)) { StepOrb(progress, true, false, StepCtaIcon.Arrow, "Next", {}) } }
        rule.mainClock.autoAdvance = false
        progress = 0.75f
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(48)   // a few frames: the new step is composed and the ring has only just started to move
        val range = rule.onNodeWithContentDescription("Next").fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals("accessibility reads the step it goes to at once; only the drawing animates, so the tree is not rebuilt every frame", 0.75f, range.current, 0f)
        rule.mainClock.autoAdvance = true
    }

    @Test fun lastContentScrollsClearOfCta() {
        rule.setContent {
            SeatCueTheme(Appearance()) {
                StepScaffold(2, "T", "S", "Back", {}, emptyList(), "Next", true, {}) {
                    androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(1500.dp))
                    Text("last", modifier = androidx.compose.ui.Modifier.testTag("last"))
                }
            }
        }
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))[0]
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100000f) }
        rule.waitForIdle()
        // The spacer is 56 dp + 2 x SidePad: the last row ends one SidePad above the orb.
        val gap = rule.onNodeWithTag("next").getUnclippedBoundsInRoot().top - rule.onNodeWithTag("last").getUnclippedBoundsInRoot().bottom
        assertTrue("gap was $gap", gap.value >= SidePad.value - 0.5f)
    }

    @Test fun stepScaffoldWithoutStepHasNoBar() {
        rule.setContent { SeatCueTheme(Appearance()) { StepScaffold(null, "Review", "Read it back", "Back", {}, emptyList(), "Go", true, {}) { } } }
        rule.onAllNodesWithTag("seg-on").assertCountEquals(0)
        rule.onAllNodesWithTag("seg-off").assertCountEquals(0)
    }

    @Test fun chipContrastLightFrost() {
        val t = Palettes.tokens(ThemeId.FROST, false, 0, null, null)
        assertTrue(Contrast.ratio(chipTextColor(t, false), t.bg) >= 4.5)
        t.primaryStops.forEach { assertTrue(Contrast.ratio(chipTextColor(t, true), it.compositeOver(t.bg)) >= 4.5) }
    }

    @Test fun motionParkedDisablesMotion() {
        app.seatcue.ui.motion.motionParked = true
        try {
            var motion = true; var running = true
            rule.setContent {
                SeatCueTheme(Appearance(animations = Motion.FULL)) { motion = LocalMotion.current; running = LocalMotionRunning.current }
            }
            assertFalse(motion); assertFalse(running)
        } finally { app.seatcue.ui.motion.motionParked = app.seatcue.ui.motion.MOTION_PARKED }
    }

    @Test fun parkedMotionNeverComposesTheAurora() {
        app.seatcue.ui.motion.motionParked = true
        try {
            rule.setContent {
                SeatCueTheme(Appearance(animations = Motion.FULL)) {
                    app.seatcue.ui.motion.AuroraBackground(emptyList(), emptyList(), app.seatcue.data.Ambience.VIVID, true)
                }
            }
            rule.onAllNodesWithTag(MOCK_GLOW_TAG).assertCountEquals(1)
            rule.onAllNodesWithTag(app.seatcue.ui.motion.AuroraTags.SHADER).assertCountEquals(0)
            rule.onAllNodesWithTag(app.seatcue.ui.motion.AuroraTags.FALLBACK).assertCountEquals(0)
        } finally { app.seatcue.ui.motion.motionParked = app.seatcue.ui.motion.MOTION_PARKED }
    }

    @Test fun monoSelectedChipShowsTick() {
        val mono = Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, 0xFF808080.toInt(), null)
        rule.setContent {
            SeatCueTheme(Appearance()) {
                androidx.compose.runtime.CompositionLocalProvider(app.seatcue.ui.theme.LocalSeatCueTokens provides mono) {
                    MockChip("On", true, {}); MockChip("Off", false, {})
                }
            }
        }
        // One tick, on the selected chip only; colour is not the only cue. The chip's own state ("Selected") is what is announced, so the tick says nothing itself.
        assertEquals(1, rule.onAllNodesWithTag("chip-tick", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithContentDescription("Selected", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun frostDarkSelectedChipShowsTickAndInkText() = frostChipTick(true)
    @Test fun frostLightSelectedChipShowsTickAndInkText() = frostChipTick(false)

    private fun frostChipTick(dark: Boolean) {
        run {
            val frost = Palettes.tokens(ThemeId.FROST, dark, 0, null, null)
            rule.setContent {
                SeatCueTheme(Appearance()) {
                    androidx.compose.runtime.CompositionLocalProvider(app.seatcue.ui.theme.LocalSeatCueTokens provides frost) {
                        MockChip("On", true, {}); MockChip("Off", false, {})
                    }
                }
            }
            assertEquals("dark=$dark", 1, rule.onAllNodesWithTag("chip-tick", useUnmergedTree = true).fetchSemanticsNodes().size)
            assertTrue("dark=$dark", Contrast.ratio(chipTextColor(frost, true), frost.text) >= 4.5)
        }
    }

    @Test fun colouredSelectedChipHasNoTick() {
        rule.setContent { SeatCueTheme(Appearance(theme = ThemeId.MATERIAL_YOU)) { MockChip("On", true, {}) } }
        assertEquals(0, rule.onAllNodesWithTag("chip-tick", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun theCheckRowSubtitleLinkHasA48dpTouchTarget() {
        rule.setContent { SeatCueTheme(Appearance()) { CheckRow("Cinema", "Couldn't check formats. Retry", true, {}, subtitleTag = "sub", onSubtitleClick = {}) } }
        rule.onNodeWithTag("sub").assertTouchTargetAtLeast(label = "subtitle link")
    }
}
