package app.seatcue.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.Appearance
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.components.FormatLogos
import app.seatcue.ui.components.StatusPill
import app.seatcue.ui.create.FormatChip
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import app.seatcue.ui.create.PrimaryButton as CreatePrimaryButton
import app.seatcue.ui.settings.PrimaryButton as SettingsPrimaryButton

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class OpticalTextTest {
    @get:Rule val rule = createComposeRule()

    private fun themed(content: @Composable () -> Unit) = rule.setContent { SeatCueTheme(Appearance()) { Column { content() } } }

    @Test fun centredTextIsAsTallAsItsCapitalsAndCentredOnTheContainer() {
        themed { Box(Modifier.width(200.dp).height(48.dp).testTag("box"), contentAlignment = Alignment.Center) { Text("Hxg", Modifier.testTag("t").opticalCentred(20.sp), fontSize = 20.sp) } }
        val cap = 20f * CapHeightRatio
        assertEquals(cap, rule.onNodeWithTag("t").fetchSemanticsNode().size.height / rule.density.density, 1f)
        rule.assertOpticalGaps("box", "t", (48f - cap) / 2, (48f - cap) / 2)
    }

    @Test fun opticalPaddingGivesTheRequestedVisibleGaps() {
        themed { Box(Modifier.testTag("box")) { Text("Two\nlines", Modifier.testTag("t").opticalPadding(top = 9.dp, bottom = 11.dp, fontSize = 15.sp), fontSize = 15.sp, lineHeight = 22.sp) } }
        rule.onNodeWithTag("t").fetchSemanticsNode()
        // the text's node carries the padding: its height is the two gaps plus the capitals, one line pitch and the second baseline
        val gap = rule.onNodeWithTag("box").fetchSemanticsNode().size.height / rule.density.density
        assertEquals(9f + 11f + 15f * CapHeightRatio + 22f, gap, 1f)
    }

    @Test fun theLineHeightDoesNotMoveTheCapitals() {
        themed {
            for (lineHeight in listOf(14, 18, 30)) Box(Modifier.width(200.dp).height(40.dp).testTag("box$lineHeight"), contentAlignment = Alignment.Center) {
                Text("HOME", Modifier.testTag("t$lineHeight").opticalCentred(16.sp), fontSize = 16.sp, lineHeight = lineHeight.sp)
            }
        }
        for (lineHeight in listOf(14, 18, 30)) rule.assertOpticallyCentred("box$lineHeight", "t$lineHeight")
    }

    @Test fun pillsAndButtonsHaveEqualVisibleGapsAboveAndBelow() {
        val formats = listOf("4DX", "DOLBY ATMOS")
        themed {
            StatusPill(AlertStatus.WATCHING_SEATS, "Watching", Modifier.testTag("pill-watching"))
            StatusPill(AlertStatus.MATCH_FOUND, "Match found", Modifier.testTag("pill-match"))
            OutlinedKitButton("Retry", SymbolIcons.Refresh, {}, Modifier.testTag("btn-outlined"))
            OutlinedKitButton("Again", SymbolIcons.Refresh, {}, Modifier.testTag("btn-compact"), compact = true)
            MockChip("Morning", false, {}, modifier = Modifier.testTag("chip-off"))
            MockChip("Evening", true, {}, modifier = Modifier.testTag("chip-on"))
            for ((i, f) in formats.withIndex()) FormatChip(f, i == 1, {}, Modifier.testTag("fchip$i"))
            CreatePrimaryButton("Save alert", {}, Modifier.testTag("btn-create"))
            SettingsPrimaryButton("Save settings", Modifier.testTag("btn-settings")) {}
        }
        rule.assertOpticallyCentredText("pill-watching", "Watching")
        rule.assertOpticallyCentredText("pill-match", "Match found")
        rule.assertOpticallyCentredText("btn-outlined", "Retry")
        rule.assertOpticallyCentredText("btn-compact", "Again")
        rule.assertOpticallyCentredText("chip-off", "Morning")
        rule.assertOpticallyCentredText("chip-on", "Evening")
        for ((i, f) in formats.withIndex()) FormatLogos.chipText(f).takeIf { it.isNotEmpty() }?.let { rule.assertOpticallyCentredText("fchip$i", it) }
        rule.assertOpticallyCentredText("btn-create", "Save alert")
        rule.assertOpticallyCentredText("btn-settings", "Save settings")
    }
}
