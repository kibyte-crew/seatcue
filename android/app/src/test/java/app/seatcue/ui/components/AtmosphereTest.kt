package app.seatcue.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class AtmosphereTest {
    @get:Rule val rule = createComposeRule()

    @Test fun backgroundGlassGrainAndSweepCompose() {
        rule.mainClock.autoAdvance = false     // keep the infinite drift from blocking the test clock
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.FULL)) {
                val haze = remember { HazeState() }
                CompositionLocalProvider(LocalHazeState provides haze) {
                    Box {
                        AmbientBackground(LocalSeatCueTokens.current.glow, listOf(Color.Red), movingEnabled = true)
                        Box(Modifier.cardSurface(RoundedCornerShape(20.dp))) { Text("glass") }
                        Grain(0.1f)
                        LightSweep(1)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithText("glass").assertExists()
    }
}
