package app.seatcue.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.Ambience
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.GlowBlob
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class PosterTileTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val images = app.seatcue.testutil.ImagesNeverLoadRule()

    @Test fun posterTileHasNoClickableChildren() {
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                PosterTile("Monsoon Static", null, AlertStatus.MATCH_FOUND, "Sat 6 PM · ALLU", Modifier.testTag("tile"), hero = false)
            }
        }
        rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("tile")), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasClickAction() and hasTestTag("tile"), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun missingPosterShowsGeneratedTitleCardWithTitleOnce() {
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) { PosterTile("Monsoon Static", null, AlertStatus.WATCHING_SEATS, "meta here", Modifier, hero = true) }
        }
        rule.onAllNodesWithText("Monsoon Static").assertCountEquals(1)
        rule.onNodeWithText("meta here").assertExists()
        rule.onNodeWithText("Watching").assertExists()
    }

    private fun banner(landscape: String?, poster: String?) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) { BannerArt(landscape, poster, fallback = { Box(Modifier.fillMaxSize()) }) }
    }

    @Test fun bannerShowsLandscapeWhenPresent() {
        banner("http://x/l.jpg", "http://x/p.jpg")
        rule.onNodeWithTag("art-landscape", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("art-fit", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun bannerFallsBackToPortraitFitOverBackdrop() {
        banner(null, "http://x/p.jpg")
        rule.onNodeWithTag("art-fit", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("art-backdrop", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("art-landscape", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun bannerLandscapeLoadErrorFallsBackToPortraitFit() {
        app.seatcue.testutil.ImagesNeverLoadRule.install(setOf("http://x/l.jpg"))
        banner("http://x/l.jpg", "http://x/p.jpg")
        rule.waitUntil(2_000) { rule.onAllNodesWithTag("art-fit", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("art-fit", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("art-gradient", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun bannerPortraitLoadErrorFallsBackToGradient() {
        app.seatcue.testutil.ImagesNeverLoadRule.install(setOf("http://x/p.jpg"))
        banner(null, "http://x/p.jpg")
        rule.waitUntil(2_000) { rule.onAllNodesWithTag("art-gradient", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun bannerFallsBackToGradientWithoutAnyPoster() {
        banner(null, null)
        rule.onNodeWithTag("art-gradient", useUnmergedTree = true).assertExists()
    }

    @Test fun statusPillLabelsEveryStatus() {
        assertEquals(AlertStatus.entries.size, AlertStatus.entries.map { statusLabel(it) }.toSet().size)
    }

    @Test fun glowTintMixesPosterColourPerAmbienceAndKeepsAlpha() {
        val glow = listOf(GlowBlob(Color(0x33FF0000), 0f, 0f, 1f))
        val poster = listOf(Color(0xFF0000FF))
        assertEquals(glow, tintGlow(glow, poster, Ambience.OFF))
        assertEquals(glow, tintGlow(glow, emptyList(), Ambience.VIVID))
        val subtle = tintGlow(glow, poster, Ambience.SUBTLE)[0].color
        val vivid = tintGlow(glow, poster, Ambience.VIVID)[0].color
        assertEquals(0x33 / 255f, subtle.alpha, 0.01f)
        assert(vivid.blue > subtle.blue && subtle.blue > 0f)
    }
}
