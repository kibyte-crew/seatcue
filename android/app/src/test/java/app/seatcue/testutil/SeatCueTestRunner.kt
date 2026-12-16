package app.seatcue.testutil

import org.junit.runners.model.FrameworkMethod
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner

/**
 * Robolectric runner for every test class: a test still running after [LIMIT_MS] is interrupted, so a stuck looper fails that test
 * fast instead of hanging the run (Gradle's 5-minute task timeout is the backstop if the interrupt is not noticed). The test body
 * stays on the Robolectric main thread, which is why this is a watchdog and not JUnit's Timeout rule.
 */
class SeatCueTestRunner(cls: Class<*>) : RobolectricTestRunner(cls) {
    override fun methodBlock(method: FrameworkMethod): Statement {
        val inner = super.methodBlock(method)
        return object : Statement() {
            override fun evaluate() {
                val testThread = Thread.currentThread()
                val watchdog = Thread {
                    try { Thread.sleep(LIMIT_MS); testThread.interrupt() } catch (_: InterruptedException) { }
                }.apply { isDaemon = true; start() }
                try { inner.evaluate() } finally { watchdog.interrupt() }
            }
        }
    }

    private companion object { const val LIMIT_MS = 60_000L }
}
