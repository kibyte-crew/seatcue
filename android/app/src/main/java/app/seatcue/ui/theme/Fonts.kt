package app.seatcue.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.seatcue.R
import app.seatcue.data.ThemeId
import app.seatcue.data.TitleFont

/** Bundled OFL fonts (licences in assets/licenses). Manrope and Inter are variable fonts, one file per family. */
object Fonts {
    private fun weight(res: Int, w: Int) = Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

    val Manrope = FontFamily(weight(R.font.manrope, 500), weight(R.font.manrope, 700), weight(R.font.manrope, 800))
    val Inter = FontFamily(weight(R.font.inter, 400), weight(R.font.inter, 600), weight(R.font.inter, 700))
    val InstrumentSerif = FontFamily(Font(R.font.instrument_serif, FontWeight.Normal))

    /** Frost uses the platform sans (no bundled SF); Material You its system default. */
    fun title(theme: ThemeId, choice: TitleFont): FontFamily = when {
        choice == TitleFont.SERIF -> InstrumentSerif
        theme == ThemeId.BOREALIS -> Manrope
        else -> FontFamily.SansSerif
    }

    fun body(theme: ThemeId): FontFamily = if (theme == ThemeId.FROST) FontFamily.SansSerif else Inter
}
