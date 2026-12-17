package app.seatcue.ui.motion

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Spec 5.8: animations run only while the UI is visible. Infinite loops must freeze when the host stops and resume on start. */
@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionLifecycleTest {
    @get:Rule val unpark = app.seatcue.testutil.UnparkedMotionRule()
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun frame(): Bitmap = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun at(ms: Long): Bitmap { rule.mainClock.advanceTimeBy(ms); return frame() }

    private val clock = java.util.concurrent.atomic.AtomicReference(0f)      // the REAL aurora time loop (rememberAuroraClock)
    private val transition = java.util.concurrent.atomic.AtomicReference(0f)  // rememberLoopPhase: rings, breathing dot, shimmer

    @Test fun loopsFreezeWhenStoppedAndResumeOnStart() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.FULL)) {
                val time by rememberAuroraClock(moving = true)
                val phase by rememberLoopPhase(1000)
                val c = time; val p = phase
                androidx.compose.runtime.SideEffect { clock.set(c); transition.set(p) }
                Box(Modifier.size(200.dp).background(Color.Black)) {
                    PulseRings(3, Color.White, Modifier.size(60.dp))
                    ParticleField(40, Color.White)
                    Box(Modifier.size(60.dp).background(Color.Gray).shimmer(true))
                }
            }
        }
        val running = frame()
        rule.mainClock.advanceTimeBy(300)
        val c0 = clock.get(); val t0 = transition.get()
        assertFalse("running while resumed", running.sameAs(at(400)))
        assertTrue("aurora clock ticks: $c0 -> ${clock.get()}", clock.get() > c0 && transition.get() != t0)

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)      // stopped: not visible
        rule.mainClock.advanceTimeBy(100)
        val c1 = clock.get(); val t1 = transition.get()
        rule.mainClock.advanceTimeBy(2000)
        assertTrue("aurora clock frozen while stopped: $c1 -> ${clock.get()}", clock.get() == c1)
        assertTrue("transition frozen while stopped", transition.get() == t1)

        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.mainClock.advanceTimeBy(300)
        val c2 = clock.get(); val t2 = transition.get()
        rule.mainClock.advanceTimeBy(300)
        assertTrue("aurora clock resumes on start", clock.get() > c2)
        assertTrue("transition resumes on start", transition.get() != t2)
        assertFalse("pixels move again", frame().sameAs(at(250)))
    }

    @Test fun oneShotsDoNotReplayAfterStopStart() {
        var trigger by androidx.compose.runtime.mutableIntStateOf(0)
        var matched by androidx.compose.runtime.mutableStateOf(emptySet<String>())
        val layout = app.seatcue.core.model.SeatLayout(mapOf("A" to "Gold"), List(3) { r ->
            app.seatcue.core.model.SeatRow("R$r", "R$r", "A", List(6) { app.seatcue.core.model.Seat("R$r", it + 1, it + 1, "A", '1') }, false)
        })
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.FULL)) {
                Box(Modifier.background(Color.Black)) {
                    app.seatcue.ui.components.SeatMap(layout, emptySet(), matched, reveal = false, rippleFrom = matched)
                    Box(Modifier.size(60.dp).springDropIn(1).background(Color.White))
                    app.seatcue.ui.components.LightSweep(trigger, Modifier.size(100.dp))
                }
            }
        }
        rule.runOnUiThread { trigger = 1; matched = setOf("R11"); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(3500)                                       // sweep, drop, glow pulse and ripple all done
        val settled = frame()
        assertTrue("settled before stopping", settled.sameAs(at(300)))

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.mainClock.advanceTimeBy(500)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.mainClock.advanceTimeBy(60)
        assertTrue("nothing replayed just after start", settled.sameAs(frame()))
        assertTrue("nor shortly after", settled.sameAs(at(400)))
    }
}
