package app.seatcue

import androidx.room.Room
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.SeatPreference
import app.seatcue.data.Db
import app.seatcue.testutil.TestSeatCueApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The app for Robolectric tests that need the graph: an in-memory database whose queries run on the calling thread, a
 * scope that runs coroutines in place and observed alerts decoded in place, so a receiver or service that "launches" has finished
 * by the time `onReceive` / `onStartCommand` returns and tests need not wait for anything.
 */
class TestApp : TestSeatCueApp() {
    override fun createGraph() = AppGraph(
        this,
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        db = Room.inMemoryDatabaseBuilder(this, Db::class.java)
            .allowMainThreadQueries().setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build(),
        decodeOn = EmptyCoroutineContext,   // observed alerts are decoded in place, so an emission is there when the test looks
    )
}

/** An alert spec that makes no network request when ticked (no theatres) and is not over until 2099. */
internal fun quietSpec(venues: List<String> = emptyList(), dates: List<String> = listOf("20991231")) =
    AlertSpec("hyderabad", "HYD", "avengers", "Avengers", null, null, emptySet(), venues, dates, emptyList(), null,
        SeatPreference(2, false, null, false, null, null, true), "ET1")
