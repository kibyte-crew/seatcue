package app.seatcue.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class AlertWithState(
    @Embedded val alert: AlertEntity,
    @Relation(parentColumn = "id", entityColumn = "alertId") val state: WatchStateEntity?,
)

@Dao
interface AlertDao {
    @Insert suspend fun insert(alert: AlertEntity): Long
    @Transaction @Query("SELECT * FROM alerts ORDER BY id") fun observeAll(): Flow<List<AlertWithState>>
    @Query("SELECT * FROM alerts WHERE id = :id") suspend fun alert(id: Long): AlertEntity?
    @Query("SELECT * FROM alerts WHERE paused = 0 AND endedAt IS NULL ORDER BY id") suspend fun active(): List<AlertEntity>
    @Query("UPDATE alerts SET paused = :paused WHERE id = :id") suspend fun setPaused(id: Long, paused: Boolean)
    @Query("UPDATE alerts SET endedAt = :at WHERE id = :id") suspend fun markEnded(id: Long, at: Long)
    @Query("DELETE FROM alerts WHERE id = :id") suspend fun delete(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertState(state: WatchStateEntity)
    @Query("SELECT * FROM watch_state WHERE alertId = :id") suspend fun state(id: Long): WatchStateEntity?
    @Query("SELECT COUNT(*) FROM watch_state") suspend fun stateCount(): Int
}
