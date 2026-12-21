package app.seatcue.ui.setup

import android.content.Intent
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupScreenTest {
    @get:Rule val rule = createComposeRule()

    private val hyd = City("Hyderabad", "hyderabad", "HYD")
    private val blr = City("Bengaluru", "bengaluru", "BANG")
    private val fixes = mutableListOf<String>()
    private val picked = mutableListOf<City>()
    private var done = 0
    private var loads = 0
    private val advice = "Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add SeatCue."
    private val items = listOf(
        SetupItem("notifications", "Notifications allowed", true, Intent()),
        SetupItem("fullScreen", "Alarm can open over the lock screen", true, Intent()),
        SetupItem("battery", "Battery usage unrestricted", false, Intent()),
        SetupItem("brand", advice, true, Intent()),
        SetupItem("city", "Default city chosen", true, null),
    )

    private fun show(list: List<SetupItem> = items) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
            SetupContent(list, hyd, CityListState.Ready(listOf(hyd, blr)), { loads++ }, { picked += it }, { fixes += it.id }, { done++ })
        }
    }

    @Test fun setupRowsAsMock() {
        show()
        rule.onNodeWithTag("setup-title").assertExists()
        rule.onNodeWithText("Keep watching\nin the background").assertExists()
        rule.onNodeWithText("Once per phone. Skipping any of these can miss an alert.").assertExists()
        for (label in listOf("Notifications", "Alarm over lock screen", "Battery: Unrestricted", "Samsung: never sleeping apps", "Your city"))
            rule.onNodeWithText(label).assertExists()
        assertEquals(2, rule.onAllNodesWithText("On ✓").fetchSemanticsNodes().size)
        rule.onNodeWithText("Fix ›").assertExists()
        rule.onNodeWithText("Show me ›").assertExists()
        rule.onNodeWithText("Hyderabad").assertExists()
        rule.onNodeWithText("Done").assertExists()
        rule.onNodeWithTag("city-sheet").assertDoesNotExist()
        rule.onNodeWithTag("setup-city").performScrollTo().performClick()
        rule.onNodeWithTag("city-sheet").assertExists()
        assertEquals(1, loads)
    }

    @Test fun setupExplanationBehindTap() {
        show()
        val why = "Lets SeatCue restart within seconds if the phone kills it, and keep checking through deep sleep. Without it alerts can be missed."
        rule.onNodeWithText(why).assertDoesNotExist()
        rule.onNodeWithTag("setup-battery-why").performClick()
        rule.onNodeWithText(why).assertExists()
    }

    @Test fun brandRowExplainsWithTheBrandAdvice() {
        show()
        rule.onNodeWithText("Never sleeping apps").assertDoesNotExist()
        rule.onNodeWithTag("setup-brand-why").performClick()
        rule.onNodeWithText("Never sleeping apps").assertExists()   // the path now shows as numbered steps, not one run-on sentence
    }

    @Test fun fixValueActsInOneTap() {
        show()
        rule.onNodeWithTag("setup-battery-fix").performClick()
        assertEquals(listOf("battery"), fixes)
        rule.onNodeWithTag("setup-explanation").assertDoesNotExist()
    }

    @Test fun rowBodyOpensExplanation() {
        show()
        rule.onNodeWithTag("setup-battery-why").performClick()
        rule.onNodeWithTag("setup-explanation").assertExists()
        assertTrue(fixes.isEmpty())
    }

    @Test fun brandValueShowsTheTipNotAFix() {
        show()
        rule.onNodeWithTag("setup-brand-fix").performClick()
        rule.onNodeWithText("Never sleeping apps").assertExists()
        assertTrue(fixes.isEmpty())
    }

    @Test fun splitTargetsAreBigEnoughAndDoNotOverlap() {
        show()
        for (id in listOf("battery", "brand")) {
            val why = rule.onNodeWithTag("setup-$id-why").getUnclippedBoundsInRoot()
            val fix = rule.onNodeWithTag("setup-$id-fix").getUnclippedBoundsInRoot()
            assertTrue("$id why height ${why.bottom - why.top}", (why.bottom - why.top).value >= 48f)
            assertTrue("$id fix size", (fix.bottom - fix.top).value >= 48f && (fix.right - fix.left).value >= 48f)
            assertTrue("$id targets overlap", why.right <= fix.left)
        }
    }

    @Test fun okRowsHaveNoFixTarget() {
        show()
        rule.onNodeWithTag("setup-notifications-fix").assertDoesNotExist()
        rule.onNodeWithTag("setup-notifications-why").assertDoesNotExist()
    }

    @Test fun explanationOffersFixWhenNotOk() {
        val broken = listOf("notifications", "fullScreen", "battery", "exactAlarms").map { SetupItem(it, "x", false, Intent()) }
        show(broken + SetupItem("city", "Default city chosen", true, null))
        for (item in broken) {
            rule.onNodeWithTag("setup-${item.id}-why").performClick()
            rule.onNodeWithTag("fix-${item.id}").assertExists()
            rule.onNodeWithTag("explain-close").assertExists()
            rule.onNodeWithTag("explain-close").performClick()
            rule.onNodeWithTag("fix-${item.id}").assertDoesNotExist()
        }
        rule.onNodeWithTag("setup-notifications-why").performClick()
        rule.onNodeWithTag("fix-notifications").performClick()
        assertEquals(listOf("notifications"), fixes)
    }

    @Test fun dismissingExplanationKeepsSetup() {
        show()
        // Back closes the dialog only
        rule.onNodeWithTag("setup-battery-why").performClick()
        rule.onNodeWithTag("setup-explanation").assertExists()
        rule.runOnUiThread { org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag("setup-explanation").assertDoesNotExist()
        rule.onNodeWithTag("setup-title").assertExists()
        assertEquals(0, done)
        // A tap outside the dialog cannot be injected into a Robolectric dialog window: settings.sh covers it on the phone.
    }

    @Test fun setupActionValuesAmber() {
        fun v(id: String, ok: Boolean) = setupValue(SetupItem(id, "x", ok, null), hyd)
        assertEquals(SetupValue("Fix ›", true), v("battery", false))
        assertEquals(SetupValue("Show me ›", true), v("brand", true))
        assertEquals(SetupValue("On ✓", false), v("notifications", true))
        assertEquals(SetupValue("Hyderabad", false), v("city", true))
    }

    @Test fun fixInTheExplanationOpensTheIntent() {
        show()
        rule.onNodeWithTag("setup-battery-why").performClick()
        rule.onNodeWithTag("fix-battery").performClick()
        assertEquals(listOf("battery"), fixes)
    }

    @Test fun okRowsHaveNoFixButton() {
        show()
        rule.onNodeWithTag("setup-notifications").performClick()   // an OK row is one target: tapping it explains
        rule.onNodeWithTag("fix-notifications").assertDoesNotExist()
        assertTrue(fixes.isEmpty())
    }

    @Test fun pickingACityReportsIt() {
        show()
        rule.onNodeWithTag("setup-city").performScrollTo().performClick()
        rule.onNodeWithText("Bengaluru").performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        assertEquals(listOf(blr), picked)
    }

    @Test fun doneLeaves() {
        show()
        rule.onNodeWithText("Done").performClick()
        assertEquals(1, done)
    }
}
