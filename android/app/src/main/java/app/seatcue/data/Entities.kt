package app.seatcue.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val specJson: String /* AlertSpec */,
    val paused: Boolean,
    val createdAt: Long,
    val endedAt: Long?,
)

/** One JSON column holding the whole [app.seatcue.core.watch.AlertWatchState]; deleted with its alert. */
@Entity(
    tableName = "watch_state",
    foreignKeys = [ForeignKey(AlertEntity::class, parentColumns = ["id"], childColumns = ["alertId"], onDelete = ForeignKey.CASCADE)],
)
data class WatchStateEntity(
    @PrimaryKey val alertId: Long,
    val stateJson: String,
    val updatedAt: Long,
)
