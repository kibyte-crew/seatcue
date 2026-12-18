package app.seatcue.alert

import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.seatcue.MainActivity
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.testutil.SeatCueTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowKeyguardManager

/** "Slide to book" on the real activity: what happens to the ring, the keyguard and the booking URL. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class AlarmActivityTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val url = "https://in.bookmyshow.com/x"
    private val content = AlarmContent(7, "t", "b", "Monsoon Static", 0L, "ALLU", "Screen 1", "2D", listOf("G10", "G11"), url)
    private val keyguard get() = shadowOf(app.getSystemService(KeyguardManager::class.java))
    private var scenario: ActivityScenario<AlarmActivity>? = null

    @After fun close() { scenario?.close() }

    private fun launch(): AlarmActivity {
        app.appGraph.alarmPlayer.start()
        val s = ActivityScenario.launch<AlarmActivity>(content.putInto(Intent(app, AlarmActivity::class.java)))
        scenario = s
        var activity: AlarmActivity? = null
        s.onActivity { activity = it }
        return activity!!
    }

    private fun slideToBook() {
        rule.onNodeWithContentDescription("Slide to book").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun nextActivity(): Intent? = shadowOf(app).nextStartedActivity

    private fun keepsScreenOn(activity: AlarmActivity) = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0

    @Test fun aFreshlyLaunchedAlarmKeepsTheScreenOn() {
        val activity = launch()
        assertTrue(keepsScreenOn(activity))
    }

    @Test fun theScreenStopsBeingKeptOnOnceSlideToBookHasStoppedTheRingAndTheUnlockIsCancelled() {
        val activity = launch()
        keyguard.setKeyguardLocked(true); keyguard.setIsDeviceSecure(true)
        slideToBook()
        keyguard.setKeyguardLocked(true)               // the unlock is abandoned
        assertFalse(activity.isFinishing)
        assertFalse(keepsScreenOn(activity))
    }

    @Test fun aNewAlarmArrivingAfterACancelledUnlockKeepsTheScreenOnAgain() {
        val activity = launch()
        keyguard.setKeyguardLocked(true); keyguard.setIsDeviceSecure(true)
        slideToBook()
        keyguard.setKeyguardLocked(true)
        scenario!!.onActivity {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, content.putInto(Intent(app, AlarmActivity::class.java)))
        }
        assertTrue(keepsScreenOn(activity))
    }

    @Test fun bookStopsRingAndOpensUrl() {
        val activity = launch()
        keyguard.setKeyguardLocked(false)
        slideToBook()
        assertFalse("ring stopped", app.appGraph.alarmPlayer.ringing)
        assertEquals(AlarmService::class.java.name, shadowOf(app).nextStoppedService.component!!.className)
        val next = nextActivity()!!
        assertEquals(Intent.ACTION_VIEW, next.action)
        assertEquals(Uri.parse(url), next.data)
        assertTrue(activity.isFinishing)
    }

    @Test fun bookOnLockedPhoneWaitsForUnlock() {
        val activity = launch()
        keyguard.setKeyguardLocked(true); keyguard.setIsDeviceSecure(true)
        slideToBook()
        assertFalse("ring stopped at once", app.appGraph.alarmPlayer.ringing)
        assertNull("nothing opens before the unlock", nextActivity())
        keyguard.setKeyguardLocked(true)               // the system cancels the pending dismiss (unlock abandoned)
        assertNull(nextActivity())
        assertFalse("the alarm screen stays with its links", activity.isFinishing)
    }

    @Test fun bookOpensUrlOnceUnlocked() {
        val activity = launch()
        keyguard.setKeyguardLocked(true); keyguard.setIsDeviceSecure(true)
        slideToBook()
        keyguard.setKeyguardLocked(false)              // unlocked
        assertEquals(Uri.parse(url), nextActivity()!!.data)
        assertTrue(activity.isFinishing)
    }

    @Test fun bookWithNoBrowserOpensMatch() {
        val activity = launch()
        keyguard.setKeyguardLocked(false)
        shadowOf(app).checkActivities(true)            // no handler registered for ACTION_VIEW: startActivity throws ActivityNotFoundException
        slideToBook()
        val next = nextActivity()
        assertNotNull(next)
        assertEquals(MainActivity::class.java.name, next!!.component!!.className)
        assertEquals(7L, next.getLongExtra(MainActivity.EXTRA_ALERT_ID, -1))
        assertTrue(activity.isFinishing)
    }
}
