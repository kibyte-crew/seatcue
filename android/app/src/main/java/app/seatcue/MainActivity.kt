package app.seatcue

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.seatcue.service.ServiceController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Text("SeatCue")
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The foreground is where a foreground service may be started from: this brings the watch back after a force-stop.
        ServiceController.syncInBackground(this)
    }
}
