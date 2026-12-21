package app.seatcue.ui.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import app.seatcue.BuildConfig
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.seatcue.AppGraph
import app.seatcue.core.bms.City
import app.seatcue.data.Prefs
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.city.CityPickerSheet
import app.seatcue.ui.city.rememberCityList
import app.seatcue.ui.kit.BottomFadeBox
import app.seatcue.ui.kit.PrimaryCta
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.kit.ValueRow
import app.seatcue.ui.kit.topFadeEdge
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val WHY = mapOf(
    "battery" to "Lets SeatCue restart within seconds if the phone kills it, and keep checking through deep sleep. Without it alerts can be missed.",
    "notifications" to "Seat and show updates arrive as notifications.",
    "fullScreen" to "So the alarm can take over the screen when seats open.",
    "exactAlarms" to "Wakes the watcher on time while the phone is idle.",
)

/** Reads the checklist again every time the screen is resumed (back from a system settings screen), off the main thread. */
@Composable
fun SetupScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<SetupItem>>(emptyList()) }
    val city by graph.prefs.defaultCity.collectAsState(Prefs.FALLBACK_CITY)
    val cityList = rememberCityList(graph)
    val cities by cityList.state.collectAsState()

    LaunchedEffect(Unit) { SetupFirstLaunch.markSeen(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh, city) { items = withContext(Dispatchers.IO) { SetupChecks(context).items() } }

    SetupContent(items, city, cities, cityList::load, { c -> scope.launch { graph.prefs.setDefaultCity(c) } }, onFix = { launchFix(context, it) }, onDone = onBack)
}

/** Opens the system screen for [item]; falls back (the battery-optimisation list for the brand tip, then the app's own details page) when a phone has no such screen. */
private fun launchFix(context: Context, item: SetupItem) {
    val first = item.fixIntent ?: return
    val fallbacks = buildList {
        if (item.id == "brand") add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }
    for (intent in listOf(first) + fallbacks) {
        try {
            context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {   // a maker screen that is not exported on this version
        }
    }
    Toast.makeText(context, "Open Settings > Apps > SeatCue", Toast.LENGTH_LONG).show()
}

/** The dialog's action for a row that is not OK. */
private fun fixLabel(item: SetupItem) = when (item.id) {
    "notifications" -> "Open notification settings"
    "fullScreen" -> "Open lock screen settings"
    "battery" -> "Open battery settings"
    "exactAlarms" -> "Open alarm settings"
    else -> "Fix"
}

/** What a checklist row says on its left, as the mock words it. */
private fun rowLabel(item: SetupItem) = when (item.id) {
    "notifications" -> "Notifications"
    "fullScreen" -> "Alarm over lock screen"
    "battery" -> "Battery: Unrestricted"
    "exactAlarms" -> "Exact alarms"
    "brand" -> "${item.label.substringBefore(':')}: never sleeping apps"
    else -> "Your city"
}

/** What a row's value says and whether it asks for action (amber): "On ✓" and the city are accent, "Fix ›" and "Show me ›" are amber. */
internal data class SetupValue(val text: String, val amber: Boolean)

internal fun setupValue(item: SetupItem, city: City) = when {
    item.id == "city" -> SetupValue(city.name, false)
    item.id == "brand" -> SetupValue("Show me ›", true)
    item.ok -> SetupValue("On ✓", false)
    else -> SetupValue("Fix ›", true)
}

/**
 * Stateless first-run checklist (mock screen 8): one row per item, label left and status right ("On ✓" in the accent colour, "Fix ›" /
 * "Show me ›" in amber when something needs doing). Tapping a row explains it in a dialog (the card itself stays short); the city row opens
 * the city sheet. [onDone] is the full-width "Done" button.
 */
@Composable
fun SetupContent(
    items: List<SetupItem>, city: City, cities: CityListState, onLoadCities: () -> Unit, onPickCity: (City) -> Unit,
    onFix: (SetupItem) -> Unit, onDone: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    var explaining by remember { mutableStateOf<SetupItem?>(null) }
    var picking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                "Keep watching\nin the background", color = t.text, fontFamily = t.titleFamily, fontSize = 29.sp, lineHeight = 37.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
                modifier = Modifier.testTag("setup-title").padding(start = SidePad, end = SidePad, top = 27.5.dp),
            )
            Text(
                "Once per phone. Skipping any of these can miss an alert.", color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp,
                modifier = Modifier.padding(start = SidePad, end = SidePad, top = 3.dp, bottom = 12.dp),
            )
            val scroll = rememberScrollState()
            BottomFadeBox(24.dp, Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().topFadeEdge(16.dp) { scroll.value > 0 }.verticalScroll(scroll)) {
                    items.forEach { item ->
                        val isCity = item.id == "city"
                        val value = setupValue(item, city)
                        // A row with something to do splits in two targets: the value acts in one tap, the label explains. The brand tip has nothing
                        // to launch, so its value shows the tip.
                        val acts = !isCity && value.amber
                        ValueRow(
                            rowLabel(item), value.text, if (value.amber) t.warning else t.accent,
                            onClick = { if (isCity) { onLoadCities(); picking = true } else explaining = item },
                            modifier = Modifier.testTag("setup-${item.id}"),
                            onValueClick = if (acts) { { if (item.ok || item.fixIntent == null) explaining = item else onFix(item) } } else null,
                            valueAction = if (item.id == "brand") "Show ${rowLabel(item)} tip" else "Fix ${rowLabel(item).substringBefore(':').lowercase()} setting",
                            bodyAction = "Why this matters", tag = "setup-${item.id}",
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            Box(Modifier.navigationBarsPadding().padding(start = SidePad, end = SidePad, bottom = SidePad, top = 8.dp).testTag("setup-done")) {
                PrimaryCta("Done", true, onDone)
            }
        }
        explaining?.let { shown ->
            // The row's current state, not the one at the tap: a fix may have landed meanwhile.
            val item = items.firstOrNull { it.id == shown.id } ?: shown
            val canFix = !item.ok && item.id != "brand"
            // The brand tip's primary opens the maker's own battery page (not the battery-optimisation request, which does nothing once it is granted).
            val primary = when {
                item.id == "brand" -> item.takeIf { it.fixIntent != null }?.let { "Open battery settings" to it }
                canFix -> fixLabel(item) to item
                else -> null
            }
            SetupExplainDialog(
                title = rowLabel(item),
                reason = if (item.id == "brand") brandReason(item) else WHY[item.id].orEmpty(),
                steps = if (item.id == "brand") brandSteps(item) else emptyList(),
                primaryLabel = primary?.first, primaryTag = "fix-${item.id}",
                onPrimary = { primary?.let { explaining = null; onFix(it.second) } },
                onClose = { explaining = null },
                modifier = if (BuildConfig.DEBUG) Modifier.semantics { testTagsAsResourceId = true } else Modifier,   // so on-device flows can find the dialog's tags
            )
        }
        if (picking) CityPickerSheet(
            current = city, state = cities, onRetry = onLoadCities, onPick = { picking = false; onPickCity(it) }, onDismiss = { picking = false },
        )
    }
}
