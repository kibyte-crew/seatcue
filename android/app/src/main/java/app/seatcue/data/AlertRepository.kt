package app.seatcue.data

import androidx.room.withTransaction
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.watch.AlertWatchState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

data class AlertView(val id: Long, val spec: AlertSpec, val paused: Boolean, val endedAt: Long?, val state: AlertWatchState?)
data class StoredAlert(val id: Long, val spec: AlertSpec, val paused: Boolean, val createdAt: Long, val endedAt: Long?)

class AlertRepository(private val db: Db, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.alertDao()

    fun observeAlerts(): Flow<List<AlertView>> = dao.observeAll().map { rows ->
        rows.map { AlertView(it.alert.id, decodeSpec(it.alert), it.alert.paused, it.alert.endedAt, it.state?.let(::decodeState)) }
    }

    suspend fun create(spec: AlertSpec): Long =
        dao.insert(AlertEntity(specJson = json.encodeToString(AlertSpec.serializer(), spec), paused = false, createdAt = now(), endedAt = null))

    /** Pausing clears the dedupe: seat preferences may change before resume, so old alerts must not suppress new ones. */
    suspend fun setPaused(id: Long, paused: Boolean) = db.withTransaction {
        dao.setPaused(id, paused)
        if (paused) loadWatchState(id)?.let { saveWatchState(it.copy(dedupe = emptyMap())) }
    }

    suspend fun markEnded(id: Long, at: Long) = dao.markEnded(id, at)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun activeAlerts(): List<StoredAlert> =
        dao.active().map { StoredAlert(it.id, decodeSpec(it), it.paused, it.createdAt, it.endedAt) }

    suspend fun saveWatchState(state: AlertWatchState) =
        dao.upsertState(WatchStateEntity(state.alertId, json.encodeToString(AlertWatchState.serializer(), state), now()))

    suspend fun loadWatchState(id: Long): AlertWatchState? = dao.state(id)?.let(::decodeState)

    private fun decodeSpec(e: AlertEntity) = json.decodeFromString(AlertSpec.serializer(), e.specJson)
    private fun decodeState(e: WatchStateEntity) = json.decodeFromString(AlertWatchState.serializer(), e.stateJson)

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
