package app.seatcue.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.GlassSurface
import app.seatcue.ui.theme.LocalSeatCueTokens

/** One row of the Settings list. */
data class SettingsSection(val title: String, val subtitle: String, val onClick: () -> Unit)

@Composable
fun SettingsScreen(sections: List<SettingsSection>, onBack: () -> Unit) {
    val t = LocalSeatCueTokens.current
    SettingsScaffold("Settings", onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sections.forEach { s ->
                GlassSurface(Modifier.fillMaxWidth().testTag("settings-${s.title}")) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = s.onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = t.text, fontSize = 16.sp)
                            Text(s.subtitle, color = t.muted, fontSize = 12.sp)
                        }
                        Text("›", color = t.muted, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

private val LICENCES = listOf(
    "Jetpack Compose, AndroidX, Kotlin, kotlinx.serialization and coroutines: Apache-2.0",
    "OkHttp and Coil: Apache-2.0",
    "Haze (chrisbanes): Apache-2.0",
    "MaterialKolor (palette maths): MIT",
    "Manrope, Inter and Instrument Serif fonts: SIL Open Font Licence 1.1",
    "Generic format icon: Material Symbols \"theaters\" (Apache-2.0)",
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
    SettingsScaffold("About & licences", onBack) {
        SettingsCard {
            Text("SeatCue $version", color = t.text, fontSize = 16.sp)
            Text("Watches BookMyShow for seats that open up and rings an alarm. Not affiliated with BookMyShow.", color = t.muted, fontSize = 13.sp)
        }
        SectionLabel("Open-source libraries")
        SettingsCard { LICENCES.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
        SectionLabel("Format logos")
        SettingsCard { LOGO_CREDITS.forEach { Text(it, color = t.muted, fontSize = 13.sp) } }
    }
}
