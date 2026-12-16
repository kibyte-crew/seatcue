package app.seatcue.testutil

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource

/**
 * Turns the system animator scale to 0 (the app's Motion.SYSTEM policy then renders everything static). Needed by any Robolectric
 * test that launches an Activity with Home or another screen with endless animations: those keep the paused looper from ever
 * going idle, so `setup()` hangs. Compose-rule tests that drive their own clock do not need it.
 */
class NoAnimationsRule : ExternalResource() {
    override fun before() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
}
