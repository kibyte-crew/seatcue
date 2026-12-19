package app.seatcue.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    val licenceText = remember { context.resources.openRawResource(R.raw.lucide_extended_licence).bufferedReader().use { it.readText().trim() } }
    SettingsScaffold("About & licences", onBack) {
        SettingsCard {
            Text("SeatCue $version", color = t.text, fontSize = 16.sp)
            Text("Watches BookMyShow for seats that open up and rings an alarm. Not affiliated with BookMyShow.", color = t.muted, fontSize = 13.sp)
        }
        SectionLabel("Open-source libraries")
        SettingsCard { LICENCES.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
        SectionLabel("Lucide Extended licence (ISC, with Lucide MIT section)")
        SettingsCard { Text(licenceText, color = t.muted, fontSize = 12.sp) }
        SectionLabel("Format logos")
        SettingsCard { LOGO_CREDITS.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
    }
}
