package app.seatcue.alert

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.seatcue.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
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

    /** The debug matched alert (and so its seat-layout hook data) is compiled into the debug variant only. */
    @Test fun debugMatchedAlertOnlyInDebug() {
        val found = try { Class.forName("app.seatcue.debug.DebugMatchedAlert"); true } catch (e: ClassNotFoundException) { false }
        assertEquals(BuildConfig.DEBUG, found)
    }

    /** Without the debug hook Match fetches the live layout, in every variant. */
    @Test fun matchLayoutHookIsUnsetByDefault() {
        org.junit.Assert.assertNull(app.seatcue.ui.match.MatchLayoutOverride.layoutFor)
    }
}
