package app.seatcue.service

import app.seatcue.core.model.AlertStatus
import app.seatcue.core.watch.AlertWatchState
import app.seatcue.core.watch.FAILING_AFTER
import app.seatcue.core.watch.WatchEngine
import app.seatcue.core.watch.WatchEvent
import app.seatcue.data.StoredAlert
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import kotlin.coroutines.cancellation.CancellationException

interface AlertStore {
    suspend fun activeAlerts(): List<StoredAlert>
    suspend fun loadWatchState(id: Long): AlertWatchState?
    /** False when the alert is gone, paused or ended: the state is not stored and the caller drops its result. */
    suspend fun saveWatchState(state: AlertWatchState): Boolean
    suspend fun markEnded(id: Long, at: Long)
}

/** Where a tick's events go (notifications, ntfy). Throwing means "not delivered": the tick is not persisted and is retried. */
fun interface EventSink { suspend fun dispatch(alert: StoredAlert, events: List<WatchEvent>) }

/**
 * What one pass left behind, for the service. [nextWakeAtMs] is [Long.MAX_VALUE] when nothing is scheduled; [activeCount]
 * does not include alerts that ended or were dropped during the pass; [seatWatching] means some alert has watched shows.
 * The alerts that need a look: [failingCount] (status FAILING, a live part that failed 5 polls in a row even behind a
 * match, or a tick that threw) and [stoppedCount] (status STOPPED: every part gave up).
 */
data class LoopResult(
    val activeCount: Int, val nextWakeAtMs: Long, val seatWatching: Boolean, val failingCount: Int, val lastCheckAtMs: Long?,
    val stoppedCount: Int = 0,
)

/**
 * One pass over all active alerts (design §3, §6); the service decides when to run the next one. Passes never overlap.
 * Per alert the order is fixed: tick, dispatch the events, save the state, and for an ended alert mark it ended last.
 * Persisting before dispatching would lose a first alarm when the dispatch crashed (its show key is already in the state).
 * A tick, dispatch or save that throws leaves the stored state alone and puts the alert on a retry timer, so one broken
 * alert cannot stop the others. No Android types: the pieces that do touch Android are behind [AlertStore] and [EventSink].
 */
class WatchLoop(
    private val store: AlertStore,
    private val engine: WatchEngine,
    private val sink: EventSink,
    private val clock: Clock,
    /** Wait before a tick that threw is tried again (the Stage 1 interval). */
    private val retryAfterMs: () -> Long = { 300_000L },
    private val log: (String) -> Unit = { System.err.println(it) },
) {
    private val pass = Mutex()
    private val retryAt = HashMap<Long, Long>()   // alert id -> epoch ms before which a failed alert is left alone
    @Volatile private var total = 0

    /**
     * Watched shows across all active alerts as of the start of the current pass. The engine reads it (through its
     * `totalWatchedShows` constructor lambda) to stretch the seat interval above 10 shows.
     */
    val totalWatchedShows: Int get() = total

    suspend fun runOnce(): LoopResult = pass.withLock {
        val now = clock.millis()
        val alerts = store.activeAlerts()
        val states = alerts.associate { it.id to store.loadWatchState(it.id) }
        total = states.values.sumOf { it?.watchedShows?.size ?: 0 }
        retryAt.keys.retainAll(alerts.mapTo(HashSet()) { it.id })

        var active = 0
        var nextWake = Long.MAX_VALUE
        var seatWatching = false
        var failing = 0
        var stopped = 0
        var lastCheck: Long? = null
        fun checked(state: AlertWatchState?) { state?.lastCheckedAt?.let { lastCheck = maxOf(lastCheck ?: it, it) } }
        fun count(state: AlertWatchState?, dueAt: Long, tickFailed: Boolean) {
            active++
            nextWake = minOf(nextWake, dueAt)
            if (state != null && state.watchedShows.isNotEmpty()) seatWatching = true
            when {
                tickFailed -> failing++
                state?.status == AlertStatus.STOPPED -> stopped++
                state != null && (state.status == AlertStatus.FAILING || state.subWatches.values.any { !it.stopped && it.consecutiveFailures >= FAILING_AFTER }) -> failing++
            }
            checked(state)
        }

        for (alert in alerts) {
            val state = states[alert.id]
            val retry = retryAt[alert.id]
            // An ended state on an alert still marked active is a crash between "save" and "markEnded": the engine hands the
            // state straight back as ENDED, so ticking it once more finishes the job.
            val due = if (retry != null) retry <= now + COALESCE_MS
            else state == null || state.status == AlertStatus.ENDED || state.nextDueAtMs <= now + COALESCE_MS
            if (!due) {
                count(state, retry ?: state!!.nextDueAtMs, tickFailed = retry != null)
                continue
            }
            when (val outcome = tickAndStore(alert, state)) {
                is Outcome.Stored -> {
                    retryAt.remove(alert.id)
                    if (outcome.ended) checked(outcome.state)
                    else count(outcome.state, outcome.state.nextDueAtMs, tickFailed = false)
                }
                Outcome.Dropped -> retryAt.remove(alert.id)
                is Outcome.Failed -> { retryAt[alert.id] = outcome.retryAt; count(state, outcome.retryAt, tickFailed = true) }
            }
        }
        // Never in the past: an alert that came due while the pass was running is picked up by an immediate next pass.
        LoopResult(active, if (nextWake == Long.MAX_VALUE) nextWake else maxOf(clock.millis(), nextWake), seatWatching, failing, lastCheck, stopped)
    }

    private sealed interface Outcome {
        class Stored(val state: AlertWatchState, val ended: Boolean) : Outcome
        data object Dropped : Outcome
        class Failed(val retryAt: Long) : Outcome
    }

    private suspend fun tickAndStore(alert: StoredAlert, state: AlertWatchState?): Outcome {
        var step = "tick"
        var retryMs = retryAfterMs()
        try {
            val result = engine.tick(alert.id, alert.spec, state)
            step = "dispatch"
            retryMs = DISPATCH_RETRY_MS   // an undelivered alarm should not wait for the next Stage 1 interval
            if (result.events.isNotEmpty()) sink.dispatch(alert, result.events)
            step = "save"
            if (!store.saveWatchState(result.state)) return Outcome.Dropped
            val ended = result.status == AlertStatus.ENDED
            if (ended) {
                step = "mark ended"
                store.markEnded(alert.id, clock.millis())
            }
            return Outcome.Stored(result.state, ended)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Alert ${alert.id}: $step failed (${e.javaClass.simpleName}: ${e.message}); trying again in ${retryMs / 1000}s")
            return Outcome.Failed(plusSaturated(clock.millis(), retryMs))
        }
    }

    companion object {
        /** Alerts due within this long of "now" are ticked in the same pass; the engine still checks its own due times strictly. */
        const val COALESCE_MS = 2_000L
        const val DISPATCH_RETRY_MS = 30_000L

        private fun plusSaturated(a: Long, b: Long) = if (b > Long.MAX_VALUE - a) Long.MAX_VALUE else a + b
    }
}
