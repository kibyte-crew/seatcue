package app.seatcue.service

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.data.AppIcon
import app.seatcue.data.Appearance
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.ui.settings.AppIcons
import app.seatcue.ui.setup.SetupFirstLaunch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

/** App-level wiring: the first launch opens Setup once, and the launcher icon is reconciled at process start. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class FirstLaunchWiringTest {
    @get:Rule(order = 0) val noAnimations = NoAnimationsRule()
    @get:Rule(order = 1) val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun launch(uri: String? = null): ActivityScenario<MainActivity> {
        val intent = Intent(app, MainActivity::class.java).apply { uri?.let { data = Uri.parse(it) } }
        return ActivityScenario.launch(intent)
    }

    @Test fun firstLaunchOpensSetupOnce() {
        assertTrue(SetupFirstLaunch.pending(app))
        launch().use {
            rule.waitForIdle()
            rule.onNodeWithText("Create your first alert").assertDoesNotExist()
            rule.onNodeWithText("Once per phone", substring = true).assertExists()
            assertFalse(SetupFirstLaunch.pending(app))   // opening Setup marked it seen
        }
        launch().use { rule.onNodeWithText("Create your first alert").assertExists() }   // the next launch goes straight to Home
    }

    @Test fun deepLinkSkipsFirstLaunchSetup() {
        launch("seatcue://match/7").use { rule.onNodeWithText("Keep watching other shows").assertExists() }
        assertTrue(SetupFirstLaunch.pending(app))
    }

    @Test fun fromAlarmIntentSkipsFirstLaunchSetup() {
        val intent = Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_FROM_ALARM, true)
        ActivityScenario.launch<MainActivity>(intent).use { rule.onNodeWithText("Create your first alert").assertExists() }
    }

    @Test fun startupReconcilesIcon() {
        runBlocking { app.appGraph.prefs.setAppearance(Appearance(appIcon = AppIcon.MONO)) }
        runBlocking { (app as app.seatcue.SeatCueApp).reconcileAppIcon().join() }
        val enabled = AppIcons.ALIASES.filter {
            app.packageManager.getComponentEnabledSetting(ComponentName(app, it)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        assertEquals(listOf(AppIcons.aliasFor(Appearance(appIcon = AppIcon.MONO), false)), enabled)
    }
}
