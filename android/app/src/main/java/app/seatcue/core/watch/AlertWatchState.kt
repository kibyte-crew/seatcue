package app.seatcue.core.watch

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.LocalDateTimeSerializer
import app.seatcue.core.model.Show
import kotlinx.serialization.Serializable
import java.time.LocalDateTime

/** Persisted as JSON: every new field must have a default. */
@Serializable data class SubWatchState(val key: String /* "S1:<venue>:<date>" or "S2:<venue>:<session>" */, val consecutiveFailures: Int = 0,
    val lastOkAt: Long? = null, val lastError: String? = null, val stopped: Boolean = false, val stoppedReason: String? = null,
    val lastCheckedAt: Long? = null, val failingNotified: Boolean = false,
    /** Stage 1 only: true once this sub-watch's first successful poll has put the shows it listed into [AlertWatchState.knownShowKeys]. */
    val baselined: Boolean = false)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class WatchedShowState(val show: Show, val matchedSeatIds: List<String> = emptyList(),
    val lastMatchAt: Long? = null, val alarmed: Boolean = false /* first match already rang (softer follow-ups) */,
    /** The seats of the last notification (alarm or follow-up) and when its poll completed; unlike [matchedSeatIds] they are not overwritten by later polls, so the match screen can tell which of them were taken since. */
    val notifiedSeatIds: List<String> = emptyList(), val notifiedAt: Long? = null,
    /**
     * Ids of the seats this alert is about that were booked at any check of this show so far; null until the show's first seat
     * check. A free seat in this set is newly opened (it was booked and has been released); a free seat not in it was open all
     * along and never rings. Kept for as long as the show can still be watched (see [AlertWatchState.everBookedByShow]), so a seat
     * that was freed, rebooked and freed again still counts, and one released while the show was outside the watched set rings too.
     */
    val everBooked: Set<String>? = null,
    /**
     * True while the last seat check of this show was BookMyShow's "sold out" answer (every seat booked, the layout itself unavailable). The next
     * layout that does come back has every free seat the alert is about newly opened (they were all booked), and clears this. See
     * [AlertWatchState.soldOutShowKeys] for the shows outside the watched set.
     */
    val soldOut: Boolean = false)
/** Persisted as JSON: every new field must have a default. */
@Serializable data class AlertWatchState(val alertId: Long, val subWatches: Map<String, SubWatchState> = emptyMap(),
    val watchedShows: List<WatchedShowState> = emptyList(), val listedSessionIds: Set<String> = emptySet() /* "<venue>:<session>" */,
    val dedupe: Map<String, Set<String>> = emptyMap() /* SeatDedupe.snapshot() */, val nextDueAtMs: Long = 0,
    val status: AlertStatus = AlertStatus.WAITING_FOR_SHOWS, val lastCheckedAt: Long? = null,
    /** Matching shows of each Stage 1 sub-watch, by sub-watch key: its last good listing plus shows missing from fewer than 3 successful polls; the watched set is rebuilt from these. */
    val knownShows: Map<String, List<Show>> = emptyMap(),
    /** "<venue>:<session>" of every show whose first seat match has already rung, kept for the alert's lifetime (only the first match per show rings). */
    val alarmedShowKeys: Set<String> = emptySet(),
    /** "<venue>:<session>" -> consecutive successful Stage 1 polls that did not list a known show; at 3 the show is dropped. */
    val absentPolls: Map<String, Int> = emptyMap(),
    /** When the last Stage 1 batch (every live S1 sub-watch, polled together) began; null before the first. Stage 1 is next due `stage1BatchAt + stage1 interval`. */
    val stage1BatchAt: Long? = null,
    /** Same for Stage 2 (every watched show's seats); null until a seat batch has run. */
    val stage2BatchAt: Long? = null,
    /**
     * "<venue>:<session>" of the shows whose free seats are not news at their first seat check: the shows each Stage 1 sub-watch listed
     * on its first successful poll (known at creation), the fixed show, and every show whose seats have been checked once. A watched
     * show that is not in here was listed later: all its free seats count as newly opened at its first check.
     * A show's key is forgotten once the show has started or its date has passed (it can no longer be watched), so the set stays small.
     */
    val knownShowKeys: Set<String> = emptySet(),
    /**
     * "<venue>:<session>" -> [WatchedShowState.everBooked] of every known show that has not started, kept also while the show is outside the
     * watched set (it is one of the earliest 5 only some of the time). A show that comes back is seeded from here, so a seat that was held
     * when it left and was released meanwhile still rings. Forgotten when the show starts or its date passes.
     */
    val everBookedByShow: Map<String, Set<String>> = emptyMap(),
    /**
     * "<venue>:<session>" -> start (IST) of a show that was dropped from [knownShows] for absence from 3 Stage 1 polls but has not started.
     * Its seat history ([everBookedByShow]) and dedupe are kept while it is in here, so a seat released during the absence still rings when
     * the show is relisted. Removed when the show is back in the listings or has started.
     */
    val droppedStarts: Map<String, @Serializable(with = LocalDateTimeSerializer::class) LocalDateTime> = emptyMap(),
    /**
     * "<venue>:<session>" of the known shows whose last seat check was BookMyShow's "sold out" answer ([WatchedShowState.soldOut]), kept also while
     * the show is outside the watched set, like [everBookedByShow]. Forgotten when the show starts or its date passes.
     */
    val soldOutShowKeys: Set<String> = emptySet(),
    /** False only for a state saved before "ring only on newly opened seats"; the engine upgrades such a state on its next tick (no baseline: the next check is the baseline). */
    val ringsOnNewlyOpened: Boolean = false)
