package app.seatcue.ui.motion

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.seatcue.data.Ambience
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.components.AmbientBackground
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuroraFallbackTest {
    @get:Rule val unpark = app.seatcue.testutil.UnparkedMotionRule()
    @get:Rule val rule = createComposeRule()

    private fun show(moving: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.FULL)) {
                Box { AuroraBackground(LocalSeatCueTokens.current.glow, listOf(Color.Red), Ambience.VIVID, moving) }
            }
        }
        rule.mainClock.advanceTimeBy(500)
    }

    @Test @Config(sdk = [33]) fun auroraUsesShaderOn33() {
        show()
        rule.onNodeWithTag(AuroraTags.SHADER).assertExists()
    }

    @Test @Config(sdk = [30]) fun auroraFallsBackOn30() {
        show()
        rule.onNodeWithTag(AuroraTags.FALLBACK).assertExists()
    }

    @Test @Config(sdk = [33]) fun ambientBackgroundDelegatesToAuroraOn33() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AmbientBackground(LocalSeatCueTokens.current.glow, emptyList(), true) } }
        rule.onNodeWithTag(AuroraTags.SHADER).assertExists()
    }

    @Test @Config(sdk = [30]) fun ambientBackgroundDriftsOn30() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { AmbientBackground(LocalSeatCueTokens.current.glow, emptyList(), true) } }
        rule.onNodeWithTag(AuroraTags.FALLBACK).assertExists()
    }

    @Test @Config(sdk = [30]) fun supportedBoundary() {
        assertFalse(auroraSupported(32)); assertTrue(auroraSupported(33)); assertEquals(true, auroraSupported(34))
    }
}
