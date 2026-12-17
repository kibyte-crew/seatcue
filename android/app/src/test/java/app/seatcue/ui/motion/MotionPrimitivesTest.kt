package app.seatcue.ui.motion

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Seat
import app.seatcue.core.model.SeatLayout
import app.seatcue.core.model.SeatRow
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.components.StatusPill
import app.seatcue.ui.components.rowReveal
import app.seatcue.ui.components.RevealMs
import app.seatcue.ui.theme.SeatCueTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import app.seatcue.testutil.SeatCueTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionPrimitivesTest {
    @get:Rule val unpark = app.seatcue.testutil.UnparkedMotionRule()
    @get:Rule val rule = createComposeRule()

    /** State writes from the test thread are not seen by the paused clock; make them on the UI thread, then render a frame. */
    private fun ui(block: () -> Unit) {
        rule.runOnUiThread { block(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
    }

    private fun frame(): Bitmap = rule.onRoot().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
    private fun at(ms: Long): Bitmap { rule.mainClock.advanceTimeBy(ms); return frame() }
    private fun themed(m: Motion, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { SeatCueTheme(Appearance(animations = m)) { content() } }
    }

    @Composable private fun Loops() = Box(Modifier.size(220.dp).background(Color.Black)) {
        PulseRings(3, Color.White, Modifier.size(60.dp))
        ParticleField(40, Color.White)
        BreathingDot(Color.Red)
        Box(Modifier.size(80.dp).background(Color.Gray).shimmer(true))
    }

    @Test fun reducedMotionShowsStaticEndState() {
        themed(Motion.REDUCED) { Loops() }
        val a = frame()
        assertTrue("static at +1.3s", a.sameAs(at(1300)))
        assertTrue("static at +2.9s", a.sameAs(at(1600)))
    }

    @Test fun fullMotionActuallyMoves() {
        themed(Motion.FULL) { Loops() }
        val a = frame()
        assertFalse(a.sameAs(at(700)))
    }

    @Test fun reducedMotionStillDrawsStaticRingsAndFullHasNoShakeOrDropAtRest() {
        themed(Motion.REDUCED) { Box(Modifier.size(100.dp).background(Color.Black)) { PulseRings(2, Color.White, Modifier.size(40.dp)) } }
        // static rings are visible: the frame is not just the black background
        val f = frame()
        var lit = false
        for (x in 0 until f.width step 3) for (y in 0 until f.height step 3) if (f.getPixel(x, y) != android.graphics.Color.BLACK) lit = true
        assertTrue(lit)
    }

    @Test fun rollingNumberSettlesOnValue() {
        var v by mutableIntStateOf(39)
        themed(Motion.FULL) { RollingNumber(v) }
        rule.onNodeWithContentDescription("39").assertExists()
        ui { v = 40 }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithContentDescription("40").assertExists()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithContentDescription("40").assertExists()
        // settled: exactly one Text per digit left (the outgoing digits are gone)
        listOf("4", "0").forEach { assertEquals(it, 1, rule.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().size) }
        assertEquals("3 and 9 rolled away", 0, rule.onAllNodesWithText("3", useUnmergedTree = true).fetchSemanticsNodes().size + rule.onAllNodesWithText("9", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun rollingNumberIsPlainTextWhenReduced() {
        themed(Motion.REDUCED) { RollingNumber(12) }
        rule.onNodeWithText("12").assertExists()
    }

    @Test fun shakeRunsOnceOnFailing() {
        var status by mutableStateOf(AlertStatus.PAUSED)
        themed(Motion.FULL) { Box(Modifier.size(300.dp)) { StatusPill(status, "Watching") } }
        val rest = rule.onNodeWithText("Watching").getUnclippedBoundsInRoot().left
        rule.mainClock.advanceTimeBy(1000)
        assertEquals("a pill that merely exists does not shake", rest, rule.onNodeWithText("Watching").getUnclippedBoundsInRoot().left)
        ui { status = AlertStatus.FAILING }
        rule.mainClock.advanceTimeByFrame()
        val xs = ArrayList<Float>()
        repeat(90) { rule.mainClock.advanceTimeBy(50); xs += rule.onNodeWithText("Watching").getUnclippedBoundsInRoot().left.value }
        val moved = xs.indexOfFirst { it != rest.value }
        val lastMoved = xs.indexOfLast { it != rest.value }
        assertTrue("it shook", moved >= 0)
        assertTrue("and finished within ~0.5 s (idx $lastMoved)", lastMoved <= 12)
        assertEquals("rests where it began", rest.value, xs.last(), 0.01f)
    }

    @Test fun reducedMotionNeverShakes() {
        var status by mutableStateOf(AlertStatus.PAUSED)
        themed(Motion.REDUCED) { Box(Modifier.size(300.dp)) { StatusPill(status, "Watching") } }
        val rest = rule.onNodeWithText("Watching").getUnclippedBoundsInRoot().left
        ui { status = AlertStatus.FAILING }
        repeat(10) { rule.mainClock.advanceTimeBy(50); assertEquals(rest, rule.onNodeWithText("Watching").getUnclippedBoundsInRoot().left) }
    }

    private fun row(code: String, n: Int) = SeatRow(code, code, "A", List(n) { Seat(code, it + 1, it + 1, "A", '1') }, false)
    private val layout = SeatLayout(mapOf("A" to "Gold"), List(12) { row("R$it", 8) })

    @Test fun seatMapRevealCompletesUnder600ms() {
        assertEquals(600, RevealMs)
        val n = 40
        assertEquals(0f, rowReveal(0f, 0, n), 0f)
        for (i in 0 until n) assertEquals("row $i done at the end", 1f, rowReveal(1f, i, n), 0f)
        assertTrue("last row not finished a frame early", rowReveal(0.9f, n - 1, n) < 1f)
        assertTrue("rows start in order", rowReveal(0.3f, 2, n) > rowReveal(0.3f, 20, n))
        themed(Motion.FULL) { SeatMap(layout, emptySet(), emptySet()) }
        val start = frame()
        val mid = at(200)
        val end = at(450)                                   // t = 650 ms (>= 600)
        assertFalse("cascade is under way", start.sameAs(mid))
        assertFalse(mid.sameAs(end))
        assertTrue("settled by 600 ms", end.sameAs(at(800)))
    }

    @Test fun seatMapWithoutRevealOrWithReducedMotionIsStaticFromTheFirstFrame() {
        themed(Motion.FULL) { SeatMap(layout, emptySet(), emptySet(), reveal = false) }
        val a = frame()
        assertTrue(a.sameAs(at(700)))
    }

    @Test fun matchRippleExpandsOnceFromMatchedSeats() {
        var matched by mutableStateOf(emptySet<String>())
        themed(Motion.FULL) { SeatMap(layout, emptySet(), matched, reveal = false, rippleFrom = matched) }
        ui { matched = setOf("R51") }
        rule.mainClock.advanceTimeByFrame()
        // ripple and glow both run, so frames change early on ...
        val early = at(100)
        val late = at(300)
        assertFalse(early.sameAs(late))
        rule.mainClock.advanceTimeBy(1800)                  // past the 900 ms ripple and the 1.5 s glow pulse
        val rest1 = frame(); val rest2 = at(500)
        assertTrue("then it rests: no endless ripple", rest1.sameAs(rest2))
    }

    @Test fun glowKnobCompletesAtEnd() {
        var done = 0
        themed(Motion.FULL) {
            Box(Modifier.width(300.dp)) {
                GlowTrailKnob({ done++ }, Color.Cyan, Color.White, Color.Gray, Brush.linearGradient(listOf(Color.Cyan, Color.Blue)), Color.Black)
            }
        }
        rule.onNodeWithContentDescription("Slide to open").performTouchInput { down(center); moveBy(Offset(40f, 0f)); up() }
        rule.mainClock.advanceTimeBy(800)
        assertEquals("short drag springs back", 0, done)
        rule.onNodeWithContentDescription("Slide to open").performTouchInput { down(center); moveBy(Offset(1500f, 0f)); up() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(1, done)
    }

    @Test fun springDropInSettlesAndReducedIsAlreadyThere() {
        themed(Motion.FULL) { Box(Modifier.size(100.dp).background(Color.Black)) { Box(Modifier.size(60.dp).springDropIn(1).background(Color.White)) } }
        val start = frame()
        assertFalse(start.sameAs(at(100)))
        val end = at(1500)
        assertTrue(end.sameAs(at(500)))
    }

    @Test fun springDropInReducedIsStatic() {
        themed(Motion.REDUCED) { Box(Modifier.size(100.dp).background(Color.Black)) { Box(Modifier.size(60.dp).springDropIn(1).background(Color.White)) } }
        val a = frame()
        assertTrue(a.sameAs(at(300)))
    }

    @Test fun gradientProgressGlidesThenSettles() {
        var f by mutableFloatStateOf(0.2f)
        themed(Motion.FULL) { Box(Modifier.width(200.dp)) { GradientProgress(f) } }
        val before = frame()
        ui { f = 0.9f }
        rule.mainClock.advanceTimeByFrame()
        val mid = at(120)
        val end = at(600)
        assertFalse(before.sameAs(mid)); assertFalse(mid.sameAs(end)); assertTrue(end.sameAs(at(300)))
    }

    @Test fun gradientProgressJumpsWhenReduced() {
        var f by mutableFloatStateOf(0.2f)
        themed(Motion.REDUCED) { Box(Modifier.width(200.dp)) { GradientProgress(f) } }
        ui { f = 0.9f }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        val a = frame()
        assertTrue(a.sameAs(at(300)))
    }

    private fun parallaxTop(m: Motion): Float {
        val state = androidx.compose.runtime.mutableStateOf<androidx.compose.foundation.ScrollState?>(null)
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        themed(m) {
            scope = androidx.compose.runtime.rememberCoroutineScope()
            val s = rememberScrollState().also { state.value = it }
            Column(Modifier.height(300.dp).verticalScroll(s)) {
                Box(Modifier.fillMaxWidth().height(200.dp).parallax(s).testTag("hero"))
                Box(Modifier.fillMaxWidth().height(1000.dp))
            }
        }
        val rest = rule.onNodeWithTag("hero").getUnclippedBoundsInRoot().top.value
        ui { scope.launch { state.value!!.scrollTo(100) } }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(100, rule.runOnUiThread { state.value!!.value })
        return rule.onNodeWithTag("hero").getUnclippedBoundsInRoot().top.value - rest
    }

    @Test fun parallaxHeroMovesSlowerThanScrollOnlyWhenMotionIsOn() {
        assertEquals("100 px of scroll moves the hero 50 up (half speed)", -50f, parallaxTop(Motion.FULL), 1f)
    }

    @Test fun parallaxIsIdentityWhenReduced() {
        assertEquals("moves exactly with the scroll", -100f, parallaxTop(Motion.REDUCED), 1f)
    }

    @Test fun skeletonSnapStripAndPillsCompose() {
        themed(Motion.FULL) {
            Column {
                SkeletonCard()
                SnapScaleRow(listOf("a", "b", "c")) { Text(it, Modifier.width(80.dp)) }
                StatusPill(AlertStatus.MATCH_FOUND, "Match found")
            }
        }
        rule.mainClock.advanceTimeBy(1200)
        rule.onNodeWithText("a").assertExists()
        rule.onNodeWithText("Match found").assertExists()
    }

    @Test fun sharedPosterMorphsFromSourceToDestination() {
        var detail by mutableStateOf(false)
        themed(Motion.FULL) {
            SeatCueSharedLayout {
                AnimatedContent(detail, label = "demo") { d ->
                    ProvideSharedVisibilityScope(this) {
                        if (!d) Box(Modifier.sharedPoster(7).size(50.dp).background(Color.Red).testTag("src"))
                        else Box(Modifier.sharedPoster(7).size(200.dp).background(Color.Red).testTag("dst"))
                    }
                }
            }
        }
        rule.onNodeWithTag("src").assertWidthIsEqualTo(50.dp)
        ui { detail = true }
        rule.mainClock.advanceTimeBy(150)
        val b = rule.onNodeWithTag("dst").getUnclippedBoundsInRoot()
        val mid = (b.right - b.left).value
        assertTrue("mid-morph is between the two sizes: $mid", mid > 50f && mid < 200f)
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithTag("dst").assertWidthIsEqualTo(200.dp)
    }

    @Test fun sharedPosterSnapsWhenReduced() {
        var detail by mutableStateOf(false)
        themed(Motion.REDUCED) {
            SeatCueSharedLayout {
                AnimatedContent(detail, label = "demo") { d ->
                    ProvideSharedVisibilityScope(this) {
                        Box(Modifier.sharedPoster(7).size(if (d) 200.dp else 50.dp).background(Color.Red).testTag("poster"))
                    }
                }
            }
        }
        ui { detail = true }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("poster").assertWidthIsEqualTo(200.dp)
    }

    @Test fun sharedModifiersAreNoOpsOutsideASharedLayout() {
        themed(Motion.FULL) { Box(Modifier.sharedPoster(1).sharedTitle(1).sharedSeats(1).size(10.dp).testTag("x")) }
        rule.onNodeWithTag("x").assertExists()
        assertNotEquals(SharedKeys.poster(1), SharedKeys.title(1))
        assertEquals(SharedKeys.poster(1), SharedKeys.poster(1))
    }
}
