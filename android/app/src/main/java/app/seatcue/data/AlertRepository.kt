package app.seatcue.data

import androidx.room.withTransaction
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.watch.AlertWatchState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

data class AlertView(val id: Long, val spec: AlertSpec, val paused: Boolean, val endedAt: Long?, val state: AlertWatchState?)
data class StoredAlert(val id: Long, val spec: AlertSpec, val paused: Boolean, val createdAt: Long, val endedAt: Long?)

class AlertRepository(private val db: Db, private val now: () -> Long = System::currentTimeMillis,
                      private val log: (String) -> Unit = { System.err.println(it) }) {
    private val dao = db.alertDao()

    fun observeAlerts(): Flow<List<AlertView>> = dao.observeAll().map { rows ->
        rows.mapNotNull { r ->
            val spec = decodeSpec(r.alert) ?: return@mapNotNull null
            AlertView(r.alert.id, spec, r.alert.paused, r.alert.endedAt, r.state?.let(::decodeState))
        }
    }

    suspend fun create(spec: AlertSpec): Long =
        dao.insert(AlertEntity(specJson = json.encodeToString(AlertSpec.serializer(), spec), paused = false, createdAt = now(), endedAt = null))

    /** Pausing clears the dedupe: seat preferences may change before resume, so old alerts must not suppress new ones. */
    suspend fun setPaused(id: Long, paused: Boolean) = db.withTransaction {
        dao.setPaused(id, paused)
        if (paused) loadWatchState(id)?.let { writeState(it.copy(dedupe = emptyMap())) }
    }

    suspend fun markEnded(id: Long, at: Long) = dao.markEnded(id, at)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun activeAlerts(): List<StoredAlert> =
        dao.active().mapNotNull { a -> decodeSpec(a)?.let { StoredAlert(a.id, it, a.paused, a.createdAt, a.endedAt) } }

    /** No-op returning false when the alert is missing, paused or ended (stale in-flight engine saves must not resurrect state). */
    suspend fun saveWatchState(state: AlertWatchState): Boolean = db.withTransaction {
        val a = dao.alert(state.alertId)
        if (a == null || a.paused || a.endedAt != null) false else { writeState(state); true }
    }

    private suspend fun writeState(state: AlertWatchState) =
        dao.upsertState(WatchStateEntity(state.alertId, json.encodeToString(AlertWatchState.serializer(), state), now()))

    suspend fun loadWatchState(id: Long): AlertWatchState? = dao.state(id)?.let(::decodeState)

    private fun decodeSpec(e: AlertEntity): AlertSpec? =
        runCatching { json.decodeFromString(AlertSpec.serializer(), e.specJson) }
            .onFailure { log("Skipping alert ${e.id}: unreadable spec (${it.message})") }.getOrNull()
    private fun decodeState(e: WatchStateEntity): AlertWatchState? =
        runCatching { json.decodeFromString(AlertWatchState.serializer(), e.stateJson) }
            .onFailure { log("Ignoring watch state of alert ${e.alertId}: unreadable (${it.message})") }.getOrNull()

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }
}
