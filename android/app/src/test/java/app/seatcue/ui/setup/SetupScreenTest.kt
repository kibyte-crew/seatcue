package app.seatcue.ui.setup

import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupScreenTest {
    @get:Rule val rule = createComposeRule()

    private val fixes = mutableListOf<String>()
    private var cityPicks = 0
    private val items = listOf(
        SetupItem("notifications", "Notifications allowed", true, Intent()),
        SetupItem("battery", "Battery usage unrestricted", false, Intent()),
        SetupItem("brand", "Samsung: add SeatCue to Never sleeping apps.", true, null),
        SetupItem("city", "Default city chosen", false, null),
    )

    private fun show(list: List<SetupItem> = items) = rule.setContent {
        SeatCueTheme(Appearance(animations = Motion.REDUCED)) { SetupContent(list, null, { fixes += it.id }, { cityPicks++ }, {}) }
    }

    @Test fun batteryIsFirstAndFixOpensItsIntent() {
        show()
        val battery = rule.onNodeWithTag("setup-battery").fetchSemanticsNode().boundsInRoot.top
        val notifications = rule.onNodeWithTag("setup-notifications").fetchSemanticsNode().boundsInRoot.top
        assertTrue("battery ($battery) above the other items ($notifications)", battery < notifications)
        rule.onNodeWithTag("fix-battery").performScrollTo().performClick()
        assertEquals(listOf("battery"), fixes)
    }

    @Test fun cityChooseOpensThePickerNotAnIntent() {
        show()
        rule.onNodeWithTag("fix-city").performScrollTo().performClick()
        assertEquals(1, cityPicks)
        assertTrue(fixes.isEmpty())
    }

    @Test fun okItemsHaveNoFixButton() {
        show()
        rule.onNodeWithTag("fix-notifications").assertDoesNotExist()
        rule.onNodeWithTag("setup-brand").assertExists()
    }
}
