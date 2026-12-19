package app.seatcue.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.seatcue.data.ThemeId
import app.seatcue.data.TitleFont
import com.materialkolor.dynamicColorScheme
import com.materialkolor.hct.Hct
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

    /**
     * Frost's backdrop is an aurora mesh: four wide fields (centre x, y as fractions of the screen, then the radius to fully clear in
     * widths and heights) that fade smoothly from their centre colour to nothing and melt into each other, drawn in this order.
     * From the approved mesh mock (`radial-gradient(w% h% at x% y%, colour, transparent 72%)` on a box 140 % of the screen).
     */
    private val frostFields = listOf(
        listOf(0.89f, 0.02f, 0.42f, 0.30f), listOf(-0.03f, 0.47f, 0.40f, 0.32f), listOf(1.00f, 0.84f, 0.46f, 0.34f), listOf(0.25f, 1.17f, 0.50f, 0.30f),
    )

    /** The fields' colours per palette (alpha is applied separately: dark [FrostDarkAlpha], light [FrostLightAlpha]); dark keeps the colour rich rather than darkening it. */
    private val frostDarkSwatches = listOf(
        listOf(0xFF4179C8, 0xFF6B51B8, 0xFF4EA9BC, 0xFF546CB6), listOf(0xFFAD54B6, 0xFF548DB6, 0xFF7D56B3, 0xFFAC5D98),
        listOf(0xFFC88041, 0xFFBC4E4E, 0xFFC86A41, 0xFFAF5A6F), listOf(0xFF60A972, 0xFF685AAF, 0xFF5DACAC, 0xFF62A785),
        listOf(0xFF788391, 0xFF738596, 0xFF7B818E, 0xFF768993),
    ).map { row -> row.map { Color(it.toInt()) } }
    private val frostLightSwatches = listOf(
        listOf(0xFF9ABFF4, 0xFFB4A1EC, 0xFFA0E1EE, 0xFFA2B5EB), listOf(0xFFE5A2EB, 0xFFA2CDEB, 0xFFC1A4EA, 0xFFE7A7D7),
        listOf(0xFFF4C49A, 0xFFEEA0A0, 0xFFF4B59A, 0xFFE9A5B6), listOf(0xFFA8E6B7, 0xFFB0A5E9, 0xFFA7E7E7, 0xFFA9E5C7),
        listOf(0xFFB3C4DB, 0xFFB1C7DD, 0xFFB4C1D9, 0xFFB2CEDC),
    ).map { row -> row.map { Color(it.toInt()) } }
    private const val FrostDarkAlpha = 0.55f
    private const val FrostLightAlpha = 0.80f

    /** The backdrop is sampled on a grid of this many steps across and down when looking for the colours glass can sit on. */
    private const val GlassSamples = 40

    /** The fraction of the screen's width and height at its edges where no card text sits (card margins, system bars), so the fields' strongest colour on the very edge is not guarded. */
    private const val GlassInset = 0.06f

    /** [c] kept at its HCT hue and chroma but moved to [tone], so a custom seed's fields are as rich as the palettes' and never muddy. */
    private fun atTone(c: Color, tone: Double): Color = c.toHct().let { Color(Hct.from(it.hue, it.chroma, tone).toInt()) }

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
     * [bg], and over the brightest and the darkest colour the [fields] make anywhere a card's text can be, the screen less a [GlassInset] margin (they overlap and fade, so this is
     * sampled over the screen rather than read off one field). Text and actions are kept at 4.5:1 on all of them; captions and status
     * lines at 4.5:1 on the first group and 3:1 on the second.
     */
    private fun glassSurfaces(fields: List<GlowBlob>, bg: Color, dark: Boolean): GlassSurfaces {
        val tints = listOf(0f, 1f).map { glassStyle(it, dark, 0.dp).tintAlpha }
        fun under(u: Color) = tints.map { Color.White.copy(alpha = it).compositeOver(u) }
        val seen = (0..GlassSamples).flatMap { iy -> (0..GlassSamples).map { ix -> ix.toFloat() / GlassSamples to iy.toFloat() / GlassSamples } }.map { (gx, gy) ->
            val px = GlassInset + gx * (1f - 2 * GlassInset); val py = GlassInset + gy * (1f - 2 * GlassInset)
            fields.fold(bg) { under, f ->
                val d = Math.hypot(((px - f.x) / f.radius).toDouble(), ((py - f.y) / f.radiusY).toDouble()).toFloat()
                f.color.copy(alpha = f.color.alpha * (1f - d).coerceIn(0f, 1f)).compositeOver(under)
            }
        }
        return GlassSurfaces(page = under(bg), shapes = listOf(seen.maxBy { it.luminance() }, seen.minBy { it.luminance() }).flatMap { under(it) })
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
        val colours = if (seed != null) scheme(Color(seed), dark).let { listOf(it.primary, it.tertiary, it.secondary, it.primary) }
            .map { atTone(it, if (dark) 50.0 else 80.0).copy(alpha = if (dark) FrostDarkAlpha else FrostLightAlpha) }
        else (if (dark) frostDarkSwatches else frostLightSwatches)[index].map { it.copy(alpha = if (dark) FrostDarkAlpha else FrostLightAlpha) }
        val fields = colours.mapIndexed { i, c -> frostFields[i].let { GlowBlob(c, it[0], it[1], it[2], radiusY = it[3]) } }
        // The card is glass. Text and actions read at 4.5:1 on the page, the token card and every surface the glass can show. Captions and
        // status lines (they always carry a label or icon too) read at 4.5:1 on the page and glass over the plain page, and at 3:1 on glass over a shape.
        val glass = glassSurfaces(fields, bg, dark)
        val card = if (dark) Color(0xFF1E2026).copy(alpha = 0.42f) else Color.White.copy(alpha = 0.48f)
        val surface = card.compositeOver(bg)
        val strong = listOf(bg, surface) + glass.page
        val inkText = readable(text, strong + glass.shapes)
        val pillBg = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
        val pillText = if (dark) Color(0xFFE8ECF1) else Color(0xFF2A2D33)
        // One ink colour, like grey Material You: the selected fill is the solid text colour, with the page colour (white on light's ink) on it.
        val onInk = Contrast.ensure(if (dark) bg else Color.White, inkText)
        return SeatCueTokens(
            bg = bg, text = inkText, muted = Contrast.ensureTwoTier(muted, strong, glass.shapes), accent = inkText,
            primaryBrush = SolidColor(inkText), primaryStops = listOf(inkText), onPrimary = onInk,
            card = card, cardBlur = 28.dp, hairline = if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.8f),
            pillSecondaryBg = pillBg,
            pillSecondaryText = Contrast.ensureTwoTier(
                pillText, listOf(bg, surface).map { pillBg.compositeOver(it) } + glass.page.map { pillBg.compositeOver(it) }, glass.shapes.map { pillBg.compositeOver(it) },
            ),
            glow = fields,
            grainAlpha = if (dark) 0.10f else 0.16f, cornerCard = 26.dp,
            warning = Contrast.ensureTwoTier(Warning, strong, glass.shapes), failure = Contrast.ensureTwoTier(Failure, strong, glass.shapes),
            titleFamily = Fonts.title(ThemeId.FROST, TitleFont.SANS), isDark = dark,
            glass = glass, mono = true,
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
