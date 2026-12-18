package app.seatcue.ui.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeFadesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bottomFadeIsNotClickable() {
        compose.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { BottomFade(60.dp, Modifier) } }
        compose.onNodeWithTag("bottom-fade").assertHasNoClickAction()
    }
}
