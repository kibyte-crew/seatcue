package app.seatcue.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.seatcue.data.Motion
import app.seatcue.testutil.SeatCueTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class OpeningTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun holdIsLongEnoughAndTotalStaysUnderASecond() {
        assertTrue(OpeningTimings.HOLD_MS in 400..500)
        assertTrue(OpeningTimings.TOTAL_MS <= 1000)
        assertEquals(OpeningTimings.BLOOM_MS + OpeningTimings.HOLD_MS + OpeningTimings.DISSOLVE_MS, OpeningTimings.TOTAL_MS)
    }

    @Test fun phaseBoundaries() {
        val bloomEnd = OpeningTimings.BLOOM_MS
        val holdEnd = bloomEnd + OpeningTimings.HOLD_MS
        assertEquals(OpeningFrame(0f, 1f, 1f, 1f), openingFrame(0))
        assertEquals(OpeningFrame(1f, 1f, 1f, 1f), openingFrame(bloomEnd))
        // The glowing icon is fully there for the whole hold.
        for (t in bloomEnd..holdEnd step 25) assertEquals(OpeningFrame(1f, 1f, 1f, 1f), openingFrame(t))
        val mid = openingFrame(holdEnd + OpeningTimings.DISSOLVE_MS / 2)
        assertTrue(mid.iconAlpha in 0.01f..0.99f && mid.iconScale < 1f && mid.iconScale > OpeningTimings.ICON_END_SCALE)
        assertEquals(OpeningFrame(0f, OpeningTimings.ICON_END_SCALE, 0f, 0f), openingFrame(OpeningTimings.TOTAL_MS))
        assertEquals(openingFrame(0), openingFrame(-5))
    }

    @Test fun reducedMotionHasZeroDuration() {
        assertEquals(0L, openingDurationMs(Motion.REDUCED, 1f, parked = false))
        assertEquals(0L, openingDurationMs(Motion.SYSTEM, 0f, parked = false))
        assertEquals(0L, openingDurationMs(Motion.FULL, 1f, parked = true))
        assertEquals(OpeningTimings.TOTAL_MS, openingDurationMs(Motion.SYSTEM, 1f, parked = false))
        assertEquals(OpeningTimings.TOTAL_MS, openingDurationMs(Motion.FULL, 0f, parked = false))
    }

    @Test fun exitIsInstantWhenMotionIsOff() {
        var removed = 0; var bloomed = 0
        handleSplashExit(0L, { removed++ }, { bloomed++ })
        assertEquals(1, removed); assertEquals(0, bloomed)
        handleSplashExit(OpeningTimings.TOTAL_MS, { removed++ }, { bloomed++ })
        assertEquals(1, removed); assertEquals(1, bloomed)
    }

    @Test fun systemAnimatorScaleZeroSkipsTheOpening() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var bloomed = false
        handleSplashExit(openingDurationMs(context, Motion.SYSTEM), {}, { bloomed = true })
        assertTrue(!bloomed)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertEquals(OpeningTimings.TOTAL_MS, openingDurationMs(context, Motion.SYSTEM))
    }
}
