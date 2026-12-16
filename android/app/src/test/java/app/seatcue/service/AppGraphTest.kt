package app.seatcue.service

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.seatcue.AppGraph
import app.seatcue.SeatCueApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real wiring, as the installed app builds it: a plain [SeatCueApp] with disk database and real preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppGraphTest {
    @Test fun appGraphBuildsAndReadsAnEmptyDatabase() {
        val app = ApplicationProvider.getApplicationContext<Application>() as SeatCueApp
        val graph: AppGraph = app.graph
        assertEquals(emptyList<Any>(), runBlocking { graph.repository.activeAlerts() })
        assertEquals(0, graph.loop.totalWatchedShows)
        assertEquals(60_000L, graph.intervals.value.seatMs)
    }
}
