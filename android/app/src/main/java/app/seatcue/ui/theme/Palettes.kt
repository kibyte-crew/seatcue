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
import app.seatcue.ui.components.glassStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.toHct

/**
 * True when [c] has so little colour that a scheme built from it is grey. Measured as HCT chroma < 12: Material's own tonal
 * palettes use chroma 4 to 8 for the neutral and neutral-variant families (the greys of a scheme) and 36 or more for the
 * accent families, and the primary of a scheme from a grey wallpaper (for example #9AA0A6) sits near 4, while the primary of any
 * coloured wallpaper has chroma 20 or more. 12 splits the two with room on both sides. HCT, not HSV saturation, because
 * saturation reads a dark or pale tint as colourful.
 */
internal fun isNearGrey(c: Color): Boolean =
    c.toHct().chroma < 12.0

/**
 * Colour tokens per theme. Palette 0 of Borealis and Frost is design spec 5.4.1 for every non-text token (backgrounds, cards,
 * hairlines, glow, gradient stops, pill backgrounds). Every text-bearing token (text, muted, accent, pill text, onPrimary,
 * warning, failure) takes the minimal tone shift via [Contrast.ensure] so it reads at 4.5:1 or better on both the background and
 * the card surface, for every palette and seed (the spec's Frost light muted, for one, is 4.27:1 and moves slightly).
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

    /** Frost's shapes hold their full colour out to this fraction of their radius, then fade over a short rim: discs with a soft edge, so the blur has an edge to frost. */
    private const val FrostCore = 0.93f

    /**
     * Frost's backdrop shapes (x, y, radius as fractions of the screen), laid out as in the approved glass mock: discs about 60 % of the
     * screen wide that do not overlap, each with a feathered rim, never a hard edge. The fourth repeats the first colour.
     */
    private val frostPositions = listOf(Triple(0.85f, 0.24f, 0.35f), Triple(0.09f, 0.65f, 0.29f), Triple(0.90f, 0.70f, 0.36f), Triple(0.36f, 0.86f, 0.26f))

    fun tokens(theme: ThemeId, dark: Boolean, paletteIndex: Int, seed: Int?, wallpaperScheme: ColorScheme?): SeatCueTokens {
        val index = paletteIndex.coerceIn(0, 4)
        return when (theme) {
            ThemeId.BOREALIS -> borealis(dark, index, seed)
            ThemeId.FROST -> frost(dark, index, seed)
            ThemeId.MATERIAL_YOU -> materialYou(dark, index, seed, wallpaperScheme)
        }
    }

    /** [c] shifted just enough to read on every one of [on] (the page, the card over it). */
    private fun readable(c: Color, on: List<Color>): Color = on.fold(c) { acc, b -> Contrast.ensure(acc, b) }

    /**
     * Every opaque colour Frost's glass card can show behind its text, under the lightest and the heaviest glass tint: over the bare
     * [bg], and over each backdrop shape (they do not overlap). Text and actions are kept at 4.5:1 on all of them; captions and status
     * lines at 4.5:1 on the first group and 3:1 on the second.
     */
    private fun glassSurfaces(blobs: List<Color>, bg: Color, dark: Boolean): GlassSurfaces {
        val tints = listOf(0f, 1f).map { glassStyle(it, dark, 0.dp).tintAlpha }
        fun under(u: Color) = tints.map { Color.White.copy(alpha = it).compositeOver(u) }
        return GlassSurfaces(page = under(bg), shapes = blobs.flatMap { under(it.compositeOver(bg)) })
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
        val stops = listOf(a1, a2)
        val onPrimary = readable(if (dark) Color(0xFF08120F) else Color.White, stops)
        val card = if (dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.7f)
        val surface = card.compositeOver(bg)
        val accent = readable(a1, listOf(bg, surface))
        val pillBg = a1.copy(alpha = 0.10f)
        val glow1 = if (verbatim) Color(0xFF5EEAD4) else a1
        val glow2 = if (verbatim) Color(0xFFA78BFA) else a2
        return SeatCueTokens(
            bg = bg, text = readable(text, listOf(bg, surface)), muted = readable(muted, listOf(bg, surface)), accent = accent,
            primaryBrush = brush(stops), primaryStops = stops, onPrimary = onPrimary,
            card = card, cardBlur = 0.dp, hairline = a1.copy(alpha = if (dark) 0.14f else 0.16f),
            pillSecondaryBg = pillBg,
            pillSecondaryText = readable(a1, listOf(pillBg.compositeOver(bg), pillBg.compositeOver(surface))),
            glow = listOf(
                GlowBlob(glow1.copy(alpha = if (dark) 0.20f else 0.25f), 0.15f, 0.0f, 0.9f),
                GlowBlob(glow2.copy(alpha = if (dark) 0.16f else 0.20f), 0.95f, 0.05f, 0.8f),
            ),
            grainAlpha = if (dark) 0.10f else 0.06f, cornerCard = 22.dp,
            warning = readable(Warning, listOf(bg, surface)), failure = readable(Failure, listOf(bg, surface)),
            titleFamily = Fonts.title(ThemeId.BOREALIS, TitleFont.SANS), isDark = dark,
        )
    }

    private fun frost(dark: Boolean, index: Int, seed: Int?): SeatCueTokens {
        val bg = if (dark) Color(0xFF0E1013) else Color(0xFFEDEFF2)
        val text = if (dark) Color(0xFFF2F4F7) else Color(0xFF0F1115)
        val muted = if (dark) Color(0xFF9AA1AC) else Color(0xFF6B717B)
        val verbatim = index == 0 && seed == null
        val backdrop = if (seed != null) scheme(Color(seed), false).let { listOf(it.primaryContainer, it.secondaryContainer, it.tertiaryContainer) }
        else frostSwatches[index]
        val blobs = when {
            // Dusty blue, sand and slate: the three shapes of the glass mock, so frosting has something to blur.
            verbatim && dark -> listOf(Color(0xFF4A6A8F).copy(alpha = 0.55f), Color(0xFFA08A6A).copy(alpha = 0.45f), Color(0xFF5A6270).copy(alpha = 0.55f))
            dark -> backdrop.map { lerp(it, Color.Black, 0.5f).copy(alpha = 0.5f) }
            else -> backdrop.map { it.copy(alpha = 0.9f) }
        }.let { it + it.first() }
        // The card is glass. Text and actions read at 4.5:1 on the page, the token card and every surface the glass can show. Captions and
        // status lines (they always carry a label or icon too) read at 4.5:1 on the page and glass over the plain page, and at 3:1 on glass over a shape.
        val glass = glassSurfaces(blobs, bg, dark)
        val card = if (dark) Color(0xFF1E2026).copy(alpha = 0.42f) else Color.White.copy(alpha = 0.48f)
        val surface = card.compositeOver(bg)
        val strong = listOf(bg, surface) + glass.page
        val accent = readable(if (dark) Color.White else Color(0xFF0F1115), strong + glass.shapes)
        val pillBg = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
        val pillText = if (dark) Color(0xFFE8ECF1) else Color(0xFF2A2D33)
        val primaryFill = if (dark) Color.White.copy(alpha = 0.16f) else Color(0xFF0F1115)
        return SeatCueTokens(
            bg = bg, text = readable(text, strong + glass.shapes), muted = Contrast.ensureTwoTier(muted, strong, glass.shapes), accent = accent,
            primaryBrush = SolidColor(primaryFill), primaryStops = listOf(primaryFill.compositeOver(bg)),
            onPrimary = readable(Color.White, listOf(primaryFill.compositeOver(bg))),
            card = card, cardBlur = 28.dp, hairline = if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.8f),
            pillSecondaryBg = pillBg,
            pillSecondaryText = Contrast.ensureTwoTier(
                pillText, listOf(bg, surface).map { pillBg.compositeOver(it) } + glass.page.map { pillBg.compositeOver(it) }, glass.shapes.map { pillBg.compositeOver(it) },
            ),
            glow = blobs.mapIndexed { i, c -> frostPositions[i].let { GlowBlob(c, it.first, it.second, it.third, core = FrostCore) } },
            grainAlpha = 0f, cornerCard = 26.dp,
            warning = Contrast.ensureTwoTier(Warning, strong, glass.shapes), failure = Contrast.ensureTwoTier(Failure, strong, glass.shapes),
            titleFamily = Fonts.title(ThemeId.FROST, TitleFont.SANS), isDark = dark,
            glass = glass,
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
        val surface = card.compositeOver(bg)
        val pillBg = s.secondaryContainer
        val primary = s.primary
        // A grey seed would still get a coloured TonalSpot primary, so the seed itself is judged; a wallpaper scheme is judged by its primary.
        val mono = if (seed != null) isNearGrey(Color(seed)) else s === wallpaper && isNearGrey(primary)
        val text = readable(s.onBackground, listOf(bg, surface))
        // Grey: the one ink colour is the selected fill (dark on a light page), with the page colour on it; no accent hue.
        val monoOn = Contrast.ensure(if (dark) bg else Color.White, text)
        return SeatCueTokens(
            bg = bg, text = text, muted = readable(s.onSurfaceVariant, listOf(bg, surface)),
            accent = if (mono) text else readable(primary, listOf(bg, surface)),
            primaryBrush = SolidColor(if (mono) text else primary), primaryStops = listOf(if (mono) text else primary),
            onPrimary = if (mono) monoOn else Contrast.ensure(s.onPrimary, primary),
            card = card, cardBlur = 0.dp, hairline = s.outlineVariant,
            pillSecondaryBg = pillBg, pillSecondaryText = readable(s.onSecondaryContainer, listOf(pillBg.compositeOver(bg), pillBg.compositeOver(surface))),
            glow = emptyList(), grainAlpha = 0f, cornerCard = 22.dp,
            warning = readable(Warning, listOf(bg, surface)), failure = readable(Failure, listOf(bg, surface)),
            titleFamily = Fonts.title(ThemeId.MATERIAL_YOU, TitleFont.SANS), isDark = dark, mono = mono,
        )
    }
}
