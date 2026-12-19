package app.seatcue.ui.kit.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import java.text.Normalizer

/**
 * One line landmark per city for the city picker: 24 dp viewport, stroke only (1.5, round caps and joins), so the icon takes
 * whatever tint the caller gives it. Path data is the drawing from the polish-3 Settings mock. Cities without a glyph get the pin.
 */
object CityGlyphs {
    val Charminar: ImageVector by lazy { glyph("Charminar", "M3 20.5h18M5 20.5V11.5h14v9M10 20.5v-4a2 2 0 0 1 4 0v4M5 11.5V6.5M19 11.5V6.5M9 11.5V8.5M15 11.5V8.5M3.8 6.5a1.2 1.2 0 0 1 2.4 0zM17.8 6.5a1.2 1.2 0 0 1 2.4 0zM7.8 8.5a1.2 1.2 0 0 1 2.4 0zM13.8 8.5a1.2 1.2 0 0 1 2.4 0zM5 5.3V4M19 5.3V4M9 7.3V6M15 7.3V6M9 11.5h6") }
    val GatewayOfIndia: ImageVector by lazy { glyph("GatewayOfIndia", "M3 20.5h18M5 20.5V10h14v10.5M9.5 20.5v-6a2.5 2.5 0 0 1 5 0v6M5 10l1.5-2h11L19 10M7 8V6M17 8V6M9.5 8a2.5 2.5 0 0 1 5 0M12 5.5V4") }
    val IndiaGate: ImageVector by lazy { glyph("IndiaGate", "M3 20.5h18M5.5 20.5V8h13v12.5M9.5 20.5v-7a2.5 2.5 0 0 1 5 0v7M4 8h16M7 5.5h10") }
    val VidhanaSoudha: ImageVector by lazy { glyph("VidhanaSoudha", "M2.5 20.5h19M4 20.5V14h16v6.5M8 14v6.5M12 14v6.5M16 14v6.5M6.5 14L12 10.5 17.5 14M9.5 10.5a2.5 3 0 0 1 5 0M12 7.5V5") }
    val ChennaiCentral: ImageVector by lazy { glyph("ChennaiCentral", "M2.5 20.5h19M3.5 20.5v-6H10M20.5 20.5v-6H14M10 20.5V8.5h4v12M10 8.5l2-3.5 2 3.5M13 11.5a1 1 0 1 1-2 0 1 1 0 0 1 2 0M11 20.5v-2.5a1 1 0 0 1 2 0v2.5M6 20.5v-3M18 20.5v-3") }
    val HowrahBridge: ImageVector by lazy { glyph("HowrahBridge", "M2 17.5h20M2.5 17.5L7 7.5h10l4.5 10M7 7.5v10M17 7.5v10M7 17.5l5-10 5 10M2.5 20.5h19") }
    val ShaniwarWada: ImageVector by lazy { glyph("ShaniwarWada", "M3 20.5h18M3.5 20.5V9h3v11.5M17.5 20.5V9h3v11.5M3.5 9V7.5M6.5 9V7.5M17.5 9V7.5M20.5 9V7.5M6.5 13h11M8 13v-1.5h1.5V13M11.25 13v-1.5h1.5V13M14.5 13v-1.5H16V13M10 20.5v-4.5a2 2 0 0 1 4 0v4.5") }
    val KochiLighthouse: ImageVector by lazy { glyph("KochiLighthouse", "M9.5 20.5h5M10 20.5L11 10h2l1 10.5M10.8 13.5h2.4M10.5 10V7.5h3V10M10 7.5l2-2.5 2 2.5M7.5 7.5h-2M18.5 7.5h-2M7.5 5.5L6 4.5M16.5 5.5L18 4.5") }}

private fun glyph(name: String, pathData: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        addPath(
            addPathNodes(pathData), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

private val Marks = Regex("\\p{Mn}+")

/** BookMyShow's names and slugs (Delhi is "Delhi-NCR" / "national-capital-region-ncr"), plus the old spelling of Bengaluru. */
private val byKey: Map<String, ImageVector> by lazy {
    mapOf(
        "hyderabad" to CityGlyphs.Charminar,
        "mumbai" to CityGlyphs.GatewayOfIndia,
        "delhi-ncr" to CityGlyphs.IndiaGate, "delhi" to CityGlyphs.IndiaGate, "national-capital-region-ncr" to CityGlyphs.IndiaGate,
        "bengaluru" to CityGlyphs.VidhanaSoudha, "bangalore" to CityGlyphs.VidhanaSoudha,
        "chennai" to CityGlyphs.ChennaiCentral,
        "kolkata" to CityGlyphs.HowrahBridge, "calcutta" to CityGlyphs.HowrahBridge,
        "pune" to CityGlyphs.ShaniwarWada,
        "kochi" to CityGlyphs.KochiLighthouse, "cochin" to CityGlyphs.KochiLighthouse,
    )
}

/** The landmark glyph for a city name or slug (case and accents ignored); the location pin when the city has none. */
fun cityGlyph(cityKey: String): ImageVector =
    byKey[Normalizer.normalize(cityKey.trim(), Normalizer.Form.NFD).replace(Marks, "").lowercase()] ?: SymbolIcons.LocationOn
