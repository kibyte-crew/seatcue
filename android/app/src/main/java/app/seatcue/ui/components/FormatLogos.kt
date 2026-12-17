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
        listOf("SCREENX") to FormatLogo(R.drawable.fmt_screenx, "ScreenX", true),
        listOf("DTS:X", "DTS-X", "DTSX", "DTS X") to FormatLogo(R.drawable.fmt_dts_x, "DTS:X", true),
        listOf("BARCO") to FormatLogo(R.drawable.fmt_barco, "Barco", false),
    )

    /** Case-insensitive keyword match; null when the format has no logo (show [GENERIC_ICON]). */
    fun forFormat(format: String): FormatLogo? {
        val f = format.uppercase().replace(Regex("[\\s\\u00A0]+"), " ").trim()
        return table.firstOrNull { (keys, _) -> keys.any { f.contains(it) } }?.second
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
