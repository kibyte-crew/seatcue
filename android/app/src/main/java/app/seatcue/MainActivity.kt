package app.seatcue

import android.content.Intent
import android.os.Bundle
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stopAlarmIfOpenedFromMatchLink(intent)
        setContent {
            val appearance by appGraph.prefs.appearance.collectAsState(Appearance())
            SeatCueTheme(appearance) {
                // Debug builds (and the .baseline profile build) expose test tags as resource ids so on-device flows (android/e2e, baselineprofile) can find them.
                val root = if (BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".baseline")) Modifier.fillMaxSize().semantics { testTagsAsResourceId = true } else Modifier.fillMaxSize()
                Surface(root) { SeatCueNav(this@MainActivity) }
            }
        }
    }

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
