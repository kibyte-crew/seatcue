package app.seatcue.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.data.ThemeId
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The summary ticket is as tall as its taller column (plus the padding), never stretched past its content. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TicketHeightTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    private val ended = ticketSpec(dates = listOf("20200101"), venues = listOf("V1"), windows = emptyList(), format = null, seats = SeatPreference(2, false, null, false, null, null, true))
    private val dune = ticketSpec(
        dates = listOf("20271219", "20271220"), venues = listOf("V1"), format = "DOLBY ATMOS, LASER 4K",
        seats = SeatPreference(2, true, null, false, null, setOf("G10", "G11"), true),
    )
    private val names = mapOf("V1" to "ALLU Cinemas: Kokapet", "V2" to "PVR Nexus Mall")

    /** Ticket height minus the taller of (stub, lowest right-hand line + padding); both in dp. */
    private fun slack(spec: AlertSpec, widthDp: Int, theme: ThemeId, scale: Float = 1f, theatreNames: Map<String, String> = names): Float {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
                SeatCueTheme(Appearance(theme = theme, animations = Motion.REDUCED)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { AlertTicket(spec, theatreNames, Modifier.requiredWidth(widthDp.dp), today = LocalDate.of(2026, 12, 18)) }
                }
            }
        }
        compose.waitForIdle()
        // Unclipped px from the semantics node (the viewport clips getBoundsInRoot), as dp.
        fun top(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y / compose.density.density
        fun height(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true).fetchSemanticsNode().size.height / compose.density.density
        val ticketH = height("alert-ticket"); val stubH = height("ticket-stub"); val seatsBottom = top("ticket-seats") + height("ticket-seats")
        val content = maxOf(stubH, seatsBottom - top("alert-ticket") + 12f)
        println("ticket-height ${spec.dates} w=$widthDp $theme x$scale: ticket=$ticketH stub=$stubH seatsBottom=$seatsBottom -> slack=${ticketH - content}")
        return ticketH - content
    }

    private fun assertHugs(spec: AlertSpec, scale: Float = 1f, theatreNames: Map<String, String> = names, width: Int = 360, theme: ThemeId = ThemeId.FROST) =
        assertEquals(0f, slack(spec, width, theme, scale, theatreNames), 2f)

    @Test fun endedAlertHugsItsContentOnFrost360() = assertHugs(ended)
    @Test fun endedAlertHugsItsContentOnMaterialYou411() = assertHugs(ended, width = 411, theme = ThemeId.MATERIAL_YOU)
    @Test fun duneAlertHugsItsContentOnFrost360() = assertHugs(dune)
    @Test fun duneAlertHugsItsContentOnMaterialYou411() = assertHugs(dune, width = 411, theme = ThemeId.MATERIAL_YOU)
    @Test fun twoTheatresHugTheContent() = assertHugs(ended.copy(venueCodes = listOf("V1", "V2")))
    @Test fun aLongTheatreNameWrappingToTwoLinesHugsTheContent() =
        assertHugs(ended, theatreNames = mapOf("V1" to "Prasads Multiplex Large Screen Experience Gachibowli Hyderabad"))
    @Test fun ticketHugsItsContentAtFontScale1_3() { assertHugs(ended, scale = 1.3f) }
    @Test fun duneTicketHugsItsContentAtFontScale1_3() { assertHugs(dune, scale = 1.3f) }
    @Test fun ticketHugsItsContentAtFontScale2() { assertHugs(ended, scale = 2f) }
    @Test fun duneTicketHugsItsContentAtFontScale2() { assertHugs(dune, scale = 2f) }

    @Test fun showTicketHugsItsContentToo() {
        val now = java.time.Instant.parse("2026-12-19T06:00:00Z")
        compose.setContent {
            SeatCueTheme(Appearance(theme = ThemeId.FROST, animations = Motion.REDUCED)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ShowTicket(now.plusSeconds(7200), "ALLU Cinemas: Kokapet", "Screen 1", "DOLBY ATMOS", { now }, Modifier.requiredWidth(411.dp))
                }
            }
        }
        compose.waitForIdle()
        fun node(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true).fetchSemanticsNode()
        val d = compose.density.density
        val ticket = node("ticket"); val format = node("ticket-format")
        val content = maxOf(node("ticket-stub").size.height, ((format.positionInRoot.y - ticket.positionInRoot.y) + format.size.height + 12 * d).toInt()) / d
        assertEquals(content, ticket.size.height / d, 2f)
    }
}
