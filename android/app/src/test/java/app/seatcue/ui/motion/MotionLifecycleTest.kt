package app.seatcue.ui.motion

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Spec 5.8: animations run only while the UI is visible. Infinite loops must freeze when the host stops and resume on start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionLifecycleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun frame(): Bitmap = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun at(ms: Long): Bitmap { rule.mainClock.advanceTimeBy(ms); return frame() }

    private val frames = java.util.concurrent.atomic.AtomicInteger()          // withInfiniteAnimationFrame* ticks (aurora time, particles)
    private val transition = java.util.concurrent.atomic.AtomicReference(0f)  // rememberInfiniteTransition value (rings, breathing, shimmer)

    @Test fun loopsFreezeWhenStoppedAndResumeOnStart() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SeatCueTheme(Appearance(animations = Motion.FULL)) {
                val on = rememberMotionEnabled()
                if (on) androidx.compose.runtime.LaunchedEffect(Unit) { while (true) androidx.compose.animation.core.withInfiniteAnimationFrameNanos { frames.incrementAndGet() } }
                val v by rememberLoopPhase(1000)
                val cur = v; androidx.compose.runtime.SideEffect { transition.set(cur) }
                Box(Modifier.size(200.dp).background(Color.Black)) {
                    PulseRings(3, Color.White, Modifier.size(60.dp))
                    ParticleField(40, Color.White)
                    Box(Modifier.size(60.dp).background(Color.Gray).shimmer(true))
                }
            }
        }
        val running = frame()
        rule.mainClock.advanceTimeBy(300)
        val f0 = frames.get(); val t0 = transition.get()
        assertTrue("clock ticks while resumed", f0 > 0)
        assertFalse("running while resumed", running.sameAs(at(400)))
        assertTrue("f $f0->${frames.get()} t $t0->${transition.get()}", frames.get() > f0 && transition.get() != t0)

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)      // stopped: not visible
        rule.mainClock.advanceTimeBy(100)
        val f1 = frames.get(); val t1 = transition.get()
        rule.mainClock.advanceTimeBy(2000)
        assertTrue("no frames while stopped: $f1 -> ${frames.get()}", frames.get() == f1)
        assertTrue("transition frozen while stopped", transition.get() == t1)

        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.mainClock.advanceTimeBy(300)
        val f2 = frames.get(); val t2 = transition.get()
        rule.mainClock.advanceTimeBy(300)
        assertTrue("frames resume on start", frames.get() > f2)
        assertTrue("transition resumes on start", transition.get() != t2)
        assertFalse("pixels move again", frame().sameAs(at(250)))
    }
}
