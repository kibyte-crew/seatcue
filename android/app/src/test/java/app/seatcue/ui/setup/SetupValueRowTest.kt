package app.seatcue.ui.setup

import app.seatcue.ui.kit.touchSizeDp
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import app.seatcue.core.bms.City
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.city.CityListState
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
class SetupValueRowTest {
    @get:Rule val rule = createComposeRule()

    private val hyd = City("Hyderabad", "hyderabad", "HYD")
    private val items = listOf(
        SetupItem("notifications", "Notifications allowed", true, Intent()),
        SetupItem("fullScreen", "Alarm can open over the lock screen", true, Intent()),
        SetupItem("battery", "Battery usage unrestricted", false, Intent()),
        SetupItem("brand", "Samsung: Settings > Battery > Never sleeping apps > add SeatCue.", true, null),
        SetupItem("city", "Default city chosen", true, null),
    )
    private val ids = items.map { it.id }

    private fun show(fontScale: Float = 1f) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                SetupContent(items, hyd, CityListState.Ready(listOf(hyd)), {}, {}, {}, {})
            }
        }
    }

    private fun value(id: String) = rule.onNodeWithTag("setup-$id-value", useUnmergedTree = true)
    private fun lines(id: String): Int {
        val r = mutableListOf<TextLayoutResult>()
        value(id).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(r) }
        return r.single().lineCount
    }

    @Test fun valueRowValuesShareTheRightEdge() {
        show()
        val rights = ids.map { value(it).getUnclippedBoundsInRoot().right.value }
        rights.forEachIndexed { i, r -> assertEquals("${ids[i]} value right edge", rights[0], r, 1f) }
    }

    @Test fun wrappedRowLabelHasTightLineHeight() {
        show(1.5f)
        val r = mutableListOf<TextLayoutResult>()
        val label = rule.onAllNodes(hasTestTag("row-label") and hasAnyAncestor(hasTestTag("setup-brand")), useUnmergedTree = true).onFirst()
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(r) }
        val layout = r.single()
        assertTrue("label wraps at 1.5x font", layout.lineCount >= 2)
        val style = layout.layoutInput.style
        assertTrue("line height ${style.lineHeight} <= 1.3x font ${style.fontSize}", style.lineHeight.value <= 1.3f * style.fontSize.value)
    }

    @Test fun showMeStaysOneLine() { show(1f); assertEquals(1, lines("brand")) }
    @Test fun showMeStaysOneLineAtLargeFont() { show(1.3f); assertEquals(1, lines("brand")) }

    private fun checkLargeFont(scale: Float) {
        show(scale)
        assertEquals("On ✓ at $scale", 1, lines("notifications"))
        for (id in ids) {
            val row = rule.onNodeWithTag("setup-$id").getUnclippedBoundsInRoot()
            val v = value(id).getUnclippedBoundsInRoot()
            assertTrue("$id value inside the row at $scale", v.left >= row.left && v.right <= row.right && v.top >= row.top && v.bottom <= row.bottom)
        }
        for (id in listOf("battery", "brand")) {
            for (part in listOf("fix", "why")) {
                val b = rule.onNodeWithTag("setup-$id-$part").getUnclippedBoundsInRoot()
                assertTrue("$id-$part height ${b.bottom - b.top} at $scale", (b.bottom - b.top).value >= 47.9f && (b.right - b.left).value >= 47.9f)
            }
            val why = rule.onNodeWithTag("setup-$id-why").getUnclippedBoundsInRoot()
            val fix = rule.onNodeWithTag("setup-$id-fix").getUnclippedBoundsInRoot()
            assertTrue("$id targets overlap at $scale", why.right <= fix.left + 0.1f.dp)
        }
    }

    @Test fun valueRowAtLargeFont1_3() = checkLargeFont(1.3f)
    @Test fun valueRowAtLargeFont1_5() = checkLargeFont(1.5f)

    private val Float.dp get() = androidx.compose.ui.unit.Dp(this)

    @Test fun anOkValueRowHasA48dpTouchTarget() {
        show()
        for (id in listOf("notifications", "city")) {
            val (h, _) = rule.onNodeWithTag("setup-$id").touchSizeDp()
            assertTrue("$id touch height $h dp", h >= 47.95f)
        }
    }
}
