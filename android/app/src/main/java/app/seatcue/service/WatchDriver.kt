package app.seatcue.service

import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * The service's loop with the Android parts left out: pass, report, wait until the next wake or until poked, repeat.
 * It never returns on its own (the service cancels it); when there is nothing active the owner of the hooks stops the
 * service, and a pass that is still wanted (a poke arrived meanwhile) simply carries on.
 *
 * @param pokes "something changed, look now" (a new alert, the alarm); a poke during a pass makes the next wait end at once.
 * @param onPassStart/onPassEnd hold the wake lock for the pass, update the notification, arm the alarm.
 */
class WatchDriver(
    private val runOnce: suspend () -> LoopResult,
    private val now: () -> Long,
    private val pokes: ReceiveChannel<Unit>,
    private val onPassStart: () -> Unit,
    private val onPassEnd: (LoopResult) -> Unit,
    private val log: (String) -> Unit,
) {
    suspend fun run(): Nothing {
        var last: LoopResult? = null
        while (true) {
            pokes.tryReceive()   // whatever it announced, the pass about to start sees
            onPassStart()
            val result = try {
                runOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Most likely the database. Not being able to read the alerts is not "no alerts": keep going, try again soon.
                log("Pass failed (${e.javaClass.simpleName}: ${e.message}); trying again in ${ERROR_RETRY_MS / 1000}s")
                (last ?: LoopResult(1, 0, false, 0, null)).let {
                    it.copy(activeCount = maxOf(1, it.activeCount), nextWakeAtMs = now() + ERROR_RETRY_MS, failingCount = maxOf(1, it.failingCount))
                }
            }
            last = result
            onPassEnd(result)
            // The cap re-reads the database now and then even if nothing is scheduled; the floor stops a hot loop.
            withTimeoutOrNull((result.nextWakeAtMs - now()).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)) { pokes.receive() }
        }
    }

    companion object {
        const val MAX_WAIT_MS = 10 * 60_000L
        const val MIN_WAIT_MS = 1_000L
        const val ERROR_RETRY_MS = 60_000L
    }
}
