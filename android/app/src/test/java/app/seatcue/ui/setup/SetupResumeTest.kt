package app.seatcue.ui.setup

import android.app.Application
import android.app.NotificationManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupResumeTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test fun setupValuesRefreshOnResume() {
        val owner = Owner().also { it.registry.currentState = Lifecycle.State.RESUMED }
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) { SetupScreen(app.appGraph, {}) }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("On ✓")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("setup-notifications").assertTextContains("On ✓")
        // The user turns notifications off in system settings and comes back.
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        rule.runOnUiThread { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE); owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("setup-notifications-fix") and hasText("Fix ›")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("setup-notifications-fix").assertTextContains("Fix ›")
    }
}
