package app.seatcue.ui.settings

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import app.seatcue.ui.kit.OutlinedKitButton
import app.seatcue.ui.kit.icons.SymbolIcons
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
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private val FieldShape = RoundedCornerShape(14.dp)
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
    val ink = Contrast.ensure(t.text, t.bg)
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
        GroupCard {
            row { ToggleRow("Forward alerts to ntfy", "Alerts are also posted to an ntfy topic, so a friend can get them", enabled, { enabled = it }, "ntfy-enabled") }
        }
        if (!enabled) {
            GroupCard(Modifier.testTag("ntfy-explainer")) {
                row {
                    Row(Modifier.fillMaxWidth().padding(15.8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(34.dp).background(Color(0x1F7F7F7F), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(SymbolIcons.Notifications, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                        }
                        Text(
                            "ntfy is a free app that shows notifications from a topic. Turn this on and SeatCue also posts each alert there, so a friend who subscribes gets it too.",
                            color = t.text, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            SectionLabel("How a friend subscribes")
            GroupCard {
                row { Step(1, "Install ntfy", "Free on Google Play and F-Droid") }
                row { Step(2, "Subscribe to your topic", "Enter the topic name you set here") }
            }
            val uri = LocalUriHandler.current   // runCatching below: no browser installed must not crash the tap
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ntfy-link").heightIn(min = 48.dp).clickable(role = Role.Button) { runCatching { uri.openUri(DEFAULT_SERVER) } },
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("What is ntfy?", color = t.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Icon(SymbolIcons.OpenInNew, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
            }
        } else {
            SettingsCard {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth().testTag("ntfy-server"), label = { Text("Server") }, singleLine = true, shape = FieldShape)
                    OutlinedTextField(topic, { topic = it }, Modifier.fillMaxWidth().testTag("ntfy-topic"), label = { Text("Topic") }, singleLine = true, shape = FieldShape,
                        supportingText = { Text("Anyone who knows this name can read your alerts. Share it only with friends.") })
                    val canSend = config != null && !testing
                    OutlinedKitButton(
                        if (testing) "Sending…" else "Send a test", SymbolIcons.Send,
                        { val c = config; if (c != null && !testing) { testing = true; scope.launch { testResult = onTest(c); testing = false } } },
                        Modifier.fillMaxWidth().alpha(if (canSend) 1f else 0.45f).testTag("ntfy-test"), enabled = canSend,
                    )
                    Text(testResult ?: "A test alert is posted to the topic so you can check that ntfy shows it.", color = t.muted, fontSize = 12.sp, modifier = Modifier.testTag("ntfy-result"))
                }
            }
        }
    }
}

/** One numbered step: a filled badge, the step in bold and a muted line under it. */
@Composable
private fun Step(n: Int, title: String, detail: String) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(15.8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(22.dp).background(t.text, CircleShape), contentAlignment = Alignment.Center) {
            Text("$n", color = t.bg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column {
            Text(title, color = t.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = Contrast.ensure(t.muted, t.bg), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
