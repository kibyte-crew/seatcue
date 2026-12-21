package app.seatcue.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.seatcue.alert.openBooking
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import android.widget.Toast
import android.os.Build
import android.content.ClipboardManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.R
import app.seatcue.core.bms.City
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.city.CityPickerSheet
import app.seatcue.ui.kit.HairlineCard
import app.seatcue.ui.kit.ValueRow
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens

/** One row of the Settings list; rows with the same [group] share a card. */
data class SettingsSection(val title: String, val subtitle: String, val group: Int = 0, val icon: ImageVector? = null, val onClick: () -> Unit)

/**
 * Settings: the city row (current city, opens the city sheet) in its own card, then the sections in hairline cards.
 */
@Composable
fun SettingsScreen(
    sections: List<SettingsSection>, city: City, cities: CityListState, onLoadCities: () -> Unit, onPickCity: (City) -> Unit, onBack: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    var picking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        SettingsScaffold("Settings", onBack, backLabel = "‹ My Alerts") {
            ValueRow(
                "City", city.name, onClick = { onLoadCities(); picking = true }, modifier = Modifier.testTag("settings-City"),
                leadingIcon = SymbolIcons.LocationOn, chevron = true,
            )
            sections.groupBy { it.group }.toSortedMap().values.forEach { group ->
                HairlineCard {
                    group.forEachIndexed { i, s ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
                        SettingRow(s.title, s.subtitle, Modifier.testTag("settings-${s.title}").clickable(role = Role.Button, onClick = s.onClick), leadingIcon = s.icon, iconTag = "settings-icon-${s.title}") {
                            Text("\u203A", color = Contrast.ensure(t.muted, t.bg), fontSize = 22.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.7.dp))
            }
        }
        if (picking) CityPickerSheet(
            current = city, state = cities, onRetry = onLoadCities, onPick = { picking = false; onPickCity(it) }, onDismiss = { picking = false },
        )
    }
}

private val LICENCES = listOf(
    "Jetpack Compose, AndroidX, Kotlin, kotlinx.serialization and coroutines: Apache-2.0",
    "OkHttp and Coil: Apache-2.0",
    "Haze (chrisbanes): Apache-2.0",
    "MaterialKolor (palette maths): MIT",
    "Manrope, Inter and Instrument Serif fonts: SIL Open Font Licence 1.1",
    "Generic format icon: Material Symbols \"theaters\" (Apache-2.0)",
    "Armchair in the app icon: Lucide Extended \"armchair-filled\" by Applifted (https://github.com/applifted/lucide-extended): ISC licence, full notice below",
)

/** Format logos from Wikimedia Commons (source file page + licence per logo). */
private val LOGO_CREDITS = listOf(
    "IMAX: https://commons.wikimedia.org/wiki/File:IMAX.svg (public domain, text logo)",
    "Dolby Cinema: https://commons.wikimedia.org/wiki/File:Dolby_Cinema_2021_logo.svg (public domain)",
    "Dolby Atmos: https://commons.wikimedia.org/wiki/File:Dolby_Atmos_(logo).svg (public domain)",
    "Dolby Vision: https://commons.wikimedia.org/wiki/File:Dolby_Vision_2021_logo.svg (public domain)",
    "4DX: https://commons.wikimedia.org/wiki/File:4DX_2019_logo.svg (public domain)",
    "ScreenX: https://commons.wikimedia.org/wiki/File:SCREENX_Logo_(2024).svg (public domain)",
    "Barco: https://commons.wikimedia.org/wiki/File:Barco_logo.svg (public domain)",
    "DTS:X: by CinemaLover24680, https://commons.wikimedia.org/wiki/File:DTS_X_B%26W.png, licensed CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/). Modified: background made transparent.",
    "All logos are trademarks of their respective owners, shown only to identify screen formats, and removed on request.",
)

private class AboutLink(val label: String, val url: String, val icon: ImageVector)

private val ABOUT_LINKS = listOf(
    AboutLink("Website", "https://kibyte-crew.github.io/seatcue/", SymbolIcons.Language),
    AboutLink("Source code (GitHub)", "https://github.com/kibyte-crew/seatcue", SymbolIcons.Code),
    AboutLink("Privacy", "https://kibyte-crew.github.io/seatcue/privacy", SymbolIcons.PrivacyTip),
    AboutLink("Report a problem", "https://github.com/kibyte-crew/seatcue/issues/new", SymbolIcons.BugReport),
)

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("SeatCue version", text))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Version copied", Toast.LENGTH_SHORT).show()   // Android 13+ shows its own confirmation
}

@Composable
fun AboutScreen(
    openLink: (String) -> Unit = LocalContext.current.let { c -> { url -> openBooking(c, url) } },
    copyVersion: (String) -> Unit = LocalContext.current.let { c -> { text -> copyToClipboard(c, text) } },
    onBack: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    val appIcon = remember {
        runCatching {
            val pm = context.packageManager
            // The icon the user chose is the enabled launcher alias; the application icon is the manifest's default (Teal).
            val chosen = runCatching { AppIcons.enabledAlias(context)?.let { pm.getActivityIcon(ComponentName(context, it)) } }.getOrNull()
            (chosen ?: pm.getApplicationIcon(context.applicationInfo)).toBitmap(144, 144).asImageBitmap()
        }.getOrNull()
    }
    val licenceText = remember { reflowLicence(context.resources.openRawResource(R.raw.lucide_extended_licence).bufferedReader().use { it.readText().trim() }) }
    SettingsScaffold("About & licences", onBack) {
        SettingsCard {
            Row(Modifier.fillMaxWidth().testTag("about-header"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (appIcon != null) Image(appIcon, contentDescription = null, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).testTag("about-app-icon"))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("SeatCue", Modifier.testTag("about-app-name"), color = t.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Version $version", Modifier.testTag("about-header-version"), color = t.muted, fontSize = 13.sp)
                }
            }
            Text("Watches BookMyShow for seats that open up and rings an alarm. Not affiliated with BookMyShow.", Modifier.testTag("about-description"), color = t.muted, fontSize = 13.sp)
        }
        GroupCard {
            row {
                Row(
                    Modifier.fillMaxWidth().testTag("about-version").heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Copy version") { copyVersion("SeatCue $version") }.padding(horizontal = 15.8.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Version", color = t.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text(version, Modifier.testTag("about-version-value"), color = t.muted, fontSize = 15.sp)
                    Icon(SymbolIcons.ContentCopy, contentDescription = "Copy version", tint = t.muted, modifier = Modifier.size(18.dp).testTag("about-version-copy"))
                }
            }
        }
        GroupCard {
            ABOUT_LINKS.forEach { link ->
                row {
                    SettingRow(
                        link.label, null, Modifier.testTag("about-link-${link.label}").clickable(role = Role.Button) { openLink(link.url) },
                        leadingIcon = link.icon, iconTag = "about-link-icon-${link.label}",
                        trailing = { Icon(SymbolIcons.OpenInNew, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }
        SectionLabel("Open-source libraries")
        SettingsCard { LICENCES.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
        SectionLabel("Lucide Extended licence (ISC, with Lucide MIT section)")
        SettingsCard { Text(licenceText, color = t.muted, fontSize = 12.sp) }
        SectionLabel("Format logos")
        SettingsCard { LOGO_CREDITS.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
    }
}
