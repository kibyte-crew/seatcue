package app.seatcue.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seatcue.R

/** A brand mark for a screen format; [mono] marks are single-colour and get tinted, others draw as is. */
data class FormatLogo(@DrawableRes val res: Int, val brand: String, val mono: Boolean)

object FormatLogos {
    @get:DrawableRes val GENERIC_ICON: Int get() = R.drawable.ic_fmt_generic

    /** Priority order: the first entry with a matching keyword wins ("DOLBY CINEMA ATMOS" is Dolby Cinema). */
    private val table: List<Pair<List<String>, FormatLogo>> = listOf(
        listOf("DOLBY CINEMA") to FormatLogo(R.drawable.fmt_dolby_cinema, "Dolby Cinema", true),
        listOf("DOLBY VISION") to FormatLogo(R.drawable.fmt_dolby_vision, "Dolby Vision", true),
        listOf("ATMOS") to FormatLogo(R.drawable.fmt_dolby_atmos, "Dolby Atmos", true),
        listOf("IMAX") to FormatLogo(R.drawable.fmt_imax, "IMAX", true),
        listOf("4DX") to FormatLogo(R.drawable.fmt_4dx, "4DX", true),
        listOf("SCREENX", "SCREEN X") to FormatLogo(R.drawable.fmt_screenx, "ScreenX", true),
        listOf("DTS:X", "DTS-X", "DTSX", "DTS X") to FormatLogo(R.drawable.fmt_dts_x, "DTS:X", true),
        listOf("BARCO") to FormatLogo(R.drawable.fmt_barco, "Barco", false),
    )

    /** Every keyword of the table; the core's `FORMAT_KEYWORDS` is kept equal to it (a test), so a screen named like a format is never stripped from the format. */
    internal val keywords: List<String> get() = table.flatMap { it.first }

    /** Special forms that win over the general casing rule (connectors in lower case). */
    private val titleCase = mapOf(
        "DOLBY" to "Dolby", "CINEMA" to "Cinema", "ATMOS" to "Atmos", "VISION" to "Vision", "LASER" to "Laser", "SCREENX" to "ScreenX", "BARCO" to "Barco",
        "BY" to "by", "WITH" to "with", "AND" to "and",
    )

    /** Acronyms and brands BookMyShow sends in capitals that stay in capitals. */
    private val keepCaps = setOf("IMAX", "4DX", "RGB", "LED", "HDR", "PCX", "PXL", "ICE", "QSC", "VIP", "VVIP", "DTS", "XE", "EPIQ", "BIGPIX", "MX4D")

    private val capsWord = Regex("[A-Z]{3,}")
    private val capsHyphenated = Regex("[A-Z]+(-[A-Z]+)+")

    private fun title(w: String) = w.lowercase().replaceFirstChar { it.uppercase() }

    private fun displayWord(w: String): String {
        titleCase[w.uppercase()]?.let { return it }
        return when {
            w in keepCaps -> w
            capsWord.matches(w) -> title(w)
            capsHyphenated.matches(w) -> w.split("-").joinToString("-") { if (it in keepCaps) it else title(it) }
            else -> w   // digits, symbols or mixed case stay as sent
        }
    }

    /** Display text for a raw BMS format ("DOLBY CINEMA" -> "Dolby Cinema", "AIR COOLED" -> "Air Cooled"). Display only: matching and the saved alert keep the raw string. */
    fun displayName(format: String): String = format.trim().replace(spacedScreenX, "ScreenX").split(Regex("[\\s\\u00A0]+")).joinToString(" ", transform = ::displayWord)

    private val spacedScreenX = Regex("(?<![\\p{L}\\d])SCREEN[\\s\\u00A0]+X(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)

    private val connectors = setOf("by", "with", "and", "+", "&", "-", "/")

    /**
     * Chip text next to the format's logo: the display name without the words of the shown logo's brand (and their plurals), and without connectors
     * left dangling at either end ("HDR BY BARCO" with the Barco logo -> "HDR"); empty when nothing is left. Unknown formats keep their full text.
     */
    fun chipText(format: String): String {
        val brandWords = forFormat(format)?.brand?.lowercase()?.split(" ")?.toSet() ?: return displayName(format)
        val words = displayName(format).split(" ").filter { w -> w.lowercase().let { it !in brandWords && !(it.endsWith("s") && it.dropLast(1) in brandWords) } }
        return words.dropWhile { it.lowercase() in connectors }.dropLastWhile { it.lowercase() in connectors }.joinToString(" ")
    }

    /** Case-insensitive keyword match; null when the format has no logo (show [GENERIC_ICON]). */
    fun forFormat(format: String): FormatLogo? {
        val f = format.uppercase().replace(Regex("[\\s\\u00A0]+"), " ").trim()
        return table.firstOrNull { (keys, _) -> keys.any { app.seatcue.core.bms.containsFormatKeyword(f, it) } }?.second
    }
}

/** The format's logo at [height] (mono logos tinted with [tint]), or the generic icon for unknown formats. */
@Composable
fun FormatMark(format: String, tint: Color, height: Dp = 14.dp) {
    val logo = FormatLogos.forFormat(format)
    if (logo == null) {
        Icon(painterResource(FormatLogos.GENERIC_ICON), contentDescription = null, tint = tint, modifier = Modifier.size(height))
    } else {
        Image(
            painterResource(logo.res),
            contentDescription = logo.brand,
            modifier = Modifier.height(height),
            contentScale = ContentScale.FillHeight,
            colorFilter = if (logo.mono) ColorFilter.tint(tint) else null,
        )
    }
}
