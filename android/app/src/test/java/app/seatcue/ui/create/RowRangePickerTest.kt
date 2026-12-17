package app.seatcue.ui.create

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RowRangePickerTest {
    @get:Rule val rule = createComposeRule()

    private var got: Pair<Char, Char>? = null

    private fun show(from: Char, to: Char, letters: List<Char> = ('A'..'Z').toList()) =
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { RowRangePicker(from, to, { a, b -> got = a to b }, letters = letters) } }

    private val handles get() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

    @Test fun twoHandlesOverAToZ() {
        show('G', 'K')
        rule.onNodeWithText("G – K").assertExists()
        rule.onNodeWithText("A").assertExists(); rule.onNodeWithText("Z").assertExists()
        handles.assertCountEquals(2)
    }

    @Test fun movingEitherHandleReportsTheNewLetters() {
        show('G', 'K')
        handles[0].performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }       // first row: C
        assertEquals('C' to 'K', got)
        handles[1].performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }      // last row: U
        assertEquals('G' to 'U', got)
    }

    @Test fun reversedLettersAreShownInOrder() {
        show('K', 'G')
        rule.onNodeWithText("G – K").assertExists()
    }

    @Test fun onlyTheLettersOfALayoutAreOffered() {
        val letters = listOf('A', 'C', 'D', 'H')     // a hall with no B, E, F, G
        show('C', 'D', letters)
        rule.onNodeWithText("C – D").assertExists()
        handles[1].performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        assertEquals('C' to 'H', got)
        handles[0].performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        assertEquals('A' to 'D', got)
    }

    @Test fun oneLetterIsNothingToPick() {
        show('A', 'A', listOf('A'))
        handles.assertCountEquals(0)
        rule.onAllNodesWithText("A").assertCountEquals(0)
        assertNull(got)
    }
}
