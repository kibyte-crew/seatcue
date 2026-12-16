package app.seatcue.ui.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.seatcue.AppGraph
import app.seatcue.core.bms.City
import app.seatcue.ui.components.GlassSurface
import app.seatcue.ui.settings.PrimaryButton
import app.seatcue.ui.settings.SectionLabel
import app.seatcue.ui.settings.SettingsScaffold
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

private val WHY = mapOf(
    "battery" to "Lets SeatCue restart within seconds if the phone kills it, and keep checking through deep sleep. Without it alerts can be missed.",
    "notifications" to "Seat and show updates arrive as notifications.",
    "fullScreen" to "So the alarm can take over the screen when seats open.",
    "exactAlarms" to "Wakes the watcher on time while the phone is idle.",
    "city" to "Where we look for theatres and shows when you create an alert.",
)

/** Reads the checklist again every time the screen is resumed (back from a system settings screen), off the main thread. */
@Composable
fun SetupScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<SetupItem>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    val city by graph.prefs.defaultCity.collectAsState(null)

    LaunchedEffect(Unit) { SetupFirstLaunch.markSeen(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh, city) { items = withContext(Dispatchers.IO) { SetupChecks(context).items() } }

    SetupContent(items, city?.name, onFix = { launchFix(context, it) }, onPickCity = { picking = true }, onBack = onBack)
    if (picking) CityPickerDialog(
        resolve = { graph.lookupApi.resolveCity(it) },
        onPicked = { c -> picking = false; scope.launch { graph.prefs.setDefaultCity(c) } },
        onDismiss = { picking = false },
    )
}

/** Opens the system screen for [item]; falls back to the app's own details page when a phone has no such screen. */
private fun launchFix(context: Context, item: SetupItem) {
    val intent = item.fixIntent ?: return
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e2: ActivityNotFoundException) {
            Toast.makeText(context, "Open Settings > Apps > SeatCue", Toast.LENGTH_LONG).show()
        }
    }
}

/** Stateless checklist: battery first and loudest, then the rest in the order given; the brand card is text only. */
@Composable
fun SetupContent(items: List<SetupItem>, cityName: String?, onFix: (SetupItem) -> Unit, onPickCity: () -> Unit, onBack: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val battery = items.firstOrNull { it.id == "battery" }
    val brand = items.firstOrNull { it.id == "brand" }
    val rest = items.filter { it.id != "battery" && it.id != "brand" }
    SettingsScaffold("Setup", onBack) {
        Text("A few phone settings decide whether an alarm reaches you. Fix anything marked below.", color = t.muted, fontSize = 13.sp)
        if (battery != null) {
            SectionLabel("Most important")
            ItemCard(battery, cityName, prominent = true, onFix, onPickCity)
        }
        SectionLabel("Also needed")
        rest.forEach { ItemCard(it, cityName, prominent = false, onFix, onPickCity) }
        if (brand != null) {
            SectionLabel("Your phone")
            GlassSurface(Modifier.fillMaxWidth().testTag("setup-brand")) { Text(brand.label, Modifier.padding(16.dp), color = t.text, fontSize = 14.sp) }
        }
    }
}

@Composable
private fun ItemCard(item: SetupItem, cityName: String?, prominent: Boolean, onFix: (SetupItem) -> Unit, onPickCity: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val isCity = item.id == "city"
    val actionable = !item.ok && (item.fixIntent != null || isCity)
    GlassSurface(Modifier.fillMaxWidth().testTag("setup-${item.id}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (item.ok) "✓" else "!", Modifier.clip(CircleShape).background(if (item.ok) t.accent.copy(alpha = 0.2f) else t.warning.copy(alpha = 0.2f)).padding(horizontal = 9.dp, vertical = 3.dp),
                    color = if (item.ok) t.accent else t.warning, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                )
                Text(
                    if (isCity && item.ok && cityName != null) "Default city: $cityName" else item.label,
                    Modifier.weight(1f), color = t.text, fontSize = if (prominent) 17.sp else 15.sp, fontWeight = if (prominent) FontWeight.SemiBold else FontWeight.Normal,
                )
                if (isCity && item.ok) Text("Change ›", Modifier.testTag("fix-city").clickable(role = Role.Button, onClick = onPickCity).padding(8.dp), color = t.accent, fontSize = 13.sp)
                else if (actionable) Text(
                    if (isCity) "Choose ›" else "Fix ›",
                    Modifier.testTag("fix-${item.id}").clip(RoundedCornerShape(50)).border(1.dp, t.accent, RoundedCornerShape(50))
                        .clickable(role = Role.Button) { if (isCity) onPickCity() else onFix(item) }.padding(horizontal = 14.dp, vertical = 6.dp),
                    color = t.accent, fontSize = 13.sp,
                )
            }
            WHY[item.id]?.let { Text(it, color = t.muted, fontSize = if (prominent) 13.sp else 12.sp) }
        }
    }
}

/** Type a city; BookMyShow's own list decides whether it exists (and which spelling is the real one). */
@Composable
fun CityPickerDialog(resolve: suspend (String) -> City, onPicked: (City) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default city") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; error = null }, Modifier.testTag("city-input"), singleLine = true, label = { Text("City") })
                error?.let { Text(it, color = LocalSeatCueTokens.current.failure, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try { onPicked(resolve(name)) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { error = e.message ?: "Could not look that up"; busy = false }
                }
            }) { Text(if (busy) "Looking…" else "Use this city") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
