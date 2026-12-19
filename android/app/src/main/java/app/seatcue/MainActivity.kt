package app.seatcue

import android.content.Intent
import android.os.Build
import androidx.core.view.drawToBitmap
import android.os.Bundle
import android.window.SplashScreenView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.seatcue.ui.motion.OpeningOverlay
import app.seatcue.ui.motion.SplashHandoff
import app.seatcue.ui.motion.handleSplashExit
import app.seatcue.ui.motion.openingDurationMs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import app.seatcue.alert.AlarmService
import app.seatcue.data.Appearance
import app.seatcue.service.ServiceController
import app.seatcue.ui.nav.SeatCueNav
import app.seatcue.ui.theme.SeatCueTheme

class MainActivity : ComponentActivity() {
    private var opening by mutableStateOf<SplashHandoff?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stopAlarmIfOpenedFromMatchLink(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { view -> onSplashExit(view) }
        setContent {
            val appearance by appGraph.prefs.appearance.collectAsState(Appearance())
            SeatCueTheme(appearance) {
                // Debug builds (and the .baseline profile build) expose test tags as resource ids so on-device flows (android/e2e, baselineprofile) can find them.
                val root = if (BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".baseline")) Modifier.fillMaxSize().semantics { testTagsAsResourceId = true } else Modifier.fillMaxSize()
                Surface(root) { SeatCueNav(this@MainActivity) }
                opening?.let { OpeningOverlay(it) { opening = null } }
            }
        }
    }

    /** Runs once the first frame is drawn: reads the Animations setting, then either removes the splash at once or hands it to the bloom. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun onSplashExit(view: SplashScreenView) {
        lifecycleScope.launch {
            val duration = openingDurationMs(this@MainActivity, appGraph.prefs.appearance.first().animations)
            handleSplashExit(duration, remove = { view.remove() }, startBloom = {
                // A fresh launcher-icon drawable: the splash view's own icon bitmap is recycled when the view is removed, and drawing it then crashed.
                val icon = view.iconView ?: run { view.remove(); return@handleSplashExit }
                val centre = if (icon.width > 0) Offset(icon.x + icon.width / 2f, icon.y + icon.height / 2f) else null
                opening = SplashHandoff(splashIconCopy(icon), icon.width.toFloat().coerceAtLeast(1f), centre) { view.remove() }
            })
        }
    }

    /** The splash icon the system actually drew (the launcher alias in use, not always the default one), copied into our own bitmap so removing the splash view can't recycle it. */
    private fun splashIconCopy(icon: android.view.View): android.graphics.drawable.Drawable? =
        runCatching { android.graphics.drawable.BitmapDrawable(resources, icon.drawToBitmap()) }.getOrNull()
            ?: runCatching { packageManager.getApplicationIcon(applicationInfo) }.getOrNull()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stopAlarmIfOpenedFromMatchLink(intent)
    }

    /** `seatcue://match/<alertId>` (alarm and match notifications; the Match screen itself comes later): only the alarm's own tap ends the ringing. */
    private fun stopAlarmIfOpenedFromMatchLink(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_ALARM, false) == true) AlarmService.dismiss(this)
    }

    override fun onResume() {
        super.onResume()
        // The foreground is where a foreground service may be started from: this brings the watch back after a force-stop.
        ServiceController.syncInBackground(this)
    }

    companion object {
        const val EXTRA_ALERT_ID = "alertId"
        const val EXTRA_FROM_ALARM = "fromAlarm"
    }
}
