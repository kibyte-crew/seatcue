package app.seatcue.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.seatcue.R
import kotlin.math.roundToInt

/**
 * A brand mark for a screen format; [mono] marks are single-colour and get tinted, others draw as is.
 * [capTop] and [baseline] are the fractions of the drawable's height where its letters' cap line and baseline sit (see the table in [FormatLogos]).
 */
data class FormatLogo(@DrawableRes val res: Int, val brand: String, val mono: Boolean, val capTop: Float, val baseline: Float) {
    /** The two-line Dolby marks (name over a caption) need more height than the one-line brands to stay legible. */
    val stacked: Boolean get() = brand == "Dolby Cinema" || brand == "Dolby Vision"

    /** A coloured tile whose letters are too small to match the words without outgrowing the chip: kept at a fixed height and centred on the words' cap band. */
    val tile: Boolean get() = brand == "Barco"
}

/**
 * Cap line and baseline of each mark as fractions of its drawable height, read from the vector paths (viewport units / viewport height):
 *
 * | Logo | viewport H | capTop | baseline | Source |
 * |---|---|---|---|---|
 * | Dolby Cinema | 200 | 0.00 | 0.52 | top line "Dolby": letter paths y 0.4..104.9 (logo-only in chips, so centred; values describe the top line) |
 * | Dolby Vision | 200 | 0.00 | 0.52 | top line "Dolby": letter paths y 0.5..103.8 (logo-only in chips, so centred) |
 * | Dolby Atmos | 200 | 0.00 | 0.77 | "ATMOS" capitals: A, T, M, S paths y 0.1..153.8 (the "y" descender and symbol are ignored) |
 * | IMAX | 200 | 0.00 | 1.00 | letters I M A X: y 0.6..200.0 |
 * | 4DX | 200 | 0.19 | 0.82 | no baseline text in chips (logo-only): the "4" glyph y 37.3..163.9, i.e. the centre band |
 * | ScreenX | 200 | 0.05 | 0.95 | letters: flat-topped glyphs (R, E, N) y 9.6..190.6 |
 * | DTS:X | 231 px | 0.01 | 0.99 | PNG, measured from the bitmap: opaque rows 2..228 of 231 |
 * | Barco | 200 | 0.00 | 1.00 | a red tile whose "BARCO" letters (y 26.3..78.3) fill a quarter of its height; sized by the whole tile so it is never taller than the chip |
 * | generic film icon | 24 | 0.07 | 0.93 | symbol, not letters: sized 1.15 x the cap height and centred on the cap band (0.5 -+ 1 / 2.3) |
 */
object FormatLogos {
    @get:DrawableRes val GENERIC_ICON: Int get() = R.drawable.ic_fmt_generic

    private const val GENERIC_CAP_TOP = 0.0652f
    private const val GENERIC_BASELINE = 0.9348f

    /** Cap line of [format]'s mark as a fraction of its height (the generic icon's when it has no logo). */
    fun capTopOf(format: String): Float = forFormat(format)?.capTop ?: GENERIC_CAP_TOP

    /** Baseline of [format]'s mark as a fraction of its height (the generic icon's when it has no logo). */
    fun baselineOf(format: String): Float = forFormat(format)?.baseline ?: GENERIC_BASELINE

