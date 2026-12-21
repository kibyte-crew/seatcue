package app.seatcue.ui.create

import app.seatcue.ui.kit.assertTouchTargetAtLeast
import app.seatcue.ui.kit.assertOpticallyCentredText
import android.content.Context
import android.view.accessibility.AccessibilityManager as PlatformAccessibilityManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.seatcue.core.bms.Theatre
import app.seatcue.core.model.RowRange
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import app.seatcue.core.bms.Movie
import app.seatcue.core.model.SeatLayout
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click as touchClick
import app.seatcue.data.Appearance
import app.seatcue.data.Intervals
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.ui.motion.MotionSpec
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CreateScreenTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    private fun click(tag: String) { compose.onNodeWithTag(tag).performClick(); compose.waitForIdle() }
    // The pinned Next button may sit over a chip scrolled to the bottom edge, so click through semantics rather than at a point.
    private fun clickText(text: String) { compose.onNodeWithText(text).performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }

    private var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null
    private var exited = 0
    private var themeTokens: app.seatcue.ui.theme.SeatCueTokens? = null

    /** The system font scale the screen is drawn at (a state, so a test can change it between checks). */
    private var fontScale by mutableStateOf(1f)
    private var themeId = app.seatcue.data.ThemeId.FROST

    private fun setScreen(backend: FakeBackend, motion: Motion = Motion.REDUCED, accessibility: AccessibilityManager? = null): CreateViewModel {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = CreateViewModel(backend, scope, { TODAY }, probeDebounceMs = 0)
        compose.setContent {
            backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalAccessibilityManager provides (accessibility ?: LocalAccessibilityManager.current),
            ) {
                SeatCueTheme(Appearance(theme = themeId, animations = motion, movingBackground = false)) {
                    themeTokens = app.seatcue.ui.theme.LocalSeatCueTokens.current
                    CreateContent(vm, Intervals(), null, onDone = {}, onExit = { exited++ }, today = TODAY)
                }
            }
        }
        compose.waitForIdle()
        return vm
    }

    private fun focusSearch() { compose.onNode(hasSetTextAction()).performClick(); compose.waitForIdle() }
    private fun movies(n: Int) = (1..n).map { Movie("ET$it", "G$it", "Movie $it", null) }
    private val thumbRows = hasTestTag("movie-row") and hasAnyDescendant(hasTestTag("movie-thumb"))

    @Test fun focusShowsTopTen() {
        setScreen(FakeBackend().apply { nowShowing = movies(12) })
        compose.onAllNodesWithTag("movie-row").assertCountEquals(0)
        focusSearch()
        compose.onAllNodesWithTag("movie-row").assertCountEquals(10)
    }

    @Test fun typingShowsResultsWithPosters() {
        setScreen(FakeBackend())
        focusSearch()
        compose.onNode(hasSetTextAction()).performTextInput("mon")
        compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
        compose.onAllNodes(thumbRows, useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithTag("movie-row").assertCountEquals(1)
        compose.onNodeWithTag("typed-row").assertTextContains("Use \"mon\" as typed")
    }

    @Test fun choosingClosesDropdownAndSelectsTile() {
        val vm = setScreen(FakeBackend())
        focusSearch()
        compose.onAllNodesWithTag("movie-row")[0].performClick(); compose.waitForIdle()
        compose.onAllNodesWithTag("movie-row").assertCountEquals(0)
        compose.onNodeWithTag("poster-ET00100").assertIsSelected()
        compose.onNodeWithText("Chosen:", substring = true).assertDoesNotExist()
        assertEquals(MOVIE, vm.state.value.draft.movie)
    }

    @Test fun longTeluguTitleOneLine() {
        val title = "ఇదుపు కాయితం — a very long subtitle for testing"
        setScreen(FakeBackend().apply { nowShowing = listOf(Movie("ET9", "G9", title, null)) })
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("poster-title-ET9", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        assertEquals(1, results.single().lineCount)
        assertTrue(results.single().hasVisualOverflow)   // ellipsised, not spilling out of the tile
    }

    @Test fun stepHeaderShowsStep1of4() {
        setScreen(FakeBackend())
        compose.onNodeWithTag("step-title").assertTextEquals("Pick a movie")
        compose.onNodeWithText("Step 1 of 4").assertExists()
        compose.onAllNodesWithTag("seg-on").assertCountEquals(1)
        compose.onAllNodesWithTag("seg-off").assertCountEquals(3)
    }

    @Test fun topMoviesFailureShowsRetry() {
        val b = FakeBackend().apply { failListings = true }
        setScreen(b)
        compose.onNodeWithText("Couldn't load movies").assertExists()
        b.failListings = false
        click("movies-retry")
        compose.onNodeWithTag("poster-ET00100").assertExists()
        compose.onNodeWithText("Couldn't load movies").assertDoesNotExist()
    }

    @Test fun cityChipOpensTheSheetAndPickingChangesCity() {
        val b = FakeBackend()
        val vm = setScreen(b)
        click("city-chip")
        compose.onNodeWithTag("city-sheet").assertExists()
        compose.onNodeWithText("Mumbai").performClick(); compose.waitForIdle()
        assertEquals("Mumbai", vm.state.value.draft.city!!.name)
        assertEquals("Mumbai", b.savedCity!!.name)
        compose.onNodeWithTag("city-chip").assertTextContains("Mumbai", substring = true)
    }

    @Test fun backWithTheCitySheetOpenClosesItAndStaysOnStep1() {
        setScreen(FakeBackend())
        click("city-chip")
        compose.onNodeWithTag("city-sheet").assertExists()
        compose.runOnUiThread { backDispatcher!!.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag("city-sheet").assertDoesNotExist()
        compose.onNodeWithTag("step-title").assertTextEquals("Pick a movie")
        assertEquals(0, exited)
    }

    @Test fun typedRowStaysVisibleWithEightResults() {
        setScreen(FakeBackend().apply { found = movies(8) })
        focusSearch()
        compose.onNode(hasSetTextAction()).performTextInput("mov")
        compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
        compose.onAllNodesWithTag("movie-row").assertCountEquals(8)
        // Pinned under the scrolling list, not inside it, so 8 results cannot push it out of reach.
        compose.onNodeWithTag("typed-row").assertExists()
        compose.onNode(hasTestTag("typed-row") and hasAnyAncestor(hasTestTag("movie-dropdown"))).assertDoesNotExist()
    }

    @Test fun searchFieldKeepsItsHeightWhileTyping() {
        setScreen(FakeBackend())
        val empty = compose.onNodeWithTag("movie-search").fetchSemanticsNode().size.height
        focusSearch()
        compose.onNode(hasSetTextAction()).performTextInput("moon")
        compose.waitForIdle()
        assertEquals(empty, compose.onNodeWithTag("movie-search").fetchSemanticsNode().size.height)
    }

    @Test fun languageGroupShowsAnyBeforeAMovieIsChosen() {
        val vm = setScreen(FakeBackend())
        compose.onNodeWithText("LANGUAGE").assertExists()
        compose.onNodeWithText("Any").assertIsSelected()
        assertEquals(null, vm.state.value.draft.movie)
    }

    // ---- Step 2: theatres & dates ----

    private fun toStep2(b: FakeBackend): CreateViewModel {
        val vm = setScreen(b)
        click("poster-ET00100"); click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Theatres & dates")
        return vm
    }
    private fun theatreSearch() = compose.onNode(hasSetTextAction())
    private fun pickTheatre(query: String) {
        theatreSearch().performClick(); compose.waitForIdle()
        theatreSearch().performTextInput(query); compose.waitForIdle()
        // The test screen is tiny: the pinned Next sits over the option, so click through semantics.
        compose.onAllNodesWithTag("theatre-option")[0].performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
    }
    private fun lineCount(inTag: String, text: String): Int {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text) and hasAnyAncestor(hasTestTag(inTag)), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().lineCount
    }
    private val manyTheatres = (1..30).map { Theatre("T$it", if (it == 7) "ALLU Cinemas: Kokapet" else "Theatre $it", "Area $it") }

    @Test fun noEndlessListBeforeSearch() {
        toStep2(FakeBackend().apply { theatres = manyTheatres })
        compose.onAllNodesWithTag("theatre-option").assertCountEquals(0)
        compose.onAllNodesWithTag("theatre-row").assertCountEquals(0)
        compose.onNodeWithText("Theatre 3").assertDoesNotExist()
    }

    @Test fun dropdownFiltersAllTheatres() {
        toStep2(FakeBackend().apply { theatres = manyTheatres })
        theatreSearch().performClick(); compose.waitForIdle()
        // All 30 are in the dropdown's lazy list before typing (the viewport shows only some).
        assertEquals(30, compose.onNodeWithTag("theatre-dropdown").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.CollectionInfo].rowCount)
        theatreSearch().performTextInput("allu"); compose.waitForIdle()
        compose.onAllNodesWithTag("theatre-option").assertCountEquals(1)
        compose.onNodeWithText("ALLU Cinemas: Kokapet").assertExists()
        compose.onAllNodes(hasTestTag("theatre-option") and hasAnyDescendant(hasTestTag("theatre-logo")), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun pickedTheatreShowsFormatsLine() {
        val b = FakeBackend().apply { screenFormats["A"] = setOf("LASER 4K ATMOS", "DOLBY CINEMA") }
        toStep2(b)
        pickTheatre("allu")
        compose.onAllNodesWithTag("theatre-option").assertCountEquals(0)
        compose.onNodeWithText("Dolby Cinema · Laser 4K Atmos").assertExists()
        compose.onNodeWithTag("theatre-row").assertIsSelected()
    }

    @Test fun untickRemovesTheTheatre() {
        val vm = toStep2(FakeBackend())
        pickTheatre("allu")
        assertEquals(1, vm.state.value.draft.theatres.size)
        compose.onNodeWithTag("theatre-row").performClick(); compose.waitForIdle()
        assertEquals(0, vm.state.value.draft.theatres.size)
        compose.onAllNodesWithTag("theatre-row").assertCountEquals(0)
    }

    @Test fun longTheatreNameEllipsizes() {
        val name = "Asian Lakshmikala Cinepride: Moosapet"
        val b = FakeBackend().apply { theatres = listOf(Theatre("L", name, "A very long address line that goes on and on, Moosapet, Hyderabad, Telangana 500018")) }
        toStep2(b)
        theatreSearch().performClick(); compose.waitForIdle()
        compose.onNodeWithText(name).assertExists()
        assertEquals(1, lineCount("theatre-option", name))
        assertEquals(1, lineCount("theatre-option", "A very long address line that goes on and on, Moosapet, Hyderabad, Telangana 500018"))
    }

    @Test fun searchFallbackTheatresUseMonogram() {
        val b = FakeBackend().apply { theatresFromSearch = true; logos = emptyMap(); screenFormats["A"] = emptySet() }
        val vm = toStep2(b)
        assertEquals(app.seatcue.core.bms.TheatreMark.Monogram("AL"), vm.state.value.logoFor("A", "ALLU Cinemas: Kokapet"))
        pickTheatre("allu")
        compose.onAllNodes(hasTestTag("theatre-row") and hasAnyDescendant(hasTestTag("theatre-logo")), useUnmergedTree = true).assertCountEquals(1)
        compose.onNode(hasText("AL") and hasAnyAncestor(hasTestTag("theatre-row")), useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Looking up formats…").assertDoesNotExist()
    }

    @Test fun monogramColoursLegibleInFrost() {
        for ((theme, dark) in listOf(app.seatcue.data.ThemeId.FROST to false, app.seatcue.data.ThemeId.FROST to true)) {
            val t = app.seatcue.ui.theme.Palettes.tokens(theme, dark, 0, null, null)
            val (tile, ink) = app.seatcue.ui.components.monogramColors(t)
            assertTrue("$theme dark=$dark", app.seatcue.ui.theme.Contrast.ratio(ink, tile) >= 4.5)
        }
    }

    @Test fun monogramRendersLegibly() {
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) { app.seatcue.ui.components.TheatreLogo(app.seatcue.core.bms.TheatreMark.Monogram("AL"), "ALLU Cinemas: Kokapet") }
        }
        compose.onNodeWithText("AL").assertExists()
        compose.onNodeWithTag("theatre-logo", useUnmergedTree = true).assertWidthIsEqualTo(32.dp).assertHeightIsEqualTo(32.dp)
    }

    @Test fun weekendDateChipOneLine() {
        toStep2(FakeBackend())
        compose.onNodeWithText("Sat 13 · Weekend").performScrollTo()
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Sat 13 · Weekend", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        assertEquals(1, results.single().lineCount)
    }

    private fun dateChipCount() = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("date chip") { n ->
        androidx.compose.ui.semantics.SemanticsProperties.TestTag in n.config && n.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].startsWith("date-")
    }).fetchSemanticsNodes().size

    @Test fun datesShowSevenThenMore() {
        toStep2(FakeBackend())
        assertEquals(7, dateChipCount())
        compose.onNodeWithTag("dates-more").assertExists()
        compose.onNodeWithText("More dates").assertExists()
    }

    @Test fun moreDatesRevealsAll() {
        toStep2(FakeBackend())
        compose.onNodeWithTag("dates-more").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(14, dateChipCount())
        compose.onAllNodesWithTag("dates-more").assertCountEquals(0)
    }

    @Test fun moreDatesNamesHiddenPremiere() {
        toStep2(FakeBackend().apply { releaseDate = TODAY.plusDays(10) })   // days 0-9 are Premiere, day 10 is Opening day
        compose.onNodeWithTag("dates-more").assertTextContains("More dates · Premiere", substring = false)
    }

    @Test fun selectedHiddenDateStartsExpanded() {
        val b = FakeBackend()
        val vm = setScreen(b)
        click("poster-ET00100")
        vm.toggleDate(TODAY.plusDays(10)); compose.waitForIdle()
        click("next")
        assertEquals(14, dateChipCount())
        compose.onAllNodesWithTag("dates-more").assertCountEquals(0)
    }

    @Test fun step2LastChipScrollsClearOfControls() {
        toStep2(FakeBackend())
        repeat(6) { compose.onRoot().performTouchInput { swipeUp() } }
        compose.waitForIdle()
        val chip = compose.onNodeWithTag("time-custom").getUnclippedBoundsInRoot().bottom
        val controlsTop = minOf(
            compose.onNodeWithTag("next").getUnclippedBoundsInRoot().top,
            compose.onNodeWithTag("cta-hint").getUnclippedBoundsInRoot().top,
        )
        assertTrue("the last chip bottom $chip must clear the controls top $controlsTop", chip <= controlsTop)
    }

    private fun assertFadeCoversControls() {
        val fade = compose.onNodeWithTag("bottom-fade").getUnclippedBoundsInRoot()
        val controlsTop = minOf(
            compose.onNodeWithTag("next").getUnclippedBoundsInRoot().top,
            compose.onNodeWithTag("cta-hint").getUnclippedBoundsInRoot().top,
        )
        val rootBottom = compose.onRoot().getUnclippedBoundsInRoot().bottom
        assertTrue("fade top ${fade.top} must be at or above the controls top $controlsTop", fade.top <= controlsTop)
        assertEquals("the fade reaches the screen bottom", rootBottom.value, fade.bottom.value, 0.5f)
    }

    @Test fun step2FadeCoversTheControlsAtRest() {
        toStep2(FakeBackend())
        compose.onAllNodesWithTag("bottom-fade").assertCountEquals(1)
        assertFadeCoversControls()
    }

    @Test fun step2FadeCoversTheWrappedHintAtLargeText() {
        toStep2(FakeBackend())
        fontScale = 2f; compose.waitForIdle()
        assertFadeCoversControls()
    }

    // ---- Create step button (owner pick C): round arrow with a step ring ----

    private val progressOf get() = compose.onNodeWithTag("next").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current

    @Test fun ctaIsRoundAtBottomEnd() {
        toStep2(FakeBackend())
        compose.onNodeWithTag("next").assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp).assertContentDescriptionContains("Next")
        val orb = compose.onNodeWithTag("next").getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertEquals(root.right.value - app.seatcue.ui.kit.SidePad.value, orb.right.value, 0.5f)
    }

    @Test fun ctaRingShowsStepProgress() {
        val vm = toStep2(FakeBackend())
        assertEquals(0.5f, progressOf, 0.001f)
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        click("next"); click("next"); click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        assertEquals(1f, compose.onNodeWithTag("start-watching").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current, 0.001f)
    }

    @Test fun disabledCtaShowsHint() {
        val vm = toStep2(FakeBackend())
        compose.onNodeWithTag("cta-hint").assertTextEquals("Pick a theatre and a date")
        compose.onNodeWithTag("next").assertIsNotEnabled()
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        compose.onAllNodesWithTag("cta-hint").assertCountEquals(0)
        compose.onNodeWithTag("next").assertIsEnabled()
    }

    @Test fun reviewCtaIsStartWatching() {
        val b = FakeBackend().apply { createGate = kotlinx.coroutines.CompletableDeferred() }
        val vm = toStep2(b)
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        click("next"); click("next"); click("next")
        compose.onNodeWithTag("start-watching").assertContentDescriptionContains("Start watching")
        click("start-watching")
        compose.onNodeWithTag("start-watching").assertContentDescriptionContains("Saving…")
        compose.onNodeWithTag("start-watching").assertIsNotEnabled()
        b.createGate!!.complete(Unit); compose.waitForIdle()
    }

    private fun toNextWithMovie(motion: Motion) {
        setScreen(FakeBackend(), motion)
        click("poster-ET00100")
        assertEquals(0.25f, progressOf, 0.001f)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("next").performClick()
    }

    @Test fun ringSemanticsHoldTheTargetWhileTheSlideRuns() {
        // The ring itself is drawn from the animated value (not visible to semantics); what accessibility reads is the step it goes to, from the
        // first frame, so the semantics tree is not rebuilt on every frame of the slide.
        toNextWithMovie(Motion.FULL)
        compose.mainClock.advanceTimeBy(MotionSpec.TRANSITION / 2L)
        assertEquals("mid-slide", 0.5f, progressOf, 0.001f)
        compose.mainClock.advanceTimeBy(MotionSpec.TRANSITION / 2L + 100)
        assertEquals(0.5f, progressOf, 0.001f)
    }

    @Test fun oneOrbDuringSlide() {
        toNextWithMovie(Motion.FULL)
        compose.mainClock.advanceTimeBy(150)
        compose.onAllNodesWithTag("next").assertCountEquals(1)
    }

    @Test fun ringSnapsUnderReducedMotion() {
        toNextWithMovie(Motion.REDUCED)
        // A few frames for the click to reach the state and recompose; far less than the slide-length tween.
        compose.mainClock.advanceTimeBy(48)
        assertEquals(0.5f, progressOf, 0.001f)
    }

    @Test fun logoOnlyChipHasFullName() {
        toStep2(FakeBackend().apply { screenFormats["A"] = setOf("DOLBY CINEMA") })
        pickTheatre("allu")
        compose.onNodeWithTag("format-0").assertContentDescriptionContains("Dolby Cinema")
        compose.onNodeWithTag("format-0").performScrollTo()
        compose.onAllNodes(hasText("Dolby Cinema") and hasAnyAncestor(hasTestTag("format-0")), useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Format fit per theatre ----

    private fun fitBackend() = FakeBackend().apply {
        theatres = listOf(Theatre("A", "ALLU Cinemas: Kokapet", "Kokapet"), Theatre("B", "PVR Nexus Mall", "Kukatpally"))
        screenFormats["A"] = setOf("DOLBY CINEMA", "LASER 4K ATMOS"); screenFormats["B"] = setOf("4DX")
    }
    private fun toFitStep(b: FakeBackend): CreateViewModel { val vm = toStep2(b); pickTheatre("allu"); pickTheatre("pvr"); return vm }
    private fun subLine(i: Int) = compose.onAllNodesWithTag("theatre-sub", useUnmergedTree = true)[i]
    private fun subColor(i: Int): androidx.compose.ui.graphics.Color {
        val r = mutableListOf<TextLayoutResult>()
        subLine(i).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
        return r.single().layoutInput.style.color
    }

    @Test fun subLineListsFormatsWhileAny() {
        toFitStep(fitBackend())
        subLine(0).assertTextEquals("Dolby Cinema · Laser 4K Atmos")
        subLine(1).assertTextEquals("4DX")
    }

    @Test fun theatreSubLineDedupesFormatsIgnoringCase() {
        val f = TheatreFormats.Ready(setOf("HDR BY BARCO", "HDR By Barco", "M B LUXE", "BARCO FLAGSHIP  DOLBY ATMOS"))
        assertEquals("Barco Flagship Dolby Atmos · HDR by Barco · M B Luxe", theatreSubLine("A", f, null, null).text)
    }

    @Test fun subLineShowsListsTick() {
        val vm = toFitStep(fitBackend())
        vm.selectFormat("DOLBY CINEMA"); compose.waitForIdle()
        subLine(0).assertTextEquals("Lists Dolby Cinema ✓")
        val tk = themeTokens!!
        assertEquals(app.seatcue.ui.theme.Contrast.ensure(tk.muted, tk.bg), subColor(0))
    }

    @Test fun subLineWarnsNeverListed() {
        val vm = toFitStep(fitBackend())
        vm.selectFormat("DOLBY CINEMA"); compose.waitForIdle()
        subLine(1).assertTextEquals("Never listed Dolby Cinema")
        assertEquals(themeTokens!!.warning, subColor(1))
    }

    @Test fun subLineLoadingStaysLoading() {
        val vm = toFitStep(fitBackend().apply { stuckFormatsFor += "B" })
        vm.selectFormat("DOLBY CINEMA"); compose.waitForIdle()
        subLine(0).assertTextEquals("Lists Dolby Cinema ✓")   // the format is selected, yet the still-loading theatre keeps saying so
        subLine(1).assertTextEquals("Looking up formats…")
    }

    @Test fun formatChipsCarryNoCount() {
        toFitStep(fitBackend())   // 4DX is listed by one of two ticked theatres
        compose.onNode(hasContentDescription("4DX")).performScrollTo().assertExists()
        compose.onAllNodes(hasText("of 2", substring = true), useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("theatres", substring = true) and !hasSetTextAction()).assertCountEquals(0)   // the search box is named "Search theatres"
    }

    @Test fun theatresFailureShowsRetry() {
        val b = FakeBackend().apply { failTheatres = true }
        toStep2(b)
        compose.onNodeWithText("Couldn't load theatres").assertExists()
        b.failTheatres = false
        click("theatres-retry")
        compose.onNodeWithText("Couldn't load theatres").assertDoesNotExist()
        theatreSearch().performClick(); compose.waitForIdle()
        compose.onAllNodesWithTag("theatre-option").assertCountEquals(3)
    }

    @Test fun crumbsShowOnlyTheMovie() {
        toStep2(FakeBackend())
        compose.onNodeWithText("Monsoon Static").assertExists()
    }

    // ---- Screen 3: Show ----

    private fun toShowStep(vararg shows: app.seatcue.core.model.Show): CreateViewModel {
        val b = FakeBackend().apply { days["A" to "20251213"] = shows.toList() }
        val vm = toStep2(b)
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Which show?")
        return vm
    }
    private fun at(hour: Int, minute: Int) = show("A", "20251213", "S$hour$minute").let { it.copy(startsAt = it.startsAt.withHour(hour).withMinute(minute)) }

    @Test fun showTicketHasTimeDayTheatreScreenAndFormat() {
        toShowStep(at(12, 35))
        compose.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("12:35 PM")
        compose.onNodeWithTag("ticket-date", useUnmergedTree = true).assertTextEquals("Sat 13 Dec")
        compose.onNodeWithTag("ticket-venue", useUnmergedTree = true).assertTextEquals("Venue A")
        compose.onNodeWithTag("ticket-screen", useUnmergedTree = true).assertTextEquals("Screen 1")
        compose.onNodeWithTag("ticket-pin", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("ticket-format", useUnmergedTree = true).assertExists()
    }

    @Test fun showTicketKeepsTheTimeWholeWithALongVenue() {
        toShowStep(at(12, 35).copy(venueName = "Asian Lakshmikala Cinepride: Moosapet"))
        compose.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("12:35 PM")
        val r = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("ticket-time", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
        // The time is one line that fits (it shrinks instead of wrapping or overflowing).
        assertTrue("time wrapped (${r.single().lineCount} lines) or overflows", r.single().lineCount == 1 && !r.single().didOverflowWidth)
    }

    @Test fun screenlessShowHasNoScreenLine() {
        toShowStep(at(12, 35).copy(screen = ""))
        compose.onAllNodesWithTag("ticket-screen", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun tappingATicketSelectsIt() {
        toShowStep(at(19, 30), at(21, 45))
        compose.onAllNodesWithTag("show-tick", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithTag("show-option")[0].performScrollTo().performClick()
        compose.onAllNodesWithTag("show-option")[0].assertIsSelected()
        compose.onAllNodesWithTag("show-option")[1].assertIsNotSelected()
        compose.onAllNodesWithTag("show-tick", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Any matching show").assertIsNotSelected()
    }

    @Test fun everyStepThreeTicketHasTheSameStubWidthAndTheTickIsInset() {
        toShowStep(at(9, 5), at(12, 5).copy(venueName = "Asian Lakshmikala Cinepride: Moosapet", screen = "3:CHANDRAKALA IMAX"), at(21, 45))
        val widths = (0..2).map { i ->
            compose.onAllNodesWithTag("show-option")[i].performScrollTo()
            compose.onAllNodesWithTag("ticket-stub", useUnmergedTree = true)[i].fetchSemanticsNode().boundsInRoot.width
        }
        assertEquals(3, widths.size)
        assertTrue("stub widths differ: $widths", widths.all { Math.abs(it - widths[0]) < 1f })
        (0..2).forEach { i ->
            val ticket = compose.onAllNodesWithTag("ticket", useUnmergedTree = true)[i].fetchSemanticsNode().boundsInRoot.width
            assertEquals("stub is 30 % of ticket $i", 0.30f, widths[i] / ticket, 0.01f)
        }
        compose.onAllNodesWithTag("show-option")[1].performScrollTo().performClick()
        val ticket = compose.onAllNodesWithTag("show-option")[1].fetchSemanticsNode().boundsInRoot
        val tick = compose.onNodeWithTag("show-tick", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        assertTrue("tick >= 10 dp from the top: ${(tick.top - ticket.top) / d}", (tick.top - ticket.top) / d >= 10f)
        assertTrue("tick >= 10 dp from the right: ${(ticket.right - tick.right) / d}", (ticket.right - tick.right) / d >= 10f)
    }

    @Test fun anyMatchingShowIsFirstAndRecommended() {
        toShowStep(at(19, 30))
        compose.onNodeWithText("Recommended").assertExists()
        val any = compose.onNodeWithText("Any matching show").fetchSemanticsNode().positionInRoot.y
        val ticket = compose.onAllNodesWithTag("show-option")[0].fetchSemanticsNode().positionInRoot.y
        assertTrue(any < ticket)
    }

    @Test fun noListedShowsExplainsAndAnyStaysSelected() {
        toShowStep()
        compose.onNodeWithText("No shows listed yet").assertExists()
        compose.onNodeWithText("Any matching show will catch them the moment they appear.").assertExists()
        compose.onAllNodesWithTag("show-option").assertCountEquals(0)
        compose.onNodeWithText("Any matching show").assertIsSelected()
    }

    @Test fun venueLabelIsShort() {
        assertEquals("ALLU Kokapet", venueLabel("ALLU Cinemas: Kokapet"))
        assertEquals("PVR Nexus", venueLabel("PVR: Nexus Mall Kukatpally"))
        assertEquals("AMB Gachibowli", venueLabel("AMB Cinemas: Gachibowli"))
        assertEquals("Prasads Hyderabad", venueLabel("Prasads Multiplex: Hyderabad"))
        assertEquals("Asian Lakshmikala Cinepride Moosapet", venueLabel("Asian Lakshmikala Cinepride: Moosapet"))
        assertEquals("Venue A", venueLabel("Venue A"))
        assertEquals("Cineplexus Mall", venueLabel("Cineplexus Mall: "))   // only whole words go, and nothing after the colon keeps the head
        assertEquals("Miraj Cinetown", venueLabel("Miraj Cinemas THEATRES: Cinetown, Miyapur"))
    }

    @Test fun screenLabelReadsLikeTheMock() {
        assertEquals("Screen 1", screenLabel("SCREEN 1"))
        assertEquals("Audi 4", screenLabel("AUDI 4"))
        assertEquals("Chandrakala", screenLabel("3:CHANDRAKALA"))
        assertEquals("IMAX 2", screenLabel("IMAX 2"))
        assertEquals("4DX", screenLabel("4DX"))
        assertEquals("Screen 1", screenLabel("Screen 1"))
    }

    @Test fun anyHelpUsesTheRealWatchCap() {
        toShowStep(at(19, 30))
        // what is on screen, not what the helper function returns: the cap the user reads is the one the watcher applies
        val rendered = compose.onNode(hasText("Wait for shows", substring = true)).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue("the help on screen: $rendered", rendered.contains("watch seats in the earliest ${app.seatcue.core.watch.WatchEngine.MAX_WATCHED}."))
    }

    @Test fun showsLoadFailureShowsRetry() {
        val b = FakeBackend().apply { failDays = true }
        val vm = toStep2(b)
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        click("next")
        compose.onNodeWithText("Couldn't check listed shows").assertExists()
        compose.onAllNodes(hasText("No shows listed yet")).assertCountEquals(0)
        compose.onNodeWithText("Any matching show").assertIsSelected()
        b.failDays = false; b.days["A" to "20251213"] = listOf(at(19, 30))
        click("listed-retry")
        compose.onAllNodes(hasText("Couldn't check listed shows")).assertCountEquals(0)
        compose.onNodeWithTag("ticket-time", useUnmergedTree = true).assertTextEquals("7:30 PM")
    }

    @Test fun anyMatchingShowIsSelectedFirst() {
        toShowStep(at(19, 30))
        compose.onNodeWithText("Any matching show").assertIsSelected()
        compose.onNodeWithText("Or a show already listed", ignoreCase = true).assertExists()
    }

    @Test fun listedShowSelectable() {
        toShowStep(at(19, 30), at(21, 45))
        compose.onAllNodesWithTag("show-option")[0].performScrollTo().performClick()
        compose.onAllNodesWithTag("show-option")[0].assertIsSelected()
        compose.onNodeWithText("Any matching show").assertIsNotSelected()
        compose.onAllNodesWithTag("show-option")[1].assertIsNotSelected()
    }

    @Test fun showCrumbsAddFormatTheatresAndWhen() {
        val vm = toStep2(fitBackend()); pickTheatre("allu"); pickTheatre("pvr")
        vm.selectFormat("DOLBY CINEMA"); vm.toggleDate(SAT); vm.toggleTimeChip(TimeChip.EVENING); compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Which show?")
        listOf("Monsoon Static", "Dolby Cinema", "2 theatres", "Sat 13 Dec · in the evening").forEach { compose.onNodeWithText(it).assertExists() }
    }

    // ---- Screen 5: Review ----

    private fun toReviewWithFormat(format: String?): CreateViewModel {
        val vm = toFitStep(fitBackend())
        if (format != null) vm.selectFormat(format)
        vm.toggleDate(SAT); compose.waitForIdle()
        click("next"); click("next"); click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        return vm
    }

    private fun assertReviewValueKeepsTheme(id: app.seatcue.data.ThemeId) {
        themeId = id
        toReviewWithFormat(null)
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("review-check", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val style = results.single().layoutInput.style
        assertTrue("$id font family kept", style.fontFamily != null)
        assertEquals("$id line height", 1.3f, style.lineHeight.value, 0.001f)
        assertEquals("$id line height unit", androidx.compose.ui.unit.TextUnitType.Em, style.lineHeight.type)
    }

    @Test fun reviewValueTextKeepsTheFrostFontAndLineHeight() = assertReviewValueKeepsTheme(app.seatcue.data.ThemeId.FROST)
    @Test fun reviewValueTextKeepsTheMaterialYouFontAndLineHeight() = assertReviewValueKeepsTheme(app.seatcue.data.ThemeId.MATERIAL_YOU)

    @Test fun reviewNamesTheatresWithoutFormat() {
        toReviewWithFormat("DOLBY CINEMA")
        compose.onNodeWithText("PVR Nexus Mall hasn't listed Dolby Cinema, so it rings there only if Dolby Cinema shows appear.").assertExists()
        compose.onAllNodes(hasText("ALLU Cinemas: Kokapet hasn't listed", substring = true)).assertCountEquals(0)
    }

    @Test fun reviewFormatFitNoteIsAWarningCallout() {
        toReviewWithFormat("DOLBY CINEMA")
        compose.onNodeWithTag("format-fit-callout").assertExists()
        compose.onNodeWithTag("format-fit-icon").assertExists()
        compose.onNodeWithTag("format-fit-callout").assert(hasAnyDescendant(hasText("PVR Nexus Mall hasn't listed Dolby Cinema, so it rings there only if Dolby Cinema shows appear.")))
    }

    @Test fun reviewHasNoWarningCalloutWithoutAFormat() {
        toReviewWithFormat(null)
        compose.onAllNodesWithTag("format-fit-callout").assertCountEquals(0)
        compose.onAllNodesWithTag("format-fit-icon").assertCountEquals(0)
    }

    @Test fun reviewRowsHaveLeadingIcons() {
        toReviewWithFormat(null)
        listOf("review-icon-now", "review-icon-waiting", "review-icon-format-alert").forEach { compose.onNodeWithTag(it).assertExists() }
    }

    private fun chipJumps(chip: String, title: String) {
        toReviewWithFormat(null)
        compose.onNodeWithTag("review-chip-$chip").assertExists()
        compose.onNodeWithTag("review-chip-$chip-icon", useUnmergedTree = true).assertExists()
        click("review-chip-$chip")
        compose.onNodeWithTag("step-title").assertTextEquals(title)
    }
    @Test fun reviewMovieChipJumpsToMovie() = chipJumps("movie", "Pick a movie")
    @Test fun reviewTheatresChipJumpsToTheatres() = chipJumps("theatres", "Theatres & dates")
    @Test fun reviewDatesChipJumpsToTheatresAndDates() = chipJumps("dates", "Theatres & dates")
    @Test fun reviewSeatsChipJumpsToSeats() = chipJumps("seats", "Seats")

    @Test fun reviewHasNoFormatLinesForAnyFormat() {
        toReviewWithFormat(null)
        compose.onAllNodes(hasText("hasn't listed", substring = true)).assertCountEquals(0)
    }

    private fun layout(inTag: String, text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text) and hasAnyAncestor(hasTestTag(inTag)), useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }
    private val density get() = compose.density.density

    @Test fun reviewLiveValueDoesNotRepeatRightNow() {
        assertEquals("8 shows live", reviewLiveValue(8, null))
        assertEquals("1 show live", reviewLiveValue(1, null))
        assertEquals("2 shows live (3 of 4 theatre-dates checked)", reviewLiveValue(2, Coverage(3, 4)))
    }

    private fun centreY(text: String): Float =
        compose.onNode(hasText(text) and hasAnyAncestor(hasTestTag("step-review")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun reviewShowsTheMockRows() {
        toReviewWithFormat(null)
        val rows = listOf(
            "Waiting for shows" to "every 5 min",
            "Then watching seats" to "every 60 s · up to ${app.seatcue.core.watch.WatchEngine.MAX_WATCHED} shows",
            "Seat alert" to "Alarm, rings until dismissed",
            "Format alert" to "Notification",
        )
        // Both columns may wrap (the mock wraps "Then watching / seats" and "every 60 s · up to 5 / shows"), but no value is ever cut with an ellipsis.
        rows.forEach { (k, v) ->
            val value = layout("step-review", v)
            assertFalse("$v is ellipsized", value.hasVisualOverflow)
            assertEquals("$v is shown in full", v, value.layoutInput.text.text)
            assertFalse("$k is ellipsized", layout("step-review", k).hasVisualOverflow)
        }
        val short = compose.onNode(hasText("every 5 min") and hasAnyAncestor(hasTestTag("step-review")), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val rowRight = compose.onNodeWithTag("step-review").fetchSemanticsNode().boundsInRoot.right
        assertEquals("every 5 min sits at the end of the row", rowRight - 21f * density, short.right, 2f)
        assertEquals(reviewWatchingValue(Intervals()), rows[1].second)
        compose.onAllNodesWithTag("seg-on").assertCountEquals(0)   // the mock's Review has no progress bar
    }

    private fun reviewWithMarks(layoutFree: Set<String>, vararg marks: String): CreateViewModel {
        val vm = setScreen(FakeBackend().apply { layout = rowG(layoutFree) })
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT); vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        marks.forEach { vm.toggleSeat(it) }
        compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        return vm
    }

    @Test fun reviewShowsOpenRightNow() {
        reviewWithMarks(setOf("G10", "G11", "G12"), "G10", "G11")
        compose.onNodeWithTag("review-open").assertTextEquals("G10, G11 are open right now — book them on BookMyShow")
        compose.onNodeWithTag("review-check").assertTextEquals("1 show live")   // the Right now row stays
    }

    @Test fun reviewOpenRightNowForAnAnySeatAlert() {
        reviewWithMarks(setOf("G3", "G4"))
        compose.onNodeWithTag("review-open").assertTextEquals("Seats are open right now — book them on BookMyShow")
    }

    @Test fun reviewHasNoOpenLineWhenTheMarkedSeatsAreHeld() {
        reviewWithMarks(setOf("G1"), "G10", "G11")
        compose.onAllNodesWithTag("review-open").assertCountEquals(0)
        compose.onNodeWithTag("review-check").assertTextEquals("1 show live")
    }

    @Test fun reviewWarnsAlreadyOpenForLiveShows() {
        val b = FakeBackend().apply { days["A" to "20251213"] = listOf(show("A", "20251213", "S1"), show("A", "20251213", "S2")) }
        val vm = setScreen(b)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        vm.next(); vm.next(); vm.next()
        compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        compose.onNodeWithTag("review-check").assertTextEquals("2 shows live")
        compose.onNodeWithTag("review-already-open").assertTextEquals("Seats already open in these shows won't ring. Book them now if they suit you.")
        compose.onAllNodesWithTag("review-open").assertCountEquals(0)

        vm.setWatchSeats(false); compose.waitForIdle()   // a format alert has no seats to warn about
        compose.onAllNodesWithTag("review-already-open").assertCountEquals(0)
        vm.setWatchSeats(true); compose.waitForIdle()
        compose.onNodeWithTag("review-already-open").assertExists()
    }

    @Test fun reviewHasNoAlreadyOpenWarningWithoutLiveShows() {
        toReviewWithFormat(null)   // nothing is listed yet
        compose.onNodeWithTag("review-check").assertTextEquals("No shows yet, we'll keep checking")
        compose.onAllNodesWithTag("review-already-open").assertCountEquals(0)
    }

    @Test fun reviewHasNoAlreadyOpenWarningForAFixedShow() {
        reviewWithMarks(setOf("G10", "G11"), "G10", "G11")   // a fixed show has its own line
        compose.onNodeWithTag("review-open").assertExists()
        compose.onAllNodesWithTag("review-already-open").assertCountEquals(0)
    }

    @Test fun reviewWithoutSeatWatchingHidesTheSeatRows() {
        val vm = toReviewWithFormat(null)
        vm.setWatchSeats(false); compose.waitForIdle()
        compose.onNodeWithText("Then watching seats").assertDoesNotExist()
        compose.onNodeWithText("Seat alert").assertDoesNotExist()
        compose.onNodeWithText("Waiting for shows").assertExists()
        compose.onNodeWithText("Format alert").assertExists()
    }

    @Test fun walksTheStepsAndSaves() {
        val backend = FakeBackend()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = CreateViewModel(backend, scope, { TODAY }, probeDebounceMs = 0)
        var done = 0
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                CreateContent(vm, Intervals(), null, onDone = { done++ }, onExit = {}, today = TODAY)
            }
        }
        compose.onNodeWithTag("step-title").assertTextEquals("Pick a movie")
        click("poster-ET00100")
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Theatres & dates")
        pickTheatre("allu")
        clickText("Sat 13 · Weekend")
        click("next"); click("next"); click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        compose.onNodeWithTag("review-sentence").assertTextEquals("Alert me when 2 seats open for Monsoon Static at ALLU Kokapet, Sat 13 Dec.")
        compose.onNodeWithTag("review-check").assertTextEquals("No shows yet, we'll keep checking")
        compose.onNodeWithText("If BookMyShow is down, the alert is saved and keeps checking").assertExists()
        click("start-watching")
        compose.waitForIdle()
        assertEquals(1, backend.created.size)
        assertEquals(1, backend.syncs)
        assertTrue(done >= 1)
        scope.cancel()
    }

    // ---- Step 4: Seats ----

    /** The step's content scrolls and the pinned button sits over its bottom edge: scroll to the control, then click through semantics. */
    private fun tap(tag: String) { compose.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle() }

    private fun alucLayout() = app.seatcue.core.bms.SeatLayoutCodec.parse(
        javaClass.getResource("/fixtures/seatlayout-ALUC-8083.decrypted.txt")!!.readText().trimEnd('\n', '\r'),
    )

    /** The Seats step, with the ALUC map when [fixedShow]; set up through the view model, then drawn by the real screen. */
    private fun seatsScreen(fixedShow: Boolean, accessibility: AccessibilityManager? = null): CreateViewModel {
        val vm = setScreen(FakeBackend().apply { layout = alucLayout() }, accessibility = accessibility)
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT)
        if (fixedShow) vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        compose.waitForIdle()
        return vm
    }

    private fun segment(tag: String) = tap(tag)

    @Test fun seatsStepWithoutAShowHasTheControlsAndNoMap() {
        seatsScreen(fixedShow = false)
        compose.onNodeWithTag("step-title").assertTextEquals("Seats")
        compose.onNodeWithText("Step 4 of 4 · tap seats or drag a block").assertExists()
        compose.onAllNodesWithTag("seat-map").assertCountEquals(0)
        compose.onNodeWithText("Seats needed").assertExists()
        compose.onNodeWithText("Together").assertExists()
        compose.onNodeWithTag("seats-needed").assertTextEquals("2")
        compose.onNodeWithTag("chip-centre").assertExists(); compose.onNodeWithTag("chip-any").assertIsSelected()
        compose.onAllNodesWithTag("rows-from").assertCountEquals(0)   // the letter picker replaces the text fields
    }

    @Test fun presetSegmentsAndCityChipHaveEqualVisibleGapsAboveAndBelow() {
        seatsScreen(fixedShow = true)
        for ((tag, label) in listOf("segment-area" to "Area", "segment-rows" to "Rows", "segment-category" to "Category")) compose.assertOpticallyCentredText(tag, label)
    }

    @Test fun cityChipHasEqualVisibleGapsAboveAndBelow() {
        setScreen(FakeBackend())
        compose.assertOpticallyCentredText("city-chip", compose.onNodeWithTag("city-chip").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("").trim())
    }

    @Test fun presetsShowThreeSegments() {
        seatsScreen(fixedShow = true)
        val tags = listOf("segment-area", "segment-rows", "segment-category")
        tags.forEach { compose.onNodeWithTag(it).assertExists() }
        assertEquals(listOf("Area", "Rows", "Category"), tags.map { t -> compose.onNodeWithTag(t).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") })
        val lefts = tags.map { compose.onNodeWithTag(it).getUnclippedBoundsInRoot().left }
        assertEquals("in that order, side by side", lefts.sorted(), lefts)
        compose.onNodeWithTag("segment-area").assertIsSelected(); compose.onNodeWithTag("segment-rows").assertIsNotSelected(); compose.onNodeWithTag("segment-category").assertIsNotSelected()
        // only the Area panel is showing: Centre and Any seat, no Rows slider and no categories
        compose.onNodeWithTag("chip-centre").assertExists(); compose.onNodeWithTag("chip-any").assertExists()
        compose.onAllNodesWithTag("rows-picker").assertCountEquals(0)
        compose.onAllNodesWithTag("chip-category-PLATINUM").assertCountEquals(0)
    }

    @Test fun segmentOpensOnSelectedPresetGroup() {
        val vm = seatsScreen(fixedShow = true)
        compose.onNodeWithTag("segment-area").assertIsSelected()   // nothing selected: Area
        for ((preset, tag) in listOf(
            SeatPreset.Rows("H", "J") to "segment-rows", SeatPreset.Category("GOLD") to "segment-category", SeatPreset.Centre to "segment-area", SeatPreset.AnySeat to "segment-area",
        )) {
            vm.applyPreset(preset)
            vm.back(); compose.waitForIdle(); vm.next(); compose.waitForIdle()           // leave the step and come back: the switch opens afresh
            compose.onNodeWithTag(tag).assertIsSelected()
            assertEquals(preset, vm.selectedPreset())
        }
        compose.onNodeWithTag("segment-area").assertIsSelected()
    }

    @Test fun switchingSegmentKeepsMarks() {
        val vm = seatsScreen(fixedShow = true)
        val layout = vm.state.value.layout!!
        tap("chip-centre")
        val marks = vm.state.value.draft.pickedSeatIds
        assertEquals(SeatSelection.presetCentre(layout, false), marks)
        for (tag in listOf("segment-rows", "segment-category", "segment-rows", "segment-area")) {
            segment(tag)
            assertEquals("$tag only changes the panel", marks, vm.state.value.draft.pickedSeatIds)
            assertEquals(SeatPreset.Centre, vm.selectedPreset())
        }
        compose.onNodeWithTag("chip-centre").assertIsSelected()
        // the same without a preset: hand-marked seats stay marked, whatever panel is open
        vm.applyPreset(SeatPreset.AnySeat); vm.toggleSeat("G10"); compose.waitForIdle()
        segment("segment-category"); segment("segment-rows")
        assertEquals(setOf("G10"), vm.state.value.draft.pickedSeatIds)
    }

    @Test fun categorySegmentHiddenWithoutLayout() {
        seatsScreen(fixedShow = false)
        compose.onNodeWithTag("segment-area").assertExists(); compose.onNodeWithTag("segment-rows").assertExists()
        compose.onAllNodesWithTag("segment-category").assertCountEquals(0)
    }

    @Test fun soldOutShowSaysSoAndOtherFailuresKeepTheOldText() {
        val vm = setScreen(FakeBackend().apply { soldOutLayout = true })
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT); vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next(); compose.waitForIdle()
        compose.onNodeWithText("BookMyShow marked this show as sold out, so the seat layout is unavailable right now.").assertExists()
        compose.onAllNodesWithText("Couldn't load the seat map. The controls below still work.").assertCountEquals(0)
    }

    @Test fun categorySegmentHiddenWhenTheLayoutFailedToLoad() {
        val vm = setScreen(FakeBackend().apply { failLayout = true })
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT); vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next(); compose.waitForIdle()
        assertTrue(vm.state.value.layoutFailed)
        compose.onAllNodesWithTag("segment-category").assertCountEquals(0)
        compose.onNodeWithTag("segment-rows").assertExists()
    }

    // ---- Clear the marks, with undo (owner, 5.4.1) ----

    @Test fun clearShownOnlyWhenMarked() {
        val vm = seatsScreen(fixedShow = true)
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
        vm.toggleSeat("G10"); compose.waitForIdle()
        compose.onNodeWithTag("clear-marks").performScrollTo().assertExists()
        compose.onNodeWithTag("clear-marks").assertContentDescriptionEquals("Clear 1 marked seat")
        compose.onNodeWithText("1 marked · ", substring = true).assertExists(); compose.onNodeWithText("Clear").assertExists()
        vm.paint(setOf("G11", "G12"), true); compose.waitForIdle()
        compose.onNodeWithTag("clear-marks").assertContentDescriptionEquals("Clear 3 marked seats")
        vm.paint(vm.state.value.draft.pickedSeatIds, false); compose.waitForIdle()
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
        // a map that cannot be cleared has no such button
        tap("no-seat-watch")
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
    }

    // 411 dp: the row reserves room for a 3-digit "Undo · cleared 999" beside the legend, and Robolectric's text is wide enough that this does not fit at 360 dp (it does on a phone: 282 fits with room to spare)
    @Test @Config(sdk = [34], qualifiers = "w411dp-h900dp")
    fun clearSitsAtTheEndOfTheLegendRowWithA48dpTarget() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint((1..5).map { "G$it" }.toSet(), true); compose.waitForIdle()
        val clear = compose.onNodeWithTag("clear-marks").performScrollTo()
        val wanted = compose.onNodeWithText("wanted").getUnclippedBoundsInRoot()
        val free = compose.onNodeWithText("free").getUnclippedBoundsInRoot()
        val b = clear.getUnclippedBoundsInRoot()
        assertTrue("after the last legend item (${wanted.right} vs ${b.left})", b.left >= wanted.right)
        assertTrue("same row: ${free.top}/${free.bottom} vs ${b.top}/${b.bottom}", free.top >= b.top && free.bottom <= b.bottom)
        assertTrue("48 dp tall: ${b.height}", b.height >= 48.dp)
        assertTrue(clear.fetchSemanticsNode().touchBoundsInRoot.width / compose.density.density >= 48f)
    }

    @Test fun clearRowDoesNotMoveThePageWhenTheFirstSeatIsMarked() {
        val vm = seatsScreen(fixedShow = true)
        val before = compose.onNodeWithTag("seats-needed").performScrollTo().getUnclippedBoundsInRoot().top
        vm.toggleSeat("G10"); compose.waitForIdle()
        assertEquals(before, compose.onNodeWithTag("seats-needed").performScrollTo().getUnclippedBoundsInRoot().top)
    }

    @Test fun clearThenUndoThroughTheScreen() {
        val vm = seatsScreen(fixedShow = true)
        segment("segment-category"); tap("chip-category-PLATINUM")
        val marks = vm.state.value.draft.pickedSeatIds
        compose.onNodeWithTag("seats-needed").assertTextEquals("6")
        tap("clear-marks")
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
        compose.onNodeWithTag("seats-needed").assertTextEquals("2")
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
        compose.onNodeWithTag("legend-undo").assertExists()
        compose.onNodeWithTag("legend-undo").assertTextEquals("Undo · cleared ${marks.size}")
        compose.onNodeWithTag("legend-undo").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(marks, vm.state.value.draft.pickedSeatIds)
        compose.onNodeWithTag("seats-needed").assertTextEquals("6")
        compose.onNodeWithTag("chip-category-PLATINUM").assertIsSelected()
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
    }

    @Test fun undoDismissedByNewMark() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
        tap("clear-marks")
        compose.onNodeWithTag("legend-undo").assertExists()
        vm.toggleSeat("H1"); compose.waitForIdle()
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
        assertEquals(setOf("H1"), vm.state.value.draft.pickedSeatIds)
    }

    @Test fun undoTimesOut() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11", "G12"), true); compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("clear-marks").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("legend-undo").assertExists()
        compose.mainClock.advanceTimeBy(UNDO_MS - 100)
        compose.onNodeWithTag("legend-undo").assertExists()
        assertTrue(vm.state.value.cleared != null)
        compose.mainClock.advanceTimeBy(200)
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
        assertEquals("the clear stays", null, vm.state.value.cleared)
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
        assertEquals(5_000L, UNDO_MS)
    }

    @Test fun aSecondClearRestartsTheFiveSeconds() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11", "G12"), true); compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("clear-marks").performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag("legend-undo").performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeByFrame()      // undo, then clear again
        compose.onNodeWithTag("clear-marks").performSemanticsAction(SemanticsActions.OnClick); compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag("legend-undo").assertExists()   // 6 s after the first clear, 3 s after the second
        compose.mainClock.advanceTimeBy(2_100)
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h900dp")   // see clearSitsAtTheEndOfTheLegendRowWithA48dpTarget for the width
    fun clearShowsUndoInLegend() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint((1..14).map { "G$it" }.toSet(), true); compose.waitForIdle()
        tap("clear-marks")
        compose.onNodeWithTag("legend-undo").assertTextEquals("Undo · cleared 14")
        compose.onNodeWithTag("legend-undo").assertContentDescriptionEquals("Undo clearing 14 seats")
        compose.onAllNodes(hasText("Cleared", substring = true)).assertCountEquals(0)   // the old pill's "Cleared N seats · Undo" is gone
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
        val undo = compose.onNodeWithTag("legend-undo")
        val map = compose.onNodeWithTag("seat-map").getUnclippedBoundsInRoot()
        val u = undo.getUnclippedBoundsInRoot()
        assertTrue("under the map: ${u.top} vs ${map.bottom}", u.bottom >= map.bottom)
        val legendWord = compose.onNodeWithText("free").getUnclippedBoundsInRoot()
        assertTrue("in the legend row, beside the legend: ${legendWord.top}..${legendWord.bottom} vs ${u.top}..${u.bottom}", legendWord.top >= u.top && legendWord.bottom <= u.bottom)
        assertTrue("48 dp tall: ${u.height}", u.height >= 48.dp)
        assertTrue(undo.fetchSemanticsNode().touchBoundsInRoot.height / compose.density.density >= 47.9f)
        undo.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
    }

    @Test fun legendUndoGoneAfter5s() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11", "G12"), true); compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("clear-marks").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("legend-undo").assertExists()
        compose.mainClock.advanceTimeBy(5_100)
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
        assertEquals(null, vm.state.value.cleared)
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)   // nothing marked: no "N marked" either
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
    }

    @Test fun undoNeedsTheSeatsStep() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
        tap("clear-marks")
        click("next"); compose.waitForIdle()
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
    }

    // ---- Round 5: Clear at large text, undo for TalkBack ----

    /** [n] marks, whatever was marked before; the ids beyond the hall's own seats only matter as a count (what the legend says). */
    private fun markExactly(vm: CreateViewModel, n: Int) {
        vm.paint(vm.state.value.draft.pickedSeatIds, false)
        vm.paint((1..n).map { "X$it" }.toSet(), true); compose.waitForIdle()
    }

    private fun top(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().top.value
    private fun textLayout(matcher: SemanticsMatcher): TextLayoutResult {
        val out = mutableListOf<TextLayoutResult>()
        compose.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.single()
    }

    /** The text got all the width it wants and is on one line (`hasVisualOverflow` is not used: it read true on a whole word). */
    private fun assertWhole(l: TextLayoutResult, what: String) {
        assertTrue("$what is cut: ${l.size.width} px of ${l.multiParagraph.maxIntrinsicWidth}", l.size.width >= kotlin.math.ceil(l.multiParagraph.maxIntrinsicWidth).toInt())
        assertEquals("$what is on one line", 1, l.lineCount)
        assertFalse("$what exceeds its lines", l.multiParagraph.didExceedMaxLines)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun clearAlwaysVisibleAtLargeFontScale() {
        val vm = seatsScreen(fixedShow = true)
        val d = compose.density.density
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        for (scale in listOf(1.0f, 1.3f, 1.5f)) {
            fontScale = scale; compose.waitForIdle()
            val tops = mutableSetOf<Float>()
            for (n in listOf(1, 14, 999)) {
                markExactly(vm, n)
                val why = "at ${scale}x with $n marked"
                val word = hasText("Clear") and hasAnyAncestor(hasTestTag("clear-marks"))
                val wb = compose.onNode(word, useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("Clear has a width $why: ${wb.width}", wb.width > 4.dp)
                val layout = textLayout(word)
                assertWhole(layout, "Clear $why")
                assertTrue("Clear is on the screen $why: ${wb.left}..${wb.right}", wb.left >= 0.dp && wb.right <= root.right)
                val touch = compose.onNodeWithTag("clear-marks").performScrollTo().fetchSemanticsNode().touchBoundsInRoot   // the taller wide-hall map card can push the legend below the fold
                assertTrue("hit area $why: ${touch.width / d} x ${touch.height / d} dp", touch.width / d >= 47.9f && touch.height / d >= 47.9f)
                // pinned to the end of the map, whichever line it is on
                val map = compose.onNodeWithTag("seat-map").getUnclippedBoundsInRoot()
                val b = compose.onNodeWithTag("clear-marks").getUnclippedBoundsInRoot()
                assertEquals("Clear ends the row $why", map.right.value, b.right.value, 1f)
                assertTrue("the label sits inside the map $why", b.left >= map.left)
                tops += top("seats-needed") - top("seat-map")
            }
            assertEquals("the page below does not move as the count grows (at ${scale}x): $tops", 1, tops.size)
        }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun legendDoesNotShiftWhenFirstSeatMarked() {
        val vm = seatsScreen(fixedShow = true)
        for (scale in listOf(1.0f, 1.3f, 1.5f)) {
            fontScale = scale; compose.waitForIdle()
            markExactly(vm, 0)
            fun legend() = listOf("free", "booked", "wanted").map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }.map { it.left.value to (it.top.value - top("seat-map")) } +
                (0f to top("seats-needed") - top("seat-map"))
            val before = legend()
            for (n in listOf(1, 14, 999)) {
                markExactly(vm, n)
                assertEquals("legend and page at ${scale}x with $n marked", before, legend())
            }
            markExactly(vm, 0)
            assertEquals("and back to nothing marked at ${scale}x", before, legend())
        }
    }

    @Test fun undoIsLiveRegion() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
        tap("clear-marks")
        compose.onNodeWithTag("legend-undo").assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun undoTimeoutUsesAccessibilityRecommendation() {
        val asked = mutableListOf<Long>()
        val am = object : AccessibilityManager {
            override fun calculateRecommendedTimeoutMillis(originalTimeoutMillis: Long, containsIcons: Boolean, containsText: Boolean, containsControls: Boolean): Long {
                asked += originalTimeoutMillis
                return if (originalTimeoutMillis == 5_000L && !containsIcons && containsText && containsControls) 20_000L else originalTimeoutMillis
            }
        }
        val vm = seatsScreen(fixedShow = true, accessibility = am)
        vm.paint(setOf("G10", "G11", "G12"), true); compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("clear-marks").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("legend-undo").assertExists()
        compose.mainClock.advanceTimeBy(13_800)   // 19.8 s
        compose.onNodeWithTag("legend-undo").assertExists()
        compose.mainClock.advanceTimeBy(400)      // 20.2 s
        compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
        assertTrue("asked the accessibility manager: $asked", asked.isNotEmpty())
        assertEquals("the clear stays", null, vm.state.value.cleared)
    }

    @Test fun undoReachableAfterClear() {
        val platform = ApplicationProvider.getApplicationContext<android.app.Application>().getSystemService(Context.ACCESSIBILITY_SERVICE) as PlatformAccessibilityManager
        val shadow = Shadows.shadowOf(platform)
        try {
            // TalkBack (touch exploration) is on: the Clear button has just gone, so the focus lands on the pill's Undo
            shadow.setEnabled(true); shadow.setTouchExplorationEnabled(true)
            val vm = seatsScreen(fixedShow = true)
            vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
            tap("clear-marks")
            compose.onNodeWithTag("legend-undo").assertIsFocused()
            // a second time: Undo, then Clear again, takes the focus again
            compose.onNodeWithTag("legend-undo").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
            tap("clear-marks")
            compose.onNodeWithTag("legend-undo").assertIsFocused()
        } finally { shadow.setEnabled(false); shadow.setTouchExplorationEnabled(false) }
    }

    @Test fun undoDoesNotTakeTheFocusFromAServiceThatIsNotTalkBack() {
        val platform = ApplicationProvider.getApplicationContext<android.app.Application>().getSystemService(Context.ACCESSIBILITY_SERVICE) as PlatformAccessibilityManager
        val shadow = Shadows.shadowOf(platform)
        try {
            shadow.setEnabled(true); shadow.setTouchExplorationEnabled(false)   // a password manager, a switch or a keyboard helper: services, but no touch exploration
            val vm = seatsScreen(fixedShow = true)
            vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
            tap("clear-marks")
            compose.onNodeWithTag("legend-undo").assertIsNotFocused()
        } finally { shadow.setEnabled(false) }
    }

    @Test fun undoDoesNotTakeTheFocusWithoutAnAccessibilityService() {
        val vm = seatsScreen(fixedShow = true)
        vm.paint(setOf("G10", "G11"), true); compose.waitForIdle()
        tap("clear-marks")
        compose.onNodeWithTag("legend-undo").assertIsNotFocused()
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun undoStaysWholeAtLargeText() {
        val vm = seatsScreen(fixedShow = true)
        for (scale in listOf(1.0f, 1.3f, 1.5f)) {
            fontScale = scale; compose.waitForIdle()
            for (n in listOf(1, 14, 999)) {
                markExactly(vm, n)
                tap("clear-marks")
                val why = "at ${scale}x with $n cleared"
                val undo = hasText("Undo · cleared", substring = true) and hasAnyAncestor(hasTestTag("legend-undo"))
                assertWhole(textLayout(undo), "Undo $why")
                val btn = compose.onNodeWithTag("legend-undo").getUnclippedBoundsInRoot()
                val root = compose.onRoot().getUnclippedBoundsInRoot()
                assertTrue("Undo stays on the screen $why: ${btn.left}..${btn.right}", btn.left >= 0.dp && btn.right <= root.width)
                assertTrue("48 dp tall $why: ${btn.height}", btn.height >= 48.dp)
                compose.onNodeWithTag("legend-undo").assertTextEquals("Undo · cleared $n")
                vm.undoClear(); compose.waitForIdle()
            }
        }
    }

    // ---- Leaving a half-made alert ----

    /** Back pressed in the dialog's own window (the dialog has focus, so the activity never sees it). */
    private fun dialogBack() {
        compose.runOnIdle { (Shadows.shadowOf(android.os.Looper.getMainLooper()).let { org.robolectric.shadows.ShadowDialog.getLatestDialog() } as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun backOnStepOne() { compose.runOnIdle { backDispatcher!!.onBackPressed() }; compose.waitForIdle() }

    @Test fun backOnStep1WithChoicesAsks() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        backOnStepOne()
        assertEquals(0, exited)
        compose.onNodeWithText("Discard this alert?").assertExists()
        compose.onNodeWithText("Your movie, theatres and dates will be lost.").assertExists()
        compose.onNodeWithText("Keep editing").assertExists()
        compose.onNodeWithText("Discard").assertExists()
    }

    @Test fun closeButtonOnStep1WithChoicesAsksToo() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        compose.onNodeWithText("✕").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(0, exited)
        compose.onNodeWithText("Discard this alert?").assertExists()
    }

    @Test fun keepEditingStays() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        backOnStepOne()
        compose.onNodeWithText("Keep editing").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(0, exited)
        compose.onAllNodesWithText("Discard this alert?").assertCountEquals(0)
        assertEquals(MOVIE, vm.state.value.draft.movie)
    }

    @Test fun backWhileTheDialogIsUpKeepsEditing() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        backOnStepOne(); dialogBack()
        assertEquals(0, exited)
        compose.onAllNodesWithText("Discard this alert?").assertCountEquals(0)
    }

    @Test fun discardExits() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        backOnStepOne()
        compose.onNodeWithText("Discard").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(1, exited)
    }

    @Test fun backWithNothingChosenExitsAtOnce() {
        setScreen(FakeBackend())
        backOnStepOne()
        assertEquals(1, exited)
        compose.onAllNodesWithText("Discard this alert?").assertCountEquals(0)
    }

    @Test fun backBetweenStepsDoesNotAsk() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); vm.next(); compose.waitForIdle()
        backOnStepOne()
        assertEquals(0, exited)
        compose.onAllNodesWithText("Discard this alert?").assertCountEquals(0)
        compose.onNodeWithTag("step-title").assertExists()
    }

    @Test fun theDialogIsAWindowOfItsOwn() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        backOnStepOne()
        // a real dialog window: TalkBack and the keyboard stay inside it, and its own Back dismisses it
        compose.onNode(androidx.compose.ui.test.isDialog()).assertExists()
        compose.onNode(hasText("Keep editing") and hasAnyAncestor(androidx.compose.ui.test.isDialog())).assertExists()
        compose.onNode(hasText("Discard") and hasAnyAncestor(androidx.compose.ui.test.isDialog())).assertExists()
        dialogBack()
        compose.onAllNodes(androidx.compose.ui.test.isDialog()).assertCountEquals(0)
        assertEquals(0, exited)
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun dialogButtonsStayWholeAtLargeText() {
        val vm = setScreen(FakeBackend())
        vm.selectMovie(MOVIE); compose.waitForIdle()
        for (scale in listOf(1.0f, 1.5f, 2.0f)) {
            fontScale = scale; compose.waitForIdle()
            backOnStepOne()
            val root = compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].getUnclippedBoundsInRoot()
            for (tag in listOf("discard-keep", "discard-confirm")) {
                val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
                assertTrue("$tag is 48 dp tall at ${scale}x: ${b.height}", b.height >= 48.dp)
                assertTrue("$tag is on the screen at ${scale}x: ${b.left}..${b.right} of ${root.width}", b.left >= 0.dp && b.right <= root.width)
            }
            for (label in listOf("Keep editing", "Discard")) {
                val l = textLayout(hasText(label) and hasAnyAncestor(androidx.compose.ui.test.isDialog()))
                assertTrue("$label is not cut at ${scale}x", l.size.width >= kotlin.math.ceil(l.multiParagraph.maxIntrinsicWidth).toInt())
                assertTrue("$label wraps only between words at ${scale}x", l.lineCount <= label.split(" ").size)
            }
            compose.onNodeWithTag("discard-keep").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun legendRowDoesNotMoveOnClearUndoOrTimeout() {
        val vm = seatsScreen(fixedShow = true)
        // relative to the map: both move with the page, so where the page happened to be scrolled does not matter
        fun below() = top("seats-needed") - top("seat-map")
        for (scale in listOf(1.0f, 1.5f, 2.0f)) {
            fontScale = scale; compose.waitForIdle()
            for (n in listOf(1, 14, 150)) {
                markExactly(vm, n)
                val before = below()
                tap("clear-marks"); compose.onNodeWithTag("legend-undo").assertExists()
                assertEquals("during Undo, at ${scale}x with $n", before, below(), 0.5f)
                vm.dismissUndo(); compose.waitForIdle()
                compose.onAllNodesWithTag("legend-undo").assertCountEquals(0)
                assertEquals("after the time is up, at ${scale}x with $n", before, below(), 0.5f)
            }
        }
    }

    @Test fun segmentsAndChipsHaveATouchTargetOf48dp() {
        seatsScreen(fixedShow = true)
        val density = compose.density.density
        fun touch(tag: String) = compose.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().touchBoundsInRoot
        for (tag in listOf("segment-area", "segment-rows", "segment-category", "chip-centre", "chip-any")) {
            val b = touch(tag)
            assertTrue("$tag touch height ${b.height / density} dp", b.height / density >= 47.9f)
            assertTrue("$tag touch width ${b.width / density} dp", b.width / density >= 47.9f)
        }
        // what the eye sees is unchanged: the chip stays 39 dp
        compose.onNodeWithTag("chip-centre").assertHeightIsEqualTo(39.dp)
    }

    @Test fun aTouchJustOutsideTheVisibleChipAndSegmentStillHitsIt() {
        val vm = seatsScreen(fixedShow = true)
        val d = compose.density
        // 4 dp above the 39 dp chip: inside its 48 dp target, outside what is drawn
        compose.onNodeWithTag("chip-centre").performScrollTo().performTouchInput { touchClick(androidx.compose.ui.geometry.Offset(width / 2f, -4f * d.density)) }
        compose.waitForIdle()
        assertTrue("a touch in the 48 dp target of Centre marks it", vm.state.value.draft.pickedSeatIds.isNotEmpty())
        // the segments are 40 dp to look at and 48 dp to touch: 2 dp from the top of the target is outside the drawn box
        compose.onNodeWithTag("segment-rows").performScrollTo().assertHeightIsEqualTo(48.dp).performTouchInput { touchClick(androidx.compose.ui.geometry.Offset(width / 2f, 2f * d.density)) }
        compose.waitForIdle()
        compose.onNodeWithTag("segment-rows").assertIsSelected()
        compose.onNodeWithTag("segment-category").performScrollTo().performTouchInput { touchClick(androidx.compose.ui.geometry.Offset(width / 2f, 2f * d.density)) }
        compose.waitForIdle()
        compose.onNodeWithTag("segment-category").assertIsSelected()
    }

    @Test fun categoryShowsSeatCountInHallOrder() {
        seatsScreen(fixedShow = true)
        segment("segment-category")
        val tags = listOf("chip-category-PLATINUM", "chip-category-GOLD", "chip-category-DIRECTOR CHOICE")
        tags.forEach { compose.onNodeWithTag(it).assertExists() }
        val names = tags.map { compose.onNodeWithTag(it).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString() }
        assertEquals(listOf("Platinum, 22 seats", "Gold, 594 seats", "Director Choice, 31 seats"), names)
        val pos = tags.map { compose.onNodeWithTag(it).getUnclippedBoundsInRoot().let { b -> b.top to b.left } }
        assertEquals("hall order: row by row, left to right", pos.sortedWith(compareBy({ it.first }, { it.second })), pos)
        compose.onNodeWithTag("chip-category-GOLD").assertTextContains("Gold", substring = true).assertTextContains("594", substring = true)
        assertTrue("the chip says Platinum, not the legend's PLATINUM", compose.onNodeWithTag("chip-category-PLATINUM").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("").let { "Platinum" in it && "PLATINUM" !in it })
    }

    @Test fun rowsRangeAppliesPreset() {
        val vm = seatsScreen(fixedShow = true)
        val layout = vm.state.value.layout!!
        segment("segment-rows")
        compose.onNodeWithTag("rows-picker").assertExists()
        assertTrue("the panel alone marks nothing", vm.state.value.draft.pickedSeatIds.isEmpty())
        val handles = androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)
        val letters = SeatSelection.rowLetters(layout)
        compose.onAllNodes(handles)[0].performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }       // first row: E
        compose.waitForIdle()
        val rows = vm.selectedPreset() as SeatPreset.Rows
        assertEquals(letters[4].toString(), rows.from)
        assertEquals("live: the marks are the rows already", SeatSelection.presetRows(layout, rows.from, rows.to, false), vm.state.value.draft.pickedSeatIds)
        compose.onNodeWithTag("segment-rows").assertIsSelected()
        compose.onAllNodes(handles)[1].performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }      // last row: K
        compose.waitForIdle()
        assertEquals(SeatPreset.Rows("E", "K"), vm.selectedPreset())
        assertEquals(SeatSelection.presetRows(layout, "E", "K", false), vm.state.value.draft.pickedSeatIds)
        // tapping the title puts the range shown into force without moving a handle
        vm.applyPreset(SeatPreset.AnySeat); compose.waitForIdle()
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
        compose.onNodeWithContentDescription("Mark rows E – K").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(SeatSelection.presetRows(layout, "E", "K", false), vm.state.value.draft.pickedSeatIds)
    }

    @Test fun rowsRangeWithoutAMapSetsTheFlagLive() {
        val vm = seatsScreen(fixedShow = false)
        segment("segment-rows")
        assertEquals(null, vm.state.value.draft.rows)
        val handles = androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)
        compose.onAllNodes(handles)[0].performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }       // A to Z: C
        compose.waitForIdle()
        assertEquals(RowRange("C", "K"), vm.state.value.draft.rows)
        compose.onNodeWithTag("segment-rows").assertIsSelected()
        segment("segment-area"); compose.onNodeWithTag("chip-any").assertIsNotSelected()   // a Rows flag is in force, so not Any seat
        assertEquals(RowRange("C", "K"), vm.state.value.draft.rows)
    }

    @Test fun chipsReplaceTheMarksAndLightUpWhileTheirAreaIsMarked() {
        val vm = seatsScreen(fixedShow = true)
        val layout = vm.state.value.layout!!
        tap("chip-centre")
        assertEquals(SeatSelection.presetCentre(layout, false), vm.state.value.draft.pickedSeatIds)
        compose.onNodeWithTag("chip-centre").assertIsSelected(); compose.onNodeWithTag("chip-any").assertIsNotSelected()
        segment("segment-category")
        tap("chip-category-PLATINUM")
        assertEquals(SeatSelection.presetCategory(layout, "PLATINUM", false), vm.state.value.draft.pickedSeatIds)
        compose.onNodeWithTag("chip-category-PLATINUM").assertIsSelected(); compose.onNodeWithTag("chip-category-GOLD").assertIsNotSelected()
        tap("chip-category-PLATINUM")   // tapping the lit chip again lets go of it
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
        segment("segment-area"); compose.onNodeWithTag("chip-any").assertIsSelected()
        tap("chip-centre"); tap("chip-any")
        assertTrue(vm.state.value.draft.pickedSeatIds.isEmpty())
    }

    @Test fun seatsStepWithAMapShowsItsLegendAndLetters() {
        seatsScreen(fixedShow = true)
        compose.onNodeWithTag("seat-map").assertExists()
        compose.onNodeWithText("free").assertExists(); compose.onNodeWithText("booked").assertExists(); compose.onNodeWithText("wanted").assertExists()
        compose.onAllNodesWithText("S").assertCountEquals(1)   // row S, one pinned letter on the left; the layout's own names, not its row codes
    }

    @Test fun seatsNeededFollowsTheMarksThenStaysWhereTheUserLeavesIt() {
        val vm = seatsScreen(fixedShow = true)
        compose.onNodeWithTag("seats-needed").assertTextEquals("2")
        segment("segment-category"); tap("chip-category-PLATINUM")
        compose.onNodeWithTag("seats-needed").assertTextEquals("6")      // 22 seats marked, N is capped at 6
        compose.onNodeWithTag("seats-plus").assertIsNotEnabled()
        tap("seats-minus"); tap("seats-minus")
        compose.onNodeWithTag("seats-needed").assertTextEquals("4")
        segment("segment-area"); tap("chip-centre")
        compose.onNodeWithTag("seats-needed").assertTextEquals("4")      // touched: no longer follows
        tap("chip-any")
        compose.onNodeWithTag("seats-needed").assertTextEquals("4")
        compose.onNodeWithTag("seats-plus").assertIsEnabled()
        assertEquals(4, vm.state.value.draft.toSpec()!!.seats.count)
    }

    @Test fun oneMarkedSeatCannotAskForMore() {
        val vm = seatsScreen(fixedShow = true)
        vm.toggleSeat("G10"); compose.waitForIdle()
        compose.onNodeWithTag("seats-needed").assertTextEquals("1")
        compose.onNodeWithTag("seats-plus").assertIsNotEnabled(); compose.onNodeWithTag("seats-minus").assertIsNotEnabled()
        vm.toggleSeat("G11"); compose.waitForIdle()
        compose.onNodeWithTag("seats-plus").assertIsNotEnabled()         // two marked, two needed
        compose.onNodeWithTag("seats-minus").assertIsEnabled()
    }

    @Test fun togetherSwitchAndNoSeatWatchingWork() {
        val vm = seatsScreen(fixedShow = true)
        tap("together")
        assertTrue(vm.state.value.draft.together)
        tap("no-seat-watch")
        assertEquals(false, vm.state.value.draft.watchSeats)
        // the map and the options stay in view, dimmed and out of the accessibility tree, with the reason beside the switch
        compose.onNodeWithTag("seats-dimmed").assertExists()
        compose.onNodeWithTag("seats-dim-reason").assertTextEquals("Seats aren't watched while this is on")
        compose.onAllNodesWithTag("seat-map").assertCountEquals(0)
        compose.onAllNodesWithTag("chip-centre").assertCountEquals(0)
        compose.onNodeWithTag("no-seat-watch").assertExists()
        tap("no-seat-watch")
        compose.onAllNodesWithTag("seats-dimmed").assertCountEquals(0)
        compose.onAllNodesWithTag("seats-dim-reason").assertCountEquals(0)
        compose.onNodeWithTag("seat-map").assertExists()
    }

    @Test fun tappingTheDimmedMapChangesNothingAndTheSwitchStaysOperable() {
        val vm = seatsScreen(fixedShow = true)
        tap("no-seat-watch")
        assertEquals(false, vm.state.value.draft.watchSeats)
        val before = vm.state.value.draft.pickedSeatIds
        val dimmed = compose.onNodeWithTag("seats-dimmed")
        for (frac in listOf(0.2f, 0.5f, 0.8f)) {
            dimmed.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * frac, height * 0.1f)) }
            compose.waitForIdle()
        }
        assertEquals("a tap on the dimmed map selects nothing", before, vm.state.value.draft.pickedSeatIds)
        compose.onNodeWithTag("no-seat-watch").assertIsEnabled()
        tap("no-seat-watch")
        assertEquals(true, vm.state.value.draft.watchSeats)
    }

    @Test fun seatsNeededAndTogetherAreCardsWithAGapAndStillWork() {
        val vm = seatsScreen(fixedShow = true)
        for ((card, inner) in listOf("seats-card" to "seats-needed", "together-card" to "together")) {
            val c = compose.onNodeWithTag(card).performScrollTo().getUnclippedBoundsInRoot()
            val i = compose.onNodeWithTag(inner).getUnclippedBoundsInRoot()
            assertTrue("$inner inside $card", i.left >= c.left && i.right <= c.right && i.top >= c.top && i.bottom <= c.bottom)
        }
        val seats = compose.onNodeWithTag("seats-card").getUnclippedBoundsInRoot()
        val together = compose.onNodeWithTag("together-card").getUnclippedBoundsInRoot()
        val notify = compose.onNodeWithTag("notify-card").getUnclippedBoundsInRoot()
        assertEquals("same width as the notify card", notify.width.value, seats.width.value, 0.5f)
        assertEquals(notify.width.value, together.width.value, 0.5f)
        assertTrue("gap between the cards >= 8 dp: ${together.top - seats.bottom}", (together.top - seats.bottom).value >= 8f)
        compose.onNodeWithTag("seats-plus").performClick()
        assertEquals(3, vm.state.value.draft.seatsNow)
        compose.onNodeWithTag("together").performScrollTo().assertIsOff().performClick().assertIsOn()
    }

    @Test fun notifyOnlyIsItsOwnCardAboveTheMap() {
        seatsScreen(fixedShow = true)
        val card = compose.onNodeWithTag("notify-card").getUnclippedBoundsInRoot()
        val map = compose.onNodeWithTag("seat-map").getUnclippedBoundsInRoot()
        assertTrue("card above the map: ${card.bottom} vs ${map.top}", card.bottom <= map.top)
        compose.onNodeWithTag("notify-card").assertExists()
        compose.onNodeWithTag("no-seat-watch").assertIsOff()
        assertEquals("the card is a sibling of the seat options, not one of them", 0, compose.onAllNodesWithTag("seats-dimmed").fetchSemanticsNodes().size)
    }

    @Test fun theMapCardLegendAndTitleShareTheScreensGutter() {
        seatsScreen(fixedShow = true)
        val card = compose.onNodeWithTag("seat-map-card").performScrollTo().getUnclippedBoundsInRoot()
        val seats = compose.onNodeWithTag("seats-card").performScrollTo().getUnclippedBoundsInRoot()
        assertEquals("map card left = the other cards' left", seats.left.value, card.left.value, 0.5f)
        assertEquals("map card right = the other cards' right", seats.right.value, card.right.value, 0.5f)
        val free = compose.onNodeWithText("free").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("legend inside the gutter: ${free.left}", free.left >= seats.left)
        assertTrue("zoom cluster stays inside the card", compose.onNodeWithTag("zoom-bar").getUnclippedBoundsInRoot().right <= card.right)
    }

    @Test fun theMapTitleIsTheTheatreOverTheTimeNotOneCutLine() {
        seatsScreen(fixedShow = true)
        val title = compose.onNodeWithTag("seat-map-title").performScrollTo().getUnclippedBoundsInRoot()
        assertTrue("two lines tall: ${title.bottom - title.top}", (title.bottom - title.top) >= 28.dp)
        compose.onNodeWithText("7:00 PM", useUnmergedTree = true).assertExists()
    }

    @Test fun theNotifyOnlyCardBreathesInside() {
        seatsScreen(fixedShow = true)
        val card = compose.onNodeWithTag("notify-card").performScrollTo().getUnclippedBoundsInRoot()
        val row = compose.onNodeWithTag("no-seat-watch").getUnclippedBoundsInRoot()
        assertTrue("label clear of the top border: ${row.top - card.top}", (row.top - card.top) >= 14.dp)
        assertTrue("label clear of the bottom border: ${card.bottom - row.bottom}", (card.bottom - row.bottom) >= 14.dp)
        val map = compose.onNodeWithTag("seat-map-title").getUnclippedBoundsInRoot()
        assertTrue("16 dp below the card: ${map.top - card.bottom}", (map.top - card.bottom) >= 16.dp)
    }

    @Test fun clearEmptiesTheMarksAfterADragOnTheWideHallMap() {
        val vm = seatsScreen(fixedShow = true)
        compose.onNodeWithTag("seat-map").performScrollTo()
        compose.onNodeWithTag("seat-map-card").performTouchInput { swipe(Offset(width * 0.45f, height * 0.4f), Offset(width * 0.6f, height * 0.6f), 400) }
        compose.waitForIdle()
        assertTrue("a drag marks a block: ${vm.state.value.draft.pickedSeatIds}", vm.state.value.draft.pickedSeatIds.isNotEmpty())
        fun drawnWanted() = compose.onAllNodes(SemanticsMatcher("a wanted seat") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.endsWith(" wanted") || it.endsWith("booked and wanted") } == true }).fetchSemanticsNodes().size
        assertTrue("the map draws the marked block", drawnWanted() > 0)
        compose.onNodeWithTag("clear-marks").performScrollTo().performClick(); compose.waitForIdle()   // a real touch, not the semantics action
        assertEquals("and no longer draws it after Clear", 0, drawnWanted())
        assertTrue("Clear empties the selection", vm.state.value.draft.pickedSeatIds.isEmpty())
        compose.onAllNodesWithTag("clear-marks").assertCountEquals(0)
        compose.onNodeWithTag("legend-undo").assertExists()
    }

    @Test fun zoomButtonsChangeTheZoomAndFitResets() {
        seatsScreen(fixedShow = true)
        fun zoom() = compose.onNodeWithTag("zoom-bar").performScrollTo().fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        compose.onNodeWithTag("zoom-out").assertExists(); compose.onNodeWithTag("zoom-fit").assertExists()
        tap("zoom-fit")   // a wide hall opens zoomed in; Fit is the whole hall
        assertEquals("Zoom 100%", zoom())
        tap("zoom-in")
        assertEquals("Zoom 125%", zoom())
        tap("zoom-in")
        assertEquals("Zoom 156%", zoom())
        tap("zoom-out")
        assertEquals("Zoom 125%", zoom())
        tap("zoom-fit")
        assertEquals("Zoom 100%", zoom())
        tap("zoom-out")
        assertEquals("never below the fitted map", "Zoom 100%", zoom())
    }

    @Test fun wideMapControlsHave48dpTargetsThatDoNotOverlapAndThePillCanBePannedByAccessibilityActions() {
        seatsScreen(fixedShow = true)
        val tags = listOf("zoom-fit", "zoom-in", "zoom-out")
        tags.forEach { compose.onNodeWithTag(it).performScrollTo().assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp) }
        val bounds = tags.map { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        bounds.zipWithNext().forEach { (a, b) -> assertTrue("hit areas overlap: ${a.bottom} vs ${b.top}", a.bottom <= b.top + 0.5f) }
        val pill = compose.onNodeWithTag("scroll-pill").performScrollTo()
        pill.assertContentDescriptionEquals("Pan the seat map")
        val labels = pill.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(listOf("Pan left", "Pan right"), labels)
    }

    @Test fun aWideHallOpensZoomedInWithAPillAndFitDropsTheWholeHall() {
        seatsScreen(fixedShow = true)
        compose.onNodeWithTag("scroll-pill").performScrollTo().assertExists()
        compose.onNodeWithTag("zoom-fit").assertIsEnabled()
        tap("zoom-fit")
        compose.onAllNodesWithTag("scroll-pill").assertCountEquals(0)
        compose.onNodeWithTag("zoom-fit").assertIsNotEnabled()
        tap("zoom-in")
        compose.onNodeWithTag("scroll-pill").assertExists()
        compose.onNodeWithTag("zoom-fit").assertIsEnabled()
        compose.onNodeWithContentDescription("Zoom in").assertExists(); compose.onNodeWithContentDescription("Zoom out").assertExists(); compose.onNodeWithContentDescription("Fit").assertExists()
    }

    @Test fun theMapCardHoldsOnlyTheMapWithOneColumnOfRowLabelsOnTheLeft() {
        seatsScreen(fixedShow = true)
        val title = compose.onNodeWithTag("seat-map-title").performScrollTo().getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("seat-map-card").getUnclippedBoundsInRoot()
        assertTrue("the name sits above the card: ${title.bottom} vs ${card.top}", title.bottom <= card.top)
        val first = SeatSelection.rowLabel(alucLayout().rows.first())!!
        compose.onAllNodesWithContentDescription("row $first").assertCountEquals(1)   // left only: no duplicate on the right
        val left = compose.onNodeWithTag("row-label-$first", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("on the left of the card: ${left.left} vs ${card.left}", left.left - card.left < 30.dp)
        compose.onAllNodesWithTag("zoom-in").assertCountEquals(1)
    }

    @Test fun categoriesArePills() {
        seatsScreen(fixedShow = true)
        assertTrue("the GOLD section pill and its category chip", compose.onAllNodesWithText("GOLD").fetchSemanticsNodes().size >= 2)
    }

    @Test fun legendShowsFourStatesWhenTheHallHasAccessibleSeats() {
        seatsScreen(fixedShow = true)
        val hasAccessible = alucLayout().rows.any { r -> r.seats.any { it.accessible } }
        for (state in listOf("free", "booked", "wanted")) compose.onNodeWithTag("legend-swatch-$state", useUnmergedTree = true).performScrollTo().assertExists()
        if (hasAccessible) compose.onNodeWithText("accessible").assertExists() else compose.onAllNodesWithText("accessible").assertCountEquals(0)
    }

    @Test fun stepperButtonsCarryMinusAndPlusIcons() {
        seatsScreen(fixedShow = false)
        compose.onNodeWithTag("seats-minus-icon", useUnmergedTree = true).performScrollTo().assertExists()
        compose.onNodeWithTag("seats-plus-icon", useUnmergedTree = true).assertExists()
    }

    @Test fun togetherSwitchEndsOnTheRowsMargin() {
        seatsScreen(fixedShow = true)
        val density = compose.density.density
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot.right / density
        val track = compose.onNodeWithTag("together-track", useUnmergedTree = true).performScrollTo().fetchSemanticsNode().boundsInRoot
        val rowEnd = root - 21f - 15f                 // the kit's side padding plus the card's 15 dp: the toggle's right edge in its glass card
        assertEquals("the scaled track ends on the margin, not 4.7 dp inside it", rowEnd, track.right / density, 1f)
        assertEquals("and is the mock's 42.7 dp wide", 42.7f, (track.right - track.left) / density, 1.5f)
    }

    @Test fun seatsCrumbsNameTheShowOnceOneIsFixed() {
        val d = Draft(
            city = CITY, movie = MOVIE, movieQuery = MOVIE.title, theatres = listOf(app.seatcue.core.bms.Theatre("A", "ALLU Cinemas: Kokapet", "")),
            format = "DOLBY CINEMA", dates = setOf(SAT), fixedShow = show("A", "20251213", "S1"),
        )
        assertEquals(listOf("Monsoon Static", "Dolby Cinema", "Venue A", "Sat 13 · 7:00 PM"), seatsCrumbs(d))
        assertEquals(listOf("Monsoon Static", "Dolby Cinema", "ALLU Kokapet", "Sat 13 Dec"), seatsCrumbs(d.copy(fixedShow = null)))
        assertEquals("one ticked theatre reads as its short label on step 3 too", "ALLU Kokapet", showCrumbs(d.copy(fixedShow = null))[2])
        assertEquals("a fixed show too", "ALLU Kokapet", seatsCrumbs(d.copy(fixedShow = show("A", "20251213", "S1").copy(venueName = "ALLU Cinemas: Kokapet")))[2])
    }

    // ---- Final review I3: names, roles and states for screen readers ----

    @Test fun switchRowsAreOneToggleForScreenReaders() {
        seatsScreen(fixedShow = true)
        for ((tag, label) in listOf("together" to "Together", "accessible" to "Include wheelchair-accessible seats", "no-seat-watch" to "Don't watch seats, just tell me when shows are listed")) {
            val row = compose.onNodeWithTag(tag).performScrollTo()
            row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch))
            row.assertIsOff()
            assertEquals("$tag reads as '$label, Off, switch': the label is part of the toggle", listOf(label), row.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text })
        }
        tap("together"); compose.onNodeWithTag("together").assertIsOn()
        tap("together"); compose.onNodeWithTag("together").assertIsOff()
    }

    @Test fun seatsNeededValueIsNamedAndAdjustable() {
        val vm = seatsScreen(fixedShow = false)
        fun value() = compose.onNodeWithTag("seats-needed").fetchSemanticsNode().config
        assertEquals(listOf("Seats needed, 2"), value()[SemanticsProperties.ContentDescription])
        compose.onNodeWithTag("seats-needed").assertTextEquals("2")
        fun act(label: String) = value()[androidx.compose.ui.semantics.SemanticsActions.CustomActions].single { it.label == label }.action()
        assertEquals(listOf("More seats", "Fewer seats"), value()[androidx.compose.ui.semantics.SemanticsActions.CustomActions].map { it.label })
        act("More seats"); compose.waitForIdle()
        assertEquals(3, vm.state.value.draft.seatsNow)
        assertEquals(listOf("Seats needed, 3"), value()[SemanticsProperties.ContentDescription])
        act("Fewer seats"); act("Fewer seats"); compose.waitForIdle()
        assertEquals(1, vm.state.value.draft.seatsNow)
        assertEquals("at 1 there is nothing fewer", listOf("More seats"), value()[androidx.compose.ui.semantics.SemanticsActions.CustomActions].map { it.label })
    }

    @Test fun moreDatesAndTheTimeStepperAreButtonsNotCheckboxes() {
        toStep2(FakeBackend())
        val more = compose.onNodeWithTag("dates-more").performScrollTo().fetchSemanticsNode().config
        assertEquals(androidx.compose.ui.semantics.Role.Button, more.getOrNull(SemanticsProperties.Role))
        assertEquals("a button has no 'not selected'", null, more.getOrNull(SemanticsProperties.Selected))
        val date = compose.onAllNodes(SemanticsMatcher("date chip") { n -> SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith("date-") })[0].fetchSemanticsNode().config
        assertEquals("a date is still a selectable option", androidx.compose.ui.semantics.Role.Checkbox, date.getOrNull(SemanticsProperties.Role))
    }

    // ---- Final review minor 2: lookup failures are never silent ----

    @Test fun languageFailureShowsAMutedLineWithRetry() {
        val b = FakeBackend().apply { failEditions = true }
        setScreen(b)
        click("poster-ET00100")
        compose.onNodeWithText("Couldn't load languages").performScrollTo().assertExists()
        compose.onAllNodesWithTag("inline-error-row").assertCountEquals(1)
        b.failEditions = false
        compose.onNodeWithText("Retry").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()   // the pinned Next may cover it
        compose.onAllNodesWithTag("inline-error-row").assertCountEquals(0)
        compose.onNodeWithText("Telugu").performScrollTo().assertExists()
    }

    @Test fun failedFormatsSubLineSaysSoAndATapRetries() {
        val b = fitBackend().apply { failFormatsFor += "B" }
        toFitStep(b)
        subLine(0).assertTextEquals("Dolby Cinema · Laser 4K Atmos")
        subLine(1).assertTextEquals("Couldn't check formats")
        b.failFormatsFor.clear()
        subLine(1).performClick(); compose.waitForIdle()
        subLine(1).assertTextEquals("4DX")
        compose.onAllNodesWithTag("theatre-row").assertCountEquals(2)   // the tap retried, it did not untick the theatre
    }

    @Test fun listedShowsNoteWhenSomeTheatresCouldNotBeChecked() {
        val b = FakeBackend().apply { failDaysFor += "B"; days["A" to "20251213"] = listOf(at(19, 30)) }
        val vm = toStep2(b)
        vm.toggleTheatre("A"); vm.toggleTheatre("B"); vm.toggleDate(SAT); compose.waitForIdle()
        vm.next(); compose.waitForIdle()
        compose.onNodeWithTag("listed-partial").performScrollTo().assertTextEquals("Some theatres couldn't be checked")
        compose.onAllNodesWithTag("listed-failed").assertCountEquals(0)
    }

    // ---- Final review minor 9: marks that can never form a group ----

    private val TOGETHER_HINT = "These marked seats can't sit together — pick seats in one row or turn off Together"

    private fun reviewOnAluc(together: Boolean, marks: (SeatLayout) -> List<String>): CreateViewModel {
        val layout = alucLayout()
        val vm = setScreen(FakeBackend().apply { this.layout = layout })
        vm.selectMovie(MOVIE); vm.toggleTheatre("A"); vm.toggleDate(SAT); vm.chooseShow(show("A", "20251213", "S1"))
        vm.next(); vm.next(); vm.next()
        marks(layout).forEach { vm.toggleSeat(it) }
        if (together) vm.toggleTogether()
        compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("step-title").assertTextEquals("Review")
        return vm
    }

    private fun SeatLayout.twoNextToEachOther(row: String) = rows.first { it.name == row }.seats.zipWithNext().first { (a, b) -> !a.isGap && !b.isGap }.toList().map { it.id }

    @Test fun reviewHintsThatMarkedSeatsInTwoRowsCannotSitTogether() {
        val vm = reviewOnAluc(together = true) { l -> listOf(l.twoNextToEachOther("G")[0], l.twoNextToEachOther("H")[0]) }
        assertTrue(vm.state.value.draft.together)
        compose.onNodeWithTag("review-together-hint").performScrollTo().assertTextEquals(TOGETHER_HINT)
    }

    @Test fun reviewHasNoTogetherHintForSeatsNextToEachOther() {
        reviewOnAluc(together = true) { l -> l.twoNextToEachOther("G") }
        compose.onAllNodesWithTag("review-together-hint").assertCountEquals(0)
    }

    @Test fun reviewHasNoTogetherHintWhenTogetherIsOff() {
        val vm = reviewOnAluc(together = false) { l -> listOf(l.twoNextToEachOther("G")[0], l.twoNextToEachOther("H")[0]) }
        assertFalse(vm.state.value.draft.together)
        compose.onAllNodesWithTag("review-together-hint").assertCountEquals(0)
    }

    @Test fun theStepRetryLinksHave48dpTouchTargets() {
        setScreen(FakeBackend().apply { failListings = true })
        compose.onNodeWithTag("movies-retry").assertTouchTargetAtLeast(label = "movies-retry")
    }

    @Test fun theTheatresRetryLinkHasA48dpTouchTarget() {
        toStep2(FakeBackend().apply { failTheatres = true })
        compose.onNodeWithTag("theatres-retry").assertTouchTargetAtLeast(label = "theatres-retry")
    }

    @Test fun theListedShowsRetryLinkHasA48dpTouchTarget() {
        val vm = toStep2(FakeBackend().apply { failDays = true })
        vm.toggleTheatre("A"); vm.toggleDate(SAT); compose.waitForIdle()
        click("next")
        compose.onNodeWithTag("listed-retry").assertTouchTargetAtLeast(label = "listed-retry")
    }
}
