package app.seatcue.ui.create

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiscardDialogTest {
    @get:Rule val compose = createComposeRule()
    private var kept = 0
    private var discarded = 0

    private fun show() = compose.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) { DiscardDialog(onKeepEditing = { kept++ }, onDiscard = { discarded++ }) }
    }

    /** The platform's own dialog window already dims the screen behind it; a second scrim of ours would stack on it (about 85 % black). */
    @Test fun theDialogPaintsNoDimOfItsOwn() {
        show()
        val img = compose.onNodeWithTag("discard-dialog").captureToImage().toPixelMap()
        assertEquals("outside the card the dialog's content is clear: ${img[2, 2]}", 0f, img[2, 2].alpha, 0.001f)
    }

    @Test fun aTapOutsideTheCardKeepsEditing() {
        show()
        compose.onNodeWithTag("discard-dialog").performTouchInput { click(Offset(8f, 8f)) }
        assertEquals(1, kept); assertEquals(0, discarded)
    }

    @Test fun theTitleIsAHeadingAndNamesThePane() {
        show()
        val title = compose.onNodeWithText("Discard this alert?").fetchSemanticsNode().config
        assertNotNull("the title is a heading", title.getOrNull(SemanticsProperties.Heading))
        assertEquals("the dialog's pane is named by its title", "Discard this alert?", compose.onNodeWithTag("discard-card").fetchSemanticsNode().config.getOrNull(SemanticsProperties.PaneTitle))
    }
}