    /** Priority order: the first entry with a matching keyword wins ("DOLBY CINEMA ATMOS" is Dolby Cinema). */
    private val table: List<Pair<List<String>, FormatLogo>> = listOf(
        listOf("DOLBY CINEMA") to FormatLogo(R.drawable.fmt_dolby_cinema, "Dolby Cinema", true, 0.0f, 0.52f),
        listOf("DOLBY VISION") to FormatLogo(R.drawable.fmt_dolby_vision, "Dolby Vision", true, 0.0f, 0.52f),
        listOf("ATMOS") to FormatLogo(R.drawable.fmt_dolby_atmos, "Dolby Atmos", true, 0.0f, 0.769f),
        listOf("IMAX") to FormatLogo(R.drawable.fmt_imax, "IMAX", true, 0.0f, 1.0f),
        listOf("4DX") to FormatLogo(R.drawable.fmt_4dx, "4DX", true, 0.19f, 0.82f),
        listOf("SCREENX", "SCREEN X") to FormatLogo(R.drawable.fmt_screenx, "ScreenX", true, 0.048f, 0.953f),
        listOf("DTS:X", "DTS-X", "DTSX", "DTS X") to FormatLogo(R.drawable.fmt_dts_x, "DTS:X", true, 0.009f, 0.991f),
        listOf("BARCO") to FormatLogo(R.drawable.fmt_barco, "Barco", false, 0.18f, 0.82f),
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

/** Inter's capital height as a fraction of the font size; what the logos' letters are matched to. */
private const val CAP_HEIGHT_RATIO = 0.727f

/** Height of the capitals of text set at [fontSize], following the user's font scale. */
@Composable
fun capHeightOf(fontSize: TextUnit): Dp = with(LocalDensity.current) { (fontSize * CAP_HEIGHT_RATIO).toDp() }

/** The most a mark may hang below its baseline and still be baseline-aligned with words: a 39 dp chip has about this much room under its words' baseline at 1.5 x text. */
private val MAX_HANG = 14.dp

/**
 * The format's logo sized so its letters are [capHeight] tall (mono logos tinted with [tint]); the generic icon for unknown formats, 1.15 x [capHeight].
 * A tile mark (Barco) keeps [tileHeight] instead. [minHeight] and [maxHeight] bound the height (the cap wins over the floor).
 * In a Row it sits on the baseline of `Text(Modifier.alignByBaseline())` words, unless the mark hangs more than [MAX_HANG] below its baseline (the stacked
 * Dolby marks' caption at large text), or when [centered] is set: then it is centred, because aligned it would outgrow a chip.
 */
@Composable
fun RowScope.FormatMark(
    format: String, tint: Color, capHeight: Dp, modifier: Modifier = Modifier, tileHeight: Dp = 16.dp, minHeight: Dp = 0.dp, maxHeight: Dp = Dp.Infinity,
    centered: Boolean = false,
) {
    val baseline = FormatLogos.baselineOf(format)
    val height = formatMarkHeight(format, capHeight, tileHeight, minHeight, maxHeight)
    val aligned = if (centered || height * (1 - baseline) > MAX_HANG) modifier else modifier.alignBy { (it.measuredHeight * baseline).roundToInt() }
    FormatMarkAtHeight(format, tint, height, aligned)
}

/** The height [FormatMark] gives [format]'s logo: its letters [capHeight] tall (a tile mark keeps [tileHeight]), within [minHeight] and [maxHeight]. */
internal fun formatMarkHeight(format: String, capHeight: Dp, tileHeight: Dp, minHeight: Dp, maxHeight: Dp): Dp {
    val ideal = if (FormatLogos.forFormat(format)?.tile == true) tileHeight else maxOf(minHeight, capHeight / (FormatLogos.baselineOf(format) - FormatLogos.capTopOf(format)))
    return minOf(ideal, maxHeight)
}

/** The format's logo at a fixed [height]: for logo-only chips and badges, where there are no words to match. */
@Composable
fun FormatMarkAtHeight(format: String, tint: Color, height: Dp, modifier: Modifier = Modifier) {
    val logo = FormatLogos.forFormat(format)
    if (logo == null) {
        Icon(painterResource(FormatLogos.GENERIC_ICON), contentDescription = null, tint = tint, modifier = modifier.size(height).testTag("format-generic-icon"))
    } else {
        Image(
            painterResource(logo.res),
            contentDescription = logo.brand,
            modifier = modifier.height(height),
            contentScale = ContentScale.FillHeight,
            colorFilter = if (logo.mono) ColorFilter.tint(tint) else null,
        )
    }
}
