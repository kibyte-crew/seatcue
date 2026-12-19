package app.seatcue.ui.create

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.unit.dp
import app.seatcue.core.bms.Movie
import app.seatcue.data.Appearance
import app.seatcue.data.Intervals
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Polish item 16: Create step 1's Selected card, monogram tiles, dropdown footer and inline languages error. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CreateStep1PolishTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    private val searched = Movie("ETS1", "GS1", "Moon Walk Film", null)

    private fun setScreen(backend: FakeBackend): CreateViewModel {
        val vm = CreateViewModel(backend, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), { TODAY }, probeDebounceMs = 0)
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED, movingBackground = false)) {
                CreateContent(vm, Intervals(), null, onDone = {}, onExit = {}, today = TODAY)
            }
        }
        compose.waitForIdle()
        return vm
    }

    private fun search(text: String) {
        compose.onNode(hasSetTextAction()).performClick(); compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
    }

    @Test fun searchPickedMovieNotInRowsShowsSelectedCardWithRealData() {
        val vm = setScreen(FakeBackend().apply { found = listOf(searched) })
        compose.onAllNodesWithTag("selected-card").assertCountEquals(0)
        search("moon")
        compose.onAllNodesWithTag("movie-row")[0].performClick(); compose.waitForIdle()
        compose.onNodeWithTag("selected-card").assertExists()
        compose.onNodeWithTag("selected-title", useUnmergedTree = true).assertTextContains("Moon Walk Film")
        compose.onNodeWithTag("selected-detail", useUnmergedTree = true).assertTextContains("Telugu, Hindi · 2025")
        compose.onNodeWithTag("selected-art", useUnmergedTree = true).assertExists()
        assertEquals(searched, vm.state.value.draft.movie)
    }

    @Test fun rowPickedMovieShowsNoSelectedCardButKeepsItsTileSelected() {
        setScreen(FakeBackend())
        compose.onNodeWithTag("poster-ET00100").performClick(); compose.waitForIdle()
        compose.onAllNodesWithTag("selected-card").assertCountEquals(0)
    }

    @Test fun theSelectedCardClearButtonHasA48dpTarget() {
        setScreen(FakeBackend().apply { found = listOf(searched) })
        search("moon")
        compose.onAllNodesWithTag("movie-row")[0].performClick(); compose.waitForIdle()
        compose.onNodeWithTag("selected-clear").assertTouchHeightIsEqualTo(48.dp).assertTouchWidthIsEqualTo(48.dp)
    }

    @Test fun clearingTheSelectedCardDropsTheMovie() {
        val vm = setScreen(FakeBackend().apply { found = listOf(searched) })
        search("moon")
        compose.onAllNodesWithTag("movie-row")[0].performClick(); compose.waitForIdle()
        compose.onNodeWithTag("selected-clear").performClick(); compose.waitForIdle()
        compose.onAllNodesWithTag("selected-card").assertCountEquals(0)
        assertNull(vm.state.value.draft.movie)
        assertEquals("", vm.state.value.draft.movieQuery)
    }

    @Test fun posterlessSearchResultsGetAMonogramTile() {
        setScreen(FakeBackend().apply { found = listOf(searched) })
        search("moon")
        compose.onNode(hasTestTag("monogram-initials") and hasAnyAncestor(hasTestTag("movie-dropdown")), useUnmergedTree = true).assertExists()
        compose.onNode(hasTestTag("monogram-initials"), useUnmergedTree = true).assertTextContains("MW")
    }

    @Test fun monogramInitialsAreTwoAndDeterministic() {
        assertEquals("MW", monogramInitials("Moon Walk Film"))
        assertEquals("MW", monogramInitials("  moon   walk "))
        assertEquals("DU", monogramInitials("Dune"))
        assertEquals("X", monogramInitials("X"))
        assertEquals("?", monogramInitials("  "))
        assertEquals(monogramPaletteIndex("Dune"), monogramPaletteIndex("Dune"))
        assertEquals(monogramPaletteIndex("Dune"), monogramPaletteIndex(" dune "))
        assertTrue(monogramPaletteIndex("Anything at all") in 0..3)
        assertNotEquals((1..40).map { monogramPaletteIndex("Movie $it") }.toSet().size, 1)
    }

    @Test fun dropdownEndsWithAFooterSizedPadAndTheFooterHasAnIconRow() {
        setScreen(FakeBackend().apply { found = listOf(searched) })
        search("moon")
        compose.onNodeWithTag("dropdown-end-pad", useUnmergedTree = true).assertHeightIsEqualTo(46.dp)
        compose.onNodeWithTag("typed-row").assertTextContains("Use \"moon\" as typed")
        compose.onNodeWithTag("typed-row-icon", useUnmergedTree = true).assertExists()
    }

    @Test fun languagesErrorRowRetriesAndClears() {
        val b = FakeBackend().apply { failEditions = true }
        setScreen(b)
        compose.onNodeWithTag("poster-ET00100").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("inline-error-row").assertExists()
        compose.onNode(hasTestTag("inline-error-row") and hasAnyDescendant(hasText("Couldn't load languages")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Retry") and hasAnyAncestor(hasTestTag("inline-error-row")), useUnmergedTree = true).assertExists()
        b.failEditions = false
        compose.onNodeWithText("Retry").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        compose.onAllNodesWithTag("inline-error-row").assertCountEquals(0)
    }

    @Test fun noResultsShowsTheNotFoundStateAndNoSecondUseAsTypedAction() {
        val vm = setScreen(FakeBackend().apply { found = emptyList() })
        search("xyz")
        compose.onNodeWithTag("not-found-state").assertExists()
        compose.onNodeWithText("No movies match 'xyz'").assertExists()
        compose.onAllNodesWithTag("typed-row").assertCountEquals(0)
        compose.onAllNodes(hasText("Use 'xyz' as typed")).assertCountEquals(1)
        compose.onNodeWithText("Use 'xyz' as typed").performClick(); compose.waitForIdle()
        assertEquals("xyz", vm.state.value.draft.movieQuery)
        assertNull(vm.state.value.draft.movie)
    }

    @Test fun withResultsThereIsNoNotFoundState() {
        setScreen(FakeBackend().apply { found = listOf(searched) })
        search("moon")
        compose.onAllNodesWithTag("not-found-state").assertCountEquals(0)
        compose.onAllNodesWithTag("typed-row").assertCountEquals(1)
    }
}
