package app.seatcue.alert

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DebugOnlyTest {
    /** Runs in whichever variant is being tested: the debug tools exist exactly when BuildConfig.DEBUG. */
    @Test fun debugReceiverOnlyInDebug() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val found = try {
            app.packageManager.getReceiverInfo(ComponentName(app, "app.seatcue.debug.DebugReceiver"), 0); true
        } catch (e: PackageManager.NameNotFoundException) { false }
        assertEquals(BuildConfig.DEBUG, found)
    }
}
