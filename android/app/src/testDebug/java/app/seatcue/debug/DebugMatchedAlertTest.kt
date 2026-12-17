package app.seatcue.debug

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.seatcue.AppGraph
import app.seatcue.data.Db
import app.seatcue.testutil.SeatCueTestRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class DebugMatchedAlertTest {
    private val seats = DebugMatchedAlert.layout().rows.flatMap { it.seats }.filter { !it.isGap }.associateBy { it.id }

    @Test fun matchedSeatsAreFreeAndTheTakenOneIsBooked() {
        assertTrue(seats.getValue("G10").available); assertTrue(seats.getValue("G11").available)
        assertFalse(seats.getValue("H12").available)
    }

    @Test fun hallIsTenRowsAToKWithoutI() {
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H", "J", "K"), DebugMatchedAlert.layout().rows.map { it.name })
    }

    @Test fun alarmEventCarriesTheMatchedSeats() {
        val alert = app.seatcue.data.StoredAlert(1, app.seatcue.core.model.AlertSpec("h", "HYD", DebugMatchedAlert.QUERY, "t", null, null, emptySet(), emptyList(), emptyList(), emptyList(), null,
            app.seatcue.core.model.SeatPreference(2, false, null, false, null, null, true)), false, 0, null)
        assertEquals(listOf("G10", "G11"), DebugMatchedAlert.event(alert).seats.map { it.id })
    }

    /** Every statement the database ran, in order, as (sql, bound args). */
    private fun graphLoggingTo(statements: MutableList<Pair<String, List<Any?>>>): AppGraph {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, Db::class.java).allowMainThreadQueries().setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run)
            .setQueryCallback({ sql, args -> statements += sql to args }, Runnable::run).build()
        return AppGraph(app, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), db)
    }

    @Test fun theDebugAlertIsCreatedPausedWithItsStateInOneTransaction() = runBlocking {
        val statements = mutableListOf<Pair<String, List<Any?>>>()
        val graph = graphLoggingTo(statements)
        val alert = DebugMatchedAlert.create(graph)
        assertTrue(alert.paused)
        assertEquals("never polled", emptyList<Long>(), graph.repository.activeAlerts().map { it.id })
        assertEquals(setOf(alert.id), graph.repository.observeAlerts().first().filter { it.paused }.map { it.id }.toSet())
        assertTrue("its watch state is saved", graph.repository.loadWatchState(alert.id) != null)

        val sql = statements.map { it.first }
        val insert = sql.indexOfFirst { it.startsWith("INSERT") && "`alerts`" in it }
        assertTrue("the alert is inserted: $sql", insert >= 0)
        assertTrue("already paused when inserted (no later UPDATE that a tick could miss): $sql", sql.none { it.startsWith("UPDATE") && "paused" in it })
        val state = sql.indexOfFirst { it.startsWith("INSERT") && "`watch_state`" in it }
        val outer = "BEGIN EXCLUSIVE TRANSACTION"   // what Room's withTransaction opens; the single DAO calls nest inside it
        assertTrue("both writes are inside one such transaction: $sql", outer in sql.subList(0, insert) && state > insert && outer !in sql.subList(insert, state))
    }
}
