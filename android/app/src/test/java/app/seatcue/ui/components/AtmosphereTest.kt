package app.seatcue.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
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
                        GlassSurface { Text("glass") }
                        Grain(0.1f)
                        LightSweep(1)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.onNodeWithText("glass").assertExists()
    }

    @Test fun reducedMotionRules() {
        assertFalse(motionAllowed(Motion.REDUCED, 1f))
        assertFalse(motionAllowed(Motion.SYSTEM, 0f))
        assertTrue(motionAllowed(Motion.SYSTEM, 1f))
        assertTrue(motionAllowed(Motion.FULL, 0f))
    }
}
