package app.seatcue.data

import androidx.room.withTransaction
import app.seatcue.core.model.AlertSpec
import app.seatcue.core.watch.AlertWatchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlin.coroutines.CoroutineContext

data class AlertView(val id: Long, val spec: AlertSpec, val paused: Boolean, val endedAt: Long?, val state: AlertWatchState?)
data class StoredAlert(val id: Long, val spec: AlertSpec, val paused: Boolean, val createdAt: Long, val endedAt: Long?)

class AlertRepository(private val db: Db, private val now: () -> Long = System::currentTimeMillis,
                      private val log: (String) -> Unit = { System.err.println(it) },
                      /** Where [observeAlerts] decodes its JSON; tests that must see an emission at once pass an empty context. */
                      private val decodeOn: CoroutineContext = Dispatchers.Default) {
    private val dao = db.alertDao()

    /** Every alert's spec and watch state (a lot of JSON: each watched show's seat history) is decoded on [decodeOn], not on the collector's thread, which is the main one on Home. */
    fun observeAlerts(): Flow<List<AlertView>> = dao.observeAll().map { rows ->
        rows.mapNotNull { r ->
            val spec = decodeSpec(r.alert) ?: return@mapNotNull null
            AlertView(r.alert.id, spec, r.alert.paused, r.alert.endedAt, r.state?.let(::decodeState))
        }
    }.flowOn(decodeOn)

    /** [paused] and [state] (built from the new id) go in with the alert in one transaction, so no tick can see it active or without its state. */
    suspend fun create(spec: AlertSpec, paused: Boolean = false, state: ((Long) -> AlertWatchState)? = null): Long = db.withTransaction {
        val id = dao.insert(AlertEntity(specJson = json.encodeToString(AlertSpec.serializer(), spec), paused = paused, createdAt = now(), endedAt = null))
        if (state != null) writeState(state(id))
        id
    }

    /** The watch state, dedupe included, is left alone: an alert's seat preferences cannot change while it is paused, so the seats it already reported stay reported. */
    suspend fun setPaused(id: Long, paused: Boolean) = dao.setPaused(id, paused)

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
