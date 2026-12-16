package app.seatcue.core.bms

import app.seatcue.core.model.TransientBmsException
import kotlinx.coroutines.sync.Mutex

enum class Family { SEAT_LAYOUT, BYVENUE, LOOKUP, PAGE }

/** A request refused up front because its family is in a 403 backoff and the caller chose not to wait (httpStatus 403). */
class BackingOffException : TransientBmsException("backing off", 403)

/** Seat polling interval stretched so that `watchedShows` shows stay within 10 requests per minute. */
fun seatIntervalMs(baseMs: Long, watchedShows: Int): Long = maxOf(baseMs, watchedShows * 6000L)

/**
 * Serialises every BookMyShow request (at least [MIN_SPACING_MS] between starts) and applies a per-family
 * backoff after consecutive 403s. A backoff only delays callers of its own family, and is waited out before the
 * spacing lock is taken, so other families keep flowing.
 */
class RequestQueue(
    private val clock: () -> Long,
    private val sleeper: suspend (Long) -> Unit,
) {
    private class FamilyState(var consecutive403: Int = 0, var blockedUntil: Long = 0L, var backoff: Long = 0L)

    private val spacing = Mutex()
    private var lastStart: Long? = null
    private val states = Family.entries.associateWith { FamilyState() }
    private val stateLock = Any()

    /**
     * Runs [block] serially. [skipBackoff] is for a retry that must not wait out the family's backoff (it still
     * respects the spacing). With [waitForBackoff] false a family that is backed off fails at once with
     * [BackingOffException] instead of sleeping: the watch loop must not stall behind one blocked endpoint while
     * another family's polls are due. A refusal never sleeps and leaves the request spacing alone.
     */
    suspend fun <T> run(family: Family, skipBackoff: Boolean = false, waitForBackoff: Boolean = true, block: suspend () -> T): T {
        while (true) {
            // Wait out the family's backoff without holding the spacing lock (other families keep flowing).
            while (!skipBackoff) {
                val wait = remainingBackoff(family)
                if (wait <= 0) break
                if (!waitForBackoff) throw BackingOffException()
                sleeper(wait)
            }
            spacing.lock()
            try {
                // A request that ran while we queued may have renewed the backoff: go back to waiting.
                if (!skipBackoff && remainingBackoff(family) > 0) {
                    if (!waitForBackoff) throw BackingOffException()
                    continue
                }
                lastStart?.let { last ->
                    val gap = last + MIN_SPACING_MS - clock()
                    if (gap > 0) sleeper(gap)
                }
                lastStart = clock()
                return block()
            } finally {
                spacing.unlock()
            }
        }
    }

    private fun remainingBackoff(family: Family): Long =
        synchronized(stateLock) { states.getValue(family).blockedUntil - clock() }

    /** Record the outcome of a request: 403 extends the family's backoff, 2xx resets it, anything else leaves it. */
    fun onResult(family: Family, httpStatus: Int?) {
        synchronized(stateLock) {
            val s = states.getValue(family)
            when {
                httpStatus == 403 -> {
                    s.consecutive403++
                    val shift = minOf(s.consecutive403 - 1, 10)
                    s.backoff = minOf(BASE_BACKOFF_MS shl shift, MAX_BACKOFF_MS)
                    s.blockedUntil = clock() + s.backoff
                }
                httpStatus != null && httpStatus in 200..299 -> {
                    s.consecutive403 = 0; s.backoff = 0; s.blockedUntil = 0
                }
            }
        }
    }

    /** Current backoff length for [family] (0 when not backed off). */
    fun backoffMs(family: Family): Long = synchronized(stateLock) { states.getValue(family).backoff }

    companion object {
        const val MIN_SPACING_MS = 1000L
        const val BASE_BACKOFF_MS = 30_000L
        const val MAX_BACKOFF_MS = 900_000L
    }
}
