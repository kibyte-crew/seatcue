package app.seatcue.service

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.seatcue.SeatCueApp
import app.seatcue.testutil.SeatCueTestRunner
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** An app that keeps the real startup hook (unlike TestSeatCueApp) and only records the reconcile it triggers. */
class RecordingApp : SeatCueApp() {
    var reconciles = 0
    override fun reconcileAppIcon(): Job { reconciles++; return Job().apply { complete() } }
}

/** `SeatCueApp.onCreate` itself starts the icon reconcile, once. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34], application = RecordingApp::class)
class StartupReconcileTest {
    @Test fun onCreateTriggersExactlyOneReconcile() {
        assertEquals(1, (ApplicationProvider.getApplicationContext<Application>() as RecordingApp).reconciles)
    }
}
