package app.seatcue.service

import app.seatcue.core.watch.AlertWatchState
import app.seatcue.data.AlertRepository
import app.seatcue.data.StoredAlert

/** [AlertStore] over the Room-backed [AlertRepository]. */
class RepositoryAlertStore(private val repo: AlertRepository) : AlertStore {
    override suspend fun activeAlerts(): List<StoredAlert> = repo.activeAlerts()
    override suspend fun loadWatchState(id: Long): AlertWatchState? = repo.loadWatchState(id)
    override suspend fun saveWatchState(state: AlertWatchState): Boolean = repo.saveWatchState(state)
    override suspend fun markEnded(id: Long, at: Long) = repo.markEnded(id, at)
}
