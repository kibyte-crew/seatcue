package app.seatcue.service

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.TestApp
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.ui.setup.SetupFirstLaunch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

/** The notification link `seatcue://match/<id>` lands on the match screen; a plain launch lands on Home. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class MainNavigationTest {
    @get:Rule(order = 0) val noAnimations = NoAnimationsRule()
    @get:Rule(order = 1) val rule = createEmptyComposeRule()

    private fun launch(uri: String? = null): ActivityScenario<MainActivity> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        SetupFirstLaunch.markSeen(app)
        val intent = Intent(app, MainActivity::class.java).apply { uri?.let { data = Uri.parse(it) } }
        return ActivityScenario.launch(intent)
    }

    @Test fun launchShowsHome() {
        launch().use { rule.onNodeWithText("Create your first alert").assertExists() }
    }

    @Test fun matchLinkOpensMatchRoute() {
        launch("seatcue://match/7").use { rule.onNodeWithText("Keep watching other shows").assertExists() }
    }
}
