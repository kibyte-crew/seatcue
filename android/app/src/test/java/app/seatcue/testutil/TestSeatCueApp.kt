package app.seatcue.testutil

import android.provider.Settings
import app.seatcue.SeatCueApp

/**
 * The application for every Robolectric test (registered in robolectric.properties): system animations are off before anything
 * composes, so endless aurora/shimmer loops cannot keep the paused main looper from going idle. Motion tests that assert animated
 * behaviour set the scales back locally.
 */
open class TestSeatCueApp : SeatCueApp() {
    override fun onCreate() {
        listOf(Settings.Global.ANIMATOR_DURATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.WINDOW_ANIMATION_SCALE)
            .forEach { Settings.Global.putFloat(contentResolver, it, 0f) }
        super.onCreate()
    }

    override fun reconcileIconOnStartup() {}   // tests that touch the icon aliases would race the background reconcile
}
