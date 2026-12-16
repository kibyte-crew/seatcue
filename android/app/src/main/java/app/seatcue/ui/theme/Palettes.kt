package app.seatcue.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.seatcue.data.ThemeId
import app.seatcue.data.TitleFont
import com.materialkolor.dynamicColorScheme

/**
 * Colour tokens per theme. Palette 0 of Borealis and Frost is design spec 5.4.1 verbatim (a few of its secondary text colours sit
 * just under 4.5:1, e.g. Frost light muted at 4.27, and are kept as specified); every other palette or seed passes through
 * [Contrast.ensure] so all text reads at 4.5:1 or better.
 */
object Palettes {
    private val Warning = Color(0xFFF5C38B)
    private val Failure = Color(0xFFFF9A9A)

    /** Borealis accent pairs from the appearance.html swatches: index 0 is the default mint/lilac. */
    private val borealisSwatches = listOf(
        Color(0xFF9FE3CF) to Color(0xFFB9A8F5), Color(0xFFA7C7E7) to Color(0xFFC3B1E1), Color(0xFFE8C39E) to Color(0xFFD7A9C0),
        Color(0xFFB5D99C) to Color(0xFF8EC5C2), Color(0xFFF2B8A2) to Color(0xFFB8A2F2),
    )

    /** Frost backdrop blobs (light mode colours) from the appearance.html swatches; dark mode darkens them. */
    private val frostSwatches = listOf(
        listOf(0xFFB4C8E4, 0xFFE8DAC6, 0xFFCDE1D7), listOf(0xFFE6D3E8, 0xFFD3DFE8, 0xFFDCD0E6), listOf(0xFFF0DCC8, 0xFFE8C9C9, 0xFFF0D6C8),
        listOf(0xFFCFE3D4, 0xFFD8D3EA, 0xFFCBDEDE), listOf(0xFFD9D9D9, 0xFFBFC6CF, 0xFFCED2D8),
    ).map { row -> row.map { Color(it.toInt()) } }

    private val frostPositions = listOf(Triple(0.2f, 0.25f, 0.7f), Triple(0.85f, 0.55f, 0.7f), Triple(0.4f, 0.9f, 0.6f))

    fun tokens(theme: ThemeId, dark: Boolean, paletteIndex: Int, seed: Int?, wallpaperScheme: ColorScheme?): SeatCueTokens {
        val index = paletteIndex.coerceIn(0, 4)
        return when (theme) {
            ThemeId.BOREALIS -> borealis(dark, index, seed)
            ThemeId.FROST -> frost(dark, index, seed)
            ThemeId.MATERIAL_YOU -> materialYou(dark, index, seed, wallpaperScheme)
        }
    }

    private fun scheme(seed: Color, dark: Boolean) = dynamicColorScheme(seed, dark, false)

    private fun brush(stops: List<Color>): Brush = if (stops.size == 1) SolidColor(stops[0]) else Brush.horizontalGradient(stops)

    private fun borealis(dark: Boolean, index: Int, seed: Int?): SeatCueTokens {
        val verbatim = index == 0 && seed == null
        val bg = if (dark) Color(0xFF0A0F0E) else Color(0xFFF2F5F3)
        val text = if (dark) Color(0xFFE6EEEB) else Color(0xFF0F1F1A)
        val muted = if (dark) Color(0xFF8FA39D) else Color(0xFF5E716B)
        val a1: Color
        val a2: Color
        when {
            verbatim && dark -> { a1 = Color(0xFF9FE3CF); a2 = Color(0xFFB9A8F5) }
            verbatim -> { a1 = Color(0xFF2F7D6B); a2 = Color(0xFF6B5BA8) }
            else -> {
                val (s1, s2) = if (seed != null) scheme(Color(seed), dark).let { it.primary to it.tertiary } else borealisSwatches[index]
                // Dark: pastel stops under dark ink. Light: stops deep enough for white text on them and for use as text on the paper.
                a1 = if (dark) s1 else Contrast.ensure(Contrast.ensure(s1, Color.White), bg)
                a2 = if (dark) s2 else Contrast.ensure(s2, Color.White)
            }
        }
        val accent = if (verbatim) a1 else Contrast.ensure(a1, bg)
        val stops = listOf(a1, a2)
        val onPrimary = stops.fold(if (dark) Color(0xFF08120F) else Color.White) { c, s -> Contrast.ensure(c, s) }
        val card = if (dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.7f)
        val pillBg = accent.copy(alpha = 0.10f)
        val glow1 = if (verbatim) Color(0xFF5EEAD4) else a1
        val glow2 = if (verbatim) Color(0xFFA78BFA) else a2
        return SeatCueTokens(
            bg = bg, text = guard(text, bg, card), muted = if (verbatim) muted else Contrast.ensure(muted, bg), accent = accent,
            primaryBrush = brush(stops), primaryStops = stops, onPrimary = onPrimary,
            card = card, cardBlur = 0.dp, hairline = accent.copy(alpha = if (dark) 0.14f else 0.16f),
            pillSecondaryBg = pillBg,
            pillSecondaryText = if (verbatim) accent else Contrast.ensure(accent, pillBg.compositeOver(bg)),
            glow = listOf(
                GlowBlob(glow1.copy(alpha = if (dark) 0.20f else 0.25f), 0.15f, 0.0f, 0.9f),
                GlowBlob(glow2.copy(alpha = if (dark) 0.16f else 0.20f), 0.95f, 0.05f, 0.8f),
            ),
            grainAlpha = if (dark) 0.10f else 0.06f, cornerCard = 22.dp,
            warning = Contrast.ensure(Warning, bg), failure = Contrast.ensure(Failure, bg),
            titleFamily = Fonts.title(ThemeId.BOREALIS, TitleFont.SANS), isDark = dark,
        )
    }

