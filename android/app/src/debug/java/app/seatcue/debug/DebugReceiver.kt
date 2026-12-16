package app.seatcue.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.seatcue.TAG
import app.seatcue.appGraph
import app.seatcue.core.match.RowZone
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatPreference
import app.seatcue.core.model.Show
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import app.seatcue.service.ServiceController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import kotlin.coroutines.cancellation.CancellationException

/** Debug builds only (lives in `src/debug`). Seed an alert, ring a fake alarm through the real path, or delete every alert. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val graph = app.appGraph
        val pending = goAsync()
        graph.appScope.launch {
            try {
                when (intent.action) {
                    ACTION_SEED -> {
                        val spec = Json { ignoreUnknownKeys = true; coerceInputValues = true }
                            .decodeFromString(AlertSpec.serializer(), intent.getStringExtra("spec") ?: error("missing --es spec '<AlertSpec json>'"))
                        Log.i(TAG, "debug: seeded alert ${graph.repository.create(spec)}")
                        ServiceController.syncFromStore(app)
                    }
                    ACTION_ALARM -> {
                        val show = Show("ALUC", "ALLU Cinemas: Kokapet", "20991231", "0", "ET00000000", "Test Movie", "2D", "English", "DOLBY CINEMA", "SCREEN 1", LocalDateTime.of(2099, 12, 31, 19, 30))
                        val spec = AlertSpec("hyderabad", "HYD", "test", "Test Movie", null, null, emptySet(), emptyList(), emptyList(), emptyList(), null,
                            SeatPreference(2, false, null, false, null, null, true))
                        val alert = StoredAlert(TEST_ALERT_ID, spec, paused = false, createdAt = 0, endedAt = null)
                        val seats = listOf(Seat("G", 0, 10, "A", '1'), Seat("G", 0, 11, "A", '1'))
                        graph.sink.dispatch(alert, listOf(WatchEvent.SeatsFound(TEST_ALERT_ID, show, seats, firstForShow = true, zone = RowZone.MIDDLE)))
                    }
                    ACTION_CLEAR -> {
                        graph.repository.observeAlerts().first().forEach { graph.repository.delete(it.id) }
                        ServiceController.syncFromStore(app)
                        Log.i(TAG, "debug: all alerts deleted")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "debug ${intent.action} failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_SEED = "app.seatcue.DEBUG_SEED"
        const val ACTION_ALARM = "app.seatcue.DEBUG_ALARM"
        const val ACTION_CLEAR = "app.seatcue.DEBUG_CLEAR"
        const val TEST_ALERT_ID = 999_999L
    }
}
