package app.seatcue.ui.city

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.seatcue.core.bms.City
import app.seatcue.data.Appearance
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class CityPickerSheetTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val hyd = City("Hyderabad", "hyderabad", "HYD")
    private val blr = City("Bengaluru", "bengaluru", "BANG")
    private val chn = City("Chennai", "chennai", "CHEN")
    private val picked = mutableListOf<City>()
    private var retries = 0

    private fun show(state: CityListState, current: City? = hyd) = rule.setContent {
        SeatCueTheme(Appearance()) { CityPickerSheet(current, state, onRetry = { retries++ }, onPick = { picked += it }, onDismiss = {}) }
    }

    @Test fun cityPickFiltersAndSelects() {
        show(CityListState.Ready(listOf(hyd, blr, chn)), current = null)
        rule.onNodeWithTag("city-sheet").assertExists()
        rule.onNodeWithText("Bengaluru").assertExists()
        rule.onNode(hasSetTextAction()).performTextInput("hyd")
        rule.onAllNodesWithText("Bengaluru").assertCountEquals(0)
        rule.onAllNodesWithText("Chennai").assertCountEquals(0)
        rule.onNodeWithText("Hyderabad").performClick()
        rule.mainClock.advanceTimeBy(500)   // the close slide runs before onPick
        assertEquals(listOf(hyd), picked)
    }

    @Test fun filterIgnoresCaseAndDiacritics() {
        val pondy = City("Puducherry", "puducherry", "PUDU")
        val accented = City("Hyderābād", "hyd2", "HYD2")
        show(CityListState.Ready(listOf(pondy, accented, chn)), current = null)
        rule.onNode(hasSetTextAction()).performTextInput("HYDERABAD")
        rule.onNodeWithText("Hyderābād").assertExists()
        rule.onAllNodesWithText("Puducherry").assertCountEquals(0)
    }

    @Test fun currentCityIsTicked() {
        show(CityListState.Ready(listOf(hyd, blr)))
        rule.onNodeWithTag("city-current").assertExists()
        rule.onAllNodesWithText("✓").assertCountEquals(1)
        val sel = rule.onNodeWithText("Hyderabad").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected)
        assertEquals(true, sel)
    }

    @Test fun cityPickerFailureShowsRetry() {
        show(CityListState.Failed("Couldn't load cities"))
        rule.onNodeWithText("Couldn't load cities").assertExists()
        rule.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
    }

    @Test fun loadingShowsNoRowsAndNoRetry() {
        show(CityListState.Loading)
        rule.onNodeWithTag("city-loading").assertExists()
        rule.onAllNodesWithText("Retry").assertCountEquals(0)
    }

    @Test fun noMatchSaysSo() {
        show(CityListState.Ready(listOf(hyd, blr)), current = null)
        rule.onNode(hasSetTextAction()).performTextInput("zzz")
        rule.onNodeWithText("No cities match \"zzz\"").assertExists()
    }

    @Test fun emptyListSaysSo() {
        show(CityListState.Ready(emptyList()), current = null)
        rule.onNodeWithTag("city-empty").assertExists()
    }

    @Test fun backStaysConsumedDuringTheCloseSlide() {
        var dismissed = 0
        rule.setContent { SeatCueTheme(Appearance()) { CityPickerSheet(hyd, CityListState.Ready(listOf(hyd)), {}, {}, { dismissed++ }) } }
        rule.mainClock.advanceTimeBy(500)
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnUiThread { dispatcher.onBackPressed() }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(100)   // mid-slide
        assertEquals(0, dismissed)
        assertTrue("Back must still be consumed by the sheet while it slides out", dispatcher.hasEnabledCallbacks())
        rule.mainClock.autoAdvance = true
        rule.mainClock.advanceTimeBy(500)
        assertEquals(1, dismissed)
    }

    @Test fun everyRowHasItsGlyph() {
        val others = listOf("Mumbai", "Delhi-NCR", "Pune", "Kolkata", "Kochi", "Chandigarh").map { City(it, it.lowercase(), it.take(4).uppercase()) }
        val cities = listOf(hyd, blr, chn) + others
        show(CityListState.Ready(cities))
        cities.forEach {   // filtering to one row at a time keeps it on screen (the list is lazy)
            rule.onNode(hasSetTextAction()).performTextReplacement(it.name)
            rule.onNodeWithTag("city-glyph-${it.slug}", useUnmergedTree = true).assertExists()
        }
    }
}
