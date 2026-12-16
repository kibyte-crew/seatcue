package app.seatcue.ui.settings

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.TAG
import app.seatcue.alert.NtfyForwarder
import app.seatcue.appGraph
import app.seatcue.data.NtfyConfig
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private const val DEFAULT_SERVER = "https://ntfy.sh"

@Composable
fun NtfyScreen(onBack: () -> Unit) {
    val graph = LocalContext.current.appGraph
    var loaded by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<NtfyConfig?>(null) }
    LaunchedEffect(Unit) { saved = graph.prefs.ntfy.first(); loaded = true }
    if (!loaded) return
    val scope = rememberCoroutineScope()
    NtfyContent(saved, onSave = { scope.launch { graph.prefs.setNtfy(it) } }, onBack = onBack, onTest = { sendTest(it) })
}

/** One test message through the same [NtfyForwarder] the alerts use. It never throws, so a failure is read from its log line. */
private suspend fun sendTest(config: NtfyConfig): String {
    var failure: String? = null
    NtfyForwarder(OkHttpClient(), log = { failure = it; Log.w(TAG, it) })
        .forward(config, "SeatCue test", "If you can read this, ntfy forwarding works.", null, urgent = false, tag = "white_check_mark")
    return failure?.let { "Failed. $it" } ?: "Sent. Check your ntfy app."
}

/**
 * [saved] is the stored config (null: forwarding is off). Edits are saved after a short pause; switching off stores null, and the
 * fields keep what was typed while the screen is open.
 */
@Composable
fun NtfyContent(saved: NtfyConfig?, onSave: (NtfyConfig?) -> Unit, onBack: () -> Unit, onTest: suspend (NtfyConfig) -> String) {
    val t = LocalSeatCueTokens.current
    var enabled by remember { mutableStateOf(saved != null) }
    var server by remember { mutableStateOf(saved?.server ?: DEFAULT_SERVER) }
    var topic by remember { mutableStateOf(saved?.topic.orEmpty()) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val config = if (topic.isNotBlank()) NtfyConfig(server.trim().ifEmpty { DEFAULT_SERVER }, topic.trim()) else null

    LaunchedEffect(enabled, server, topic) {
        if (enabled == (saved != null) && config == saved) return@LaunchedEffect   // nothing changed since the stored value
        delay(500)
        onSave(if (enabled) config else null)
    }

    SettingsScaffold("ntfy forwarding", onBack) {
        SettingsCard {
            ToggleRow("Forward alerts to ntfy", "Alerts are also posted to an ntfy topic, so a friend can get them", enabled, { enabled = it }, "ntfy-enabled")
            if (enabled) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth().testTag("ntfy-server"), label = { Text("Server") }, singleLine = true)
                    OutlinedTextField(topic, { topic = it }, Modifier.fillMaxWidth().testTag("ntfy-topic"), label = { Text("Topic") }, singleLine = true,
                        supportingText = { Text("Anyone who knows the topic name can read it: pick something hard to guess") })
                    PrimaryButton(if (testing) "Sending…" else "Send test", enabled = config != null && !testing, modifier = Modifier.testTag("ntfy-test")) {
                        val c = config ?: return@PrimaryButton
                        testing = true
                        scope.launch { testResult = onTest(c); testing = false }
                    }
                    testResult?.let { Text(it, color = t.muted, fontSize = 12.sp, modifier = Modifier.testTag("ntfy-result")) }
                }
            }
        }
    }
}
