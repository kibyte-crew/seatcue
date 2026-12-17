package app.seatcue.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.seatcue.TAG
import app.seatcue.appGraph
import app.seatcue.core.model.AlertSpec
import app.seatcue.data.Appearance
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import app.seatcue.service.ServiceController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

/** Debug builds only (lives in `src/debug`). Seed an alert, ring a fake alarm through the real path, delete every alert, or switch theme and mode for a screenshot. */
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
                        // Rings through the real path for the debug matched alert: sliding to open shows its Match screen (offline, paused so never polled).
                        DebugMatchedAlert.installLayoutHook()
                        val alert = DebugMatchedAlert.create(graph)
                        graph.sink.dispatch(alert, listOf(DebugMatchedAlert.event(alert)))
                    }
                    ACTION_APPEARANCE -> {
                        // --es theme FROST|BOREALIS|MATERIAL_YOU, --es mode LIGHT|DARK|SYSTEM (either may be left out); --ez restore true puts back what the first change found.
                        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
                        val backup = app.getSharedPreferences("debug-appearance", Context.MODE_PRIVATE)
                        val now = graph.prefs.appearance.first()
                        if (intent.getBooleanExtra("restore", false)) {
                            backup.getString("saved", null)?.let {
                                graph.prefs.setAppearance(json.decodeFromString(Appearance.serializer(), it))
                                backup.edit().remove("saved").apply()
                            }
                        } else {
                            if (!backup.contains("saved")) backup.edit().putString("saved", json.encodeToString(Appearance.serializer(), now)).apply()
                            graph.prefs.setAppearance(now.copy(
                                theme = intent.getStringExtra("theme")?.let { ThemeId.valueOf(it) } ?: now.theme,
                                mode = intent.getStringExtra("mode")?.let { Mode.valueOf(it) } ?: now.mode,
                            ))
                        }
                        Log.i(TAG, "debug: appearance ${graph.prefs.appearance.first().let { "${it.theme} ${it.mode}" }}")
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
        const val ACTION_APPEARANCE = "app.seatcue.DEBUG_APPEARANCE"
            }
}
