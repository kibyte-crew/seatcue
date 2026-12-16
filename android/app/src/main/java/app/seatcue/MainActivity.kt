package app.seatcue

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.seatcue.alert.AlarmService
import app.seatcue.service.ServiceController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stopAlarmIfOpenedFromMatchLink(intent)
        setContent {
            MaterialTheme {
                Text("SeatCue")
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        stopAlarmIfOpenedFromMatchLink(intent)
    }

    /** `seatcue://match/<alertId>` (alarm and match notifications; the Match screen itself comes later): opening it ends the ringing. */
    private fun stopAlarmIfOpenedFromMatchLink(intent: Intent?) {
        if (intent?.data?.scheme == "seatcue") AlarmService.dismiss(this)
    }

    override fun onResume() {
        super.onResume()
        // The foreground is where a foreground service may be started from: this brings the watch back after a force-stop.
        ServiceController.syncInBackground(this)
    }

    companion object {
        const val EXTRA_ALERT_ID = "alertId"
    }
}
