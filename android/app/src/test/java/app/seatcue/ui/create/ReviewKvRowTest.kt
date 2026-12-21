package app.seatcue.ui.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.data.ThemeId
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewKvRowTest {
    @get:Rule val rule = createComposeRule()

    private val rows = listOf(
        "Waiting for shows" to "every 5 min",
        "Then watching seats" to "every 60 s · up to 5 shows",
        "Seat alert" to "Alarm, rings until dismissed",
        "Format alert" to "Notification",
        "Right now" to "4 shows live",
        "Then watching seats" to "every 60 s · up to 5 shows at a time while any of them still has seats to pick",
    )

    @Test fun reviewValuesShareTheRightEdge() {
        rule.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.MATERIAL_YOU, animations = Motion.REDUCED)) {
                Column(Modifier.width(360.dp)) { rows.forEachIndexed { i, (k, v) -> KvRow(k, v, tag = "value-$i") } }
            }
        }
        val edge = 360f - 21f   // the row's right edge: 360 dp minus the side padding
        val density = rule.density.density
        var wrapped = 0
        rows.indices.forEach { i ->
            val node = rule.onNodeWithTag("value-$i")
            val b = node.getUnclippedBoundsInRoot()
            assertEquals("row $i value right edge", edge, b.right.value, 1f)
            val results = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            if (layout.lineCount > 1) wrapped++
            for (line in 0 until layout.lineCount)
                assertEquals("row $i line $line ends at the edge", edge, b.left.value + layout.getLineRight(line) / density, 1f)
        }
        assertTrue("the long row must wrap, or the balance check below tests nothing", wrapped >= 1)
        var balancedChecked = 0
        // A value that wraps never leaves a lone short last word ("up to 5 / shows"): lines are balanced.
        rows.indices.forEach { i ->
            val results = mutableListOf<TextLayoutResult>()
            rule.onNodeWithTag("value-$i").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val l = results.single()
            if (l.lineCount > 1) {
                balancedChecked++
                val widths = (0 until l.lineCount).map { l.getLineRight(it) - l.getLineLeft(it) }
                assertTrue("row $i last line is not a lone word: $widths", widths.last() >= 0.4f * widths.max())
            }
        }
        assertEquals("balance check ran for every wrapped row", wrapped, balancedChecked)
    }
}
