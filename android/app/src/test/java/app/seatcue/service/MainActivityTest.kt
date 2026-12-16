package app.seatcue.service

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.seatcue.MainActivity
import app.seatcue.TestApp
import app.seatcue.appGraph
import app.seatcue.quietSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Opening the app (re)starts the watch, e.g. after the user force-stopped it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class MainActivityTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Home runs endless animations (aurora, skeleton shimmer) that never let Robolectric's looper go idle; the system "animations off" setting turns them all static. */
    @Before fun animationsOff() {
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test fun resumeStartsServiceWhenAlertsExist() {
        runBlocking { app.appGraph.repository.create(quietSpec()) }
        Robolectric.buildActivity(MainActivity::class.java).setup()
        val started = shadowOf(app).nextStartedService
        assertNotNull(started)
        assertEquals(WatchService::class.java.name, started.component!!.className)
    }

    @Test fun resumeLeavesServiceStoppedWithoutAlerts() {
        Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNull(shadowOf(app).nextStartedService)
    }
}