    private fun frost(dark: Boolean, index: Int, seed: Int?): SeatCueTokens {
        val bg = if (dark) Color(0xFF0E1013) else Color(0xFFEDEFF2)
        val text = if (dark) Color(0xFFF2F4F7) else Color(0xFF0F1115)
        val muted = if (dark) Color(0xFF9AA1AC) else Color(0xFF6B717B)
        val verbatim = index == 0 && seed == null
        val accent = if (dark) Color.White else Color(0xFF0F1115)
        val card = if (dark) Color(0xFF1E2026).copy(alpha = 0.42f) else Color.White.copy(alpha = 0.48f)
        val pillBg = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
        val pillText = if (dark) Color(0xFFE8ECF1) else Color(0xFF2A2D33)
        val primaryFill = if (dark) Color.White.copy(alpha = 0.16f) else Color(0xFF0F1115)
        val backdrop = if (seed != null) scheme(Color(seed), false).let { listOf(it.primaryContainer, it.secondaryContainer, it.tertiaryContainer) }
        else frostSwatches[index]
        val blobs = when {
            verbatim && dark -> listOf(Color(0xFF5A7396).copy(alpha = 0.55f), Color(0xFF968269).copy(alpha = 0.45f), Color(0xFF50646E).copy(alpha = 0.50f))
            dark -> backdrop.map { lerp(it, Color.Black, 0.5f).copy(alpha = 0.5f) }
            else -> backdrop.map { it.copy(alpha = 0.9f) }
        }
        return SeatCueTokens(
            bg = bg, text = guard(text, bg, card), muted = if (verbatim) muted else Contrast.ensure(muted, bg), accent = accent,
            primaryBrush = SolidColor(primaryFill), primaryStops = listOf(primaryFill.compositeOver(bg)), onPrimary = Color.White,
            card = card, cardBlur = 24.dp, hairline = if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.8f),
            pillSecondaryBg = pillBg, pillSecondaryText = pillText,
            glow = blobs.mapIndexed { i, c -> frostPositions[i].let { GlowBlob(c, it.first, it.second, it.third) } },
            grainAlpha = 0f, cornerCard = 26.dp,
            warning = Contrast.ensure(Warning, bg), failure = Contrast.ensure(Failure, bg),
            titleFamily = Fonts.title(ThemeId.FROST, TitleFont.SANS), isDark = dark,
        )
    }

    /** Material You: the wallpaper scheme when there is one, else the seed (the Borealis swatch accents stand in for palettes 1-4). */
    private fun materialYou(dark: Boolean, index: Int, seed: Int?, wallpaper: ColorScheme?): SeatCueTokens {
        val s = when {
            seed != null -> scheme(Color(seed), dark)
            wallpaper != null && index == 0 -> wallpaper
            else -> scheme(if (index == 0) Color(0xFF2F7D6B) else borealisSwatches[index].first, dark)
        }
        val bg = s.background
        val card = s.surfaceContainerHigh
        val pillBg = s.secondaryContainer
        val primary = s.primary
        return SeatCueTokens(
            bg = bg, text = guard(s.onBackground, bg, card), muted = Contrast.ensure(s.onSurfaceVariant, card),
            accent = Contrast.ensure(primary, bg),
            primaryBrush = SolidColor(primary), primaryStops = listOf(primary), onPrimary = Contrast.ensure(s.onPrimary, primary),
            card = card, cardBlur = 0.dp, hairline = s.outlineVariant,
            pillSecondaryBg = pillBg, pillSecondaryText = Contrast.ensure(s.onSecondaryContainer, pillBg),
            glow = emptyList(), grainAlpha = 0f, cornerCard = 22.dp,
            warning = Contrast.ensure(Warning, bg), failure = Contrast.ensure(Failure, bg),
            titleFamily = Fonts.title(ThemeId.MATERIAL_YOU, TitleFont.SANS), isDark = dark,
        )
    }

    /** [text] readable on both the page and the card drawn over it. */
    private fun guard(text: Color, bg: Color, card: Color): Color =
        Contrast.ensure(Contrast.ensure(text, bg), card.compositeOver(bg))
}
