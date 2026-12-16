package app.seatcue.core.watch

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Show
import kotlinx.serialization.Serializable

/** Persisted as JSON: every new field must have a default. */
@Serializable data class SubWatchState(val key: String /* "S1:<venue>:<date>" or "S2:<venue>:<session>" */, val consecutiveFailures: Int = 0,
    val lastOkAt: Long? = null, val lastError: String? = null, val stopped: Boolean = false, val stoppedReason: String? = null,
    val lastCheckedAt: Long? = null, val failingNotified: Boolean = false)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class WatchedShowState(val show: Show, val matchedSeatIds: List<String> = emptyList(),
    val lastMatchAt: Long? = null, val alarmed: Boolean = false /* first match already rang (softer follow-ups) */)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class AlertWatchState(val alertId: Long, val subWatches: Map<String, SubWatchState> = emptyMap(),
    val watchedShows: List<WatchedShowState> = emptyList(), val listedSessionIds: Set<String> = emptySet() /* "<venue>:<session>" */,
    val dedupe: Map<String, Set<String>> = emptyMap() /* SeatDedupe.snapshot() */, val nextDueAtMs: Long = 0,
    val status: AlertStatus = AlertStatus.WAITING_FOR_SHOWS, val lastCheckedAt: Long? = null,
    /** Matching shows each Stage 1 sub-watch saw on its last good poll, by sub-watch key; the watched set is rebuilt from these. */
    val knownShows: Map<String, List<Show>> = emptyMap(),
    /** "<venue>:<session>" of every show whose first seat match has already rung, kept for the alert's lifetime (only the first match per show rings). */
    val alarmedShowKeys: Set<String> = emptySet())
