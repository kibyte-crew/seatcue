package app.seatcue.ui.settings

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingRowSubtitleTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aWrappedSubtitleUsesATightLineHeight() {
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                SettingRow("Setup checklist", "Battery, notifications and other things that keep alerts reliable", Modifier.width(260.dp))
            }
        }
        val r = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("row-subtitle", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(r) }
        val layout = r.single()
        assertTrue("the subtitle wraps in a narrow row", layout.lineCount >= 2)
        val style = layout.layoutInput.style
        assertTrue("line height ${style.lineHeight} <= 1.35x font ${style.fontSize}", style.lineHeight.value <= 1.35f * style.fontSize.value)
    }
}
