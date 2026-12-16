package app.seatcue.service

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.TestApp
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The notification link `seatcue://match/<id>` lands on the match route; a plain launch lands on Home. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class MainNavigationTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun animationsOff() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun launch(uri: String? = null): ActivityScenario<MainActivity> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = Intent(app, MainActivity::class.java).apply { uri?.let { data = Uri.parse(it) } }
        return ActivityScenario.launch(intent)
    }

    @Test fun launchShowsHome() {
        launch().use { rule.onNodeWithText("Create your first alert").assertExists() }
    }

    @Test fun matchLinkOpensMatchRoute() {
        launch("seatcue://match/7").use { rule.onNodeWithText("Match").assertExists() }
    }
}
