package app.seatcue.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Corners
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import androidx.compose.ui.graphics.luminance
import com.materialkolor.ktx.toHct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesTest {
    private fun t(theme: ThemeId, dark: Boolean, index: Int = 0, seed: Int? = null) = Palettes.tokens(theme, dark, index, seed, null)

    @Test fun borealisDarkMatchesSpec() {
        val k = t(ThemeId.BOREALIS, true)
        assertEquals(Color(0xFF0A0F0E), k.bg)
        assertEquals(Color(0xFF9FE3CF), k.accent)
        assertEquals(Color(0xFFE6EEEB), k.text)
        assertEquals(Color(0xFF8FA39D), k.muted)
        assertEquals(Color(0xFF08120F), k.onPrimary)
        assertEquals(0.10f, k.grainAlpha, 0f)
        assertEquals(22.dp, k.cornerCard)
    }

    @Test fun borealisLightMatchesSpec() {
        val k = t(ThemeId.BOREALIS, false)
        assertEquals(Color(0xFFF2F5F3), k.bg)
        assertEquals(listOf(Color(0xFF2F7D6B), Color(0xFF6B5BA8)), k.primaryStops)
        assertEquals(0.06f, k.grainAlpha, 0f)
    }

    @Test fun frostLightMatchesSpec() {
        val k = t(ThemeId.FROST, false)
        assertEquals(Color(0xFFEDEFF2), k.bg)
        assertEquals(listOf(Color(0xFF0F1115)), k.primaryStops)
        assertEquals(Color(0xFFFFFFFF), k.onPrimary)
        assertEquals(28.dp, k.cardBlur)
        assertEquals(26.dp, k.cornerCard)
        assertEquals(0.16f, k.grainAlpha, 0f)
    }

    @Test fun frostDarkMatchesSpec() {
        val k = t(ThemeId.FROST, true)
        assertEquals(Color(0xFF0E1013), k.bg)
        assertEquals(Color(0xFFF2F4F7), k.accent)
        assertEquals(4, k.glow.size)
    }

    private val frostDark = listOf(
        listOf(0x4179C8, 0x6B51B8, 0x4EA9BC, 0x546CB6), listOf(0xAD54B6, 0x548DB6, 0x7D56B3, 0xAC5D98), listOf(0xC88041, 0xBC4E4E, 0xC86A41, 0xAF5A6F),
        listOf(0x60A972, 0x685AAF, 0x5DACAC, 0x62A785), listOf(0x788391, 0x738596, 0x7B818E, 0x768993),
    )
    private val frostLight = listOf(
        listOf(0x9ABFF4, 0xB4A1EC, 0xA0E1EE, 0xA2B5EB), listOf(0xE5A2EB, 0xA2CDEB, 0xC1A4EA, 0xE7A7D7), listOf(0xF4C49A, 0xEEA0A0, 0xF4B59A, 0xE9A5B6),
        listOf(0xA8E6B7, 0xB0A5E9, 0xA7E7E7, 0xA9E5C7), listOf(0xB3C4DB, 0xB1C7DD, 0xB4C1D9, 0xB2CEDC),
    )
    private val frostPlaces = listOf(listOf(0.89f, 0.02f, 0.42f, 0.30f), listOf(-0.03f, 0.47f, 0.40f, 0.32f), listOf(1.00f, 0.84f, 0.46f, 0.34f), listOf(0.25f, 1.17f, 0.50f, 0.30f))

    @Test fun frostBackdropIsFourFeatheredFieldsInTheMeshTableColours() {
        for (dark in listOf(true, false)) for (i in 0..4) {
            val alpha = if (dark) 0.55f else 0.80f
            val glow = t(ThemeId.FROST, dark, i).glow
            assertEquals("dark=$dark #$i", 4, glow.size)
            glow.forEachIndexed { k, b ->
                val rgb = (if (dark) frostDark else frostLight)[i][k]
                assertEquals("dark=$dark #$i field $k", a(0xFF000000 or rgb.toLong(), alpha), b.color)
                assertEquals(frostPlaces[k], listOf(b.x, b.y, b.radius, b.radiusY))
            }
        }
    }

    @Test fun frostCustomSeedFieldsAreRichAtToneFiftyDarkAndEightyLight() {
        for (dark in listOf(true, false)) {
            val glow = t(ThemeId.FROST, dark, 0, 0xFF3F51B5.toInt()).glow
            assertEquals(4, glow.size)
            assertEquals(glow[0].color, glow[3].color)
            glow.forEach { b ->
                assertEquals(if (dark) 0.55f else 0.80f, b.color.alpha, 0.01f)
                assertEquals("tone dark=$dark", if (dark) 50.0 else 80.0, b.color.copy(alpha = 1f).toHct().tone, 1.5)
                assertTrue("chroma kept dark=$dark: ${b.color.copy(alpha = 1f).toHct().chroma}", b.color.copy(alpha = 1f).toHct().chroma > 15.0)
            }
        }
    }

    @Test fun frostFilmGrainIsOnForEveryPaletteAndSeed() {
        for (dark in listOf(true, false)) {
            for (i in 0..4) assertEquals(if (dark) 0.10f else 0.16f, t(ThemeId.FROST, dark, i).grainAlpha, 0f)
            assertEquals(if (dark) 0.10f else 0.16f, t(ThemeId.FROST, dark, 0, 0xFF3F51B5.toInt()).grainAlpha, 0f)
        }
    }

    @Test fun borealisAndMaterialYouGlowIsStillCirclesWithTheirOwnGrain() {
        for (dark in listOf(true, false)) {
            t(ThemeId.BOREALIS, dark).glow.forEach { assertEquals(0f, it.radiusY, 0f) }
            assertEquals(if (dark) 0.10f else 0.06f, t(ThemeId.BOREALIS, dark).grainAlpha, 0f)
            assertTrue(t(ThemeId.MATERIAL_YOU, dark).glow.isEmpty())
            assertEquals(0f, t(ThemeId.MATERIAL_YOU, dark).grainAlpha, 0f)
        }
    }

    @Test fun borealisCardsUnchanged() {
        assertEquals(0.dp, t(ThemeId.BOREALIS, true).cardBlur)
        assertEquals(0.dp, t(ThemeId.BOREALIS, false).cardBlur)
        assertEquals(0.dp, t(ThemeId.MATERIAL_YOU, true).cardBlur)
    }

    private fun Color.near(o: Color) = Math.abs(red - o.red) < 0.003f && Math.abs(green - o.green) < 0.003f && Math.abs(blue - o.blue) < 0.003f

    @Test fun frostGlassSurfacesAreTheWorstCaseUnderTheCardText() {
        // Both tints over the bare page, and over the brightest and the darkest colour the overlapping fields make anywhere on the screen.
        for (dark in listOf(true, false)) {
            val k = t(ThemeId.FROST, dark)
            val tints = if (dark) listOf(0.04f, 0.16f) else listOf(0.30f, 0.65f)
            assertTrue("both tints over the bare page are guarded", tints.all { a -> k.glass.page.any { it.near(Color.White.copy(alpha = a).compositeOver(k.bg)) } })
            assertEquals("page: 2 tints; shapes: 2 tints x (brightest, darkest)", 6, k.glass.all.size)
            assertTrue(k.glass.all.all { it.alpha == 1f })
            // A field's own centre colour over the page is never brighter or darker than the extremes guarded (only one field is full strength at a time).
            val lums = k.glass.shapes.map { it.luminance() }
            for (f in k.glow) {
                val over = Color.White.copy(alpha = tints.last()).compositeOver(f.color.compositeOver(k.bg)).luminance()
                assertTrue("dark=$dark field ${f.color} over page ($over) is within ${lums.min()}..${lums.max()}", over <= lums.max() + 0.02f || over >= lums.min() - 0.02f)
            }
        }
        for (theme in listOf(ThemeId.BOREALIS, ThemeId.MATERIAL_YOU)) assertTrue(t(theme, true).glass.all.isEmpty())
    }

    /**
     * Frost's two tiers: text and actions never below 4.5:1 on any glass surface; captions and status lines (muted, warning, failure, pill
     * text) at 4.5:1 on the page and glass over the plain page, and at 3:1 on glass over a backdrop shape, and no further from their
     * original token than that needs (so hierarchy and hue stay recognisable).
     */
    @Test fun frostCaptionsMayDropTo3OnAShapeButTextAndActionsNeverBelow4_5() {
        for (dark in listOf(true, false)) for (i in 0..4) {
            val k = t(ThemeId.FROST, dark, i)
            val strong = listOf(k.bg, k.card.compositeOver(k.bg)) + k.glass.page
            for ((name, c) in listOf("text" to k.text, "accent" to k.accent)) for (s in k.glass.all)
                assertTrue("dark=$dark #$i $name on $s ${Contrast.ratio(c, s)}", Contrast.ratio(c, s) >= 4.5)
            val originals = mapOf(
                "muted" to (k.muted to Color(if (dark) 0xFF9AA1AC else 0xFF6B717B)), "warning" to (k.warning to Color(0xFFF5C38B)), "failure" to (k.failure to Color(0xFFFF9A9A)),
            )
            for ((name, pair) in originals) {
                val (c, original) = pair
                val margins = strong.map { Contrast.ratio(c, it) - 4.5 } + k.glass.shapes.map { Contrast.ratio(c, it) - 3.0 }
                assertTrue("dark=$dark #$i $name $c fails a tier: ${margins.min()}", margins.min() >= -0.001)
                // Either untouched, or moved only as far as the binding surface needs (Color stores half floats, so allow a little rounding).
                assertTrue("dark=$dark #$i $name $c moved further than needed from $original (spare ${margins.min()})", c == original || margins.min() < 0.1)
            }
        }
    }

    @Test fun frostBlursUpTo28Dp() {
        assertEquals(28.dp, t(ThemeId.FROST, true).cardBlur)
        assertEquals(28.dp, t(ThemeId.FROST, false).cardBlur)
    }

    private val seeds = listOf(0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF000080, 0xFFFFFFFF).map { it.toInt() }

    /** Every text-bearing token reads at 4.5:1 on the page and on the card over it. */
    private fun assertReadable(label: String, k: SeatCueTokens) {
        fun check(name: String, fg: Color, bg: Color) =
            assertTrue("$label $name ${Contrast.ratio(fg.compositeOver(bg), bg)}", Contrast.ratio(fg.compositeOver(bg), bg) >= 4.5)
        val card = k.card.compositeOver(k.bg)
        for ((name, c) in listOf("text" to k.text, "muted" to k.muted, "accent" to k.accent, "warning" to k.warning, "failure" to k.failure)) {
            check("$name/bg", c, k.bg)
            check("$name/card", c, card)
        }
        check("pillText/pill-on-bg", k.pillSecondaryText, k.pillSecondaryBg.compositeOver(k.bg))
        check("pillText/pill-on-card", k.pillSecondaryText, k.pillSecondaryBg.compositeOver(card))
        k.primaryStops.forEach { check("onPrimary/primary", k.onPrimary, it.compositeOver(k.bg)) }
        // Frost's glass card is translucent. Text and actions read at 4.5:1 on every surface it can show; captions and status lines at
        // 4.5:1 on glass over the plain page and 3:1 on glass over a backdrop shape (they carry a label or icon too).
        fun checkAt(name: String, fg: Color, bg: Color, min: Double) =
            assertTrue("$label $name ${Contrast.ratio(fg, bg)} < $min", Contrast.ratio(fg, bg) >= min)
        k.glass.all.forEachIndexed { i, g -> for ((name, c) in listOf("text" to k.text, "accent" to k.accent)) checkAt("$name/glass#$i", c, g, 4.5) }
        for ((name, c) in listOf("muted" to k.muted, "warning" to k.warning, "failure" to k.failure)) {
            k.glass.page.forEachIndexed { i, g -> checkAt("$name/glass-page#$i", c, g, 4.5) }
            k.glass.shapes.forEachIndexed { i, g -> checkAt("$name/glass-shape#$i", c, g, 3.0) }
        }
        k.glass.page.forEachIndexed { i, g -> checkAt("pillText/pill-on-glass-page#$i", k.pillSecondaryText, k.pillSecondaryBg.compositeOver(g), 4.5) }
        k.glass.shapes.forEachIndexed { i, g -> checkAt("pillText/pill-on-glass-shape#$i", k.pillSecondaryText, k.pillSecondaryBg.compositeOver(g), 3.0) }
    }

    @Test fun everyPaletteTextContrastAtLeast4_5() {
        for (theme in ThemeId.entries) for (dark in listOf(true, false)) for (i in 0..4)
            assertReadable("$theme dark=$dark #$i", t(theme, dark, i))
    }

    @Test fun anySeedYieldsReadableText() {
        for (theme in ThemeId.entries) for (dark in listOf(true, false)) for (s in seeds)
            assertReadable("$theme dark=$dark seed=${Integer.toHexString(s)}", t(theme, dark, 0, s))
    }

    /** Same hue family as [spec] (within 12 degrees, or both near-neutral) and readable: what a minimal tone shift keeps. */
    private fun assertShiftOf(label: String, spec: Color, actual: Color, on: List<Color>) {
        fun hsv(c: Color): Pair<Float, Float> {
            val mx = maxOf(c.red, c.green, c.blue); val mn = minOf(c.red, c.green, c.blue); val d = mx - mn
            val h = when {
                d == 0f -> 0f
                mx == c.red -> 60f * (((c.green - c.blue) / d + 6) % 6)
                mx == c.green -> 60f * ((c.blue - c.red) / d + 2)
                else -> 60f * ((c.red - c.green) / d + 4)
            }
            return h to (if (mx == 0f) 0f else d / mx)
        }
        fun hue(c: Color) = hsv(c).first
        fun sat(c: Color) = hsv(c).second
        if (sat(spec) > 0.15f) {
            val d = Math.abs(hue(spec) - hue(actual)).let { minOf(it, 360 - it) }
            assertTrue("$label hue $spec -> $actual", d <= 12f)
        }
        on.forEach { assertTrue("$label $actual on $it", Contrast.ratio(actual, it) >= 4.5) }
    }

    private fun a(c: Long, a: Float) = Color(c.toInt()).copy(alpha = a)

    @Test fun borealisDarkTable() {
        val k = t(ThemeId.BOREALIS, true); val surface = k.card.compositeOver(k.bg)
        assertEquals(Color(0xFF0A0F0E), k.bg)
        assertEquals(a(0xFFFFFFFF, 0.035f), k.card)
        assertEquals(a(0xFF9FE3CF, 0.14f), k.hairline)
        assertEquals(a(0xFF9FE3CF, 0.10f), k.pillSecondaryBg)
        assertEquals(listOf(Color(0xFF9FE3CF), Color(0xFFB9A8F5)), k.primaryStops)
        assertEquals(listOf(a(0xFF5EEAD4, 0.20f), a(0xFFA78BFA, 0.16f)), k.glow.map { it.color })
        assertEquals(0.10f, k.grainAlpha, 0f); assertEquals(22.dp, k.cornerCard); assertEquals(0.dp, k.cardBlur)
        assertEquals(Color(0xFFE6EEEB), k.text); assertEquals(Color(0xFF8FA39D), k.muted)
        assertEquals(Color(0xFF9FE3CF), k.accent); assertEquals(Color(0xFF08120F), k.onPrimary)
        assertEquals(Color(0xFF9FE3CF), k.pillSecondaryText)
        assertShiftOf("warning", Color(0xFFF5C38B), k.warning, listOf(k.bg, surface))
    }

    @Test fun borealisLightTable() {
        val k = t(ThemeId.BOREALIS, false); val surface = k.card.compositeOver(k.bg)
        assertEquals(Color(0xFFF2F5F3), k.bg)
        assertEquals(a(0xFFFFFFFF, 0.70f), k.card)
        assertEquals(a(0xFF2F7D6B, 0.16f), k.hairline)
        assertEquals(a(0xFF2F7D6B, 0.10f), k.pillSecondaryBg)
        assertEquals(listOf(Color(0xFF2F7D6B), Color(0xFF6B5BA8)), k.primaryStops)
        assertEquals(listOf(a(0xFF5EEAD4, 0.25f), a(0xFFA78BFA, 0.20f)), k.glow.map { it.color })
        assertEquals(0.06f, k.grainAlpha, 0f); assertEquals(22.dp, k.cornerCard); assertEquals(0.dp, k.cardBlur)
        assertEquals(Color(0xFF0F1F1A), k.text); assertEquals(Color(0xFF5E716B), k.muted); assertEquals(Color.White, k.onPrimary)
        assertShiftOf("accent", Color(0xFF2F7D6B), k.accent, listOf(k.bg, surface))
        assertShiftOf("pillText", Color(0xFF2F7D6B), k.pillSecondaryText, listOf(k.pillSecondaryBg.compositeOver(k.bg), k.pillSecondaryBg.compositeOver(surface)))
        assertShiftOf("warning", Color(0xFFF5C38B), k.warning, listOf(k.bg, surface))
        assertShiftOf("failure", Color(0xFFFF9A9A), k.failure, listOf(k.bg, surface))
    }

    @Test fun frostDarkTable() {
        val k = t(ThemeId.FROST, true); val surface = k.card.compositeOver(k.bg)
        assertEquals(Color(0xFF0E1013), k.bg)
        assertEquals(a(0xFF1E2026, 0.42f), k.card)
        assertEquals(a(0xFFFFFFFF, 0.14f), k.hairline)
        assertEquals(a(0xFFFFFFFF, 0.12f), k.pillSecondaryBg)
        assertEquals(listOf(Color(0xFFF2F4F7)), k.primaryStops)
        assertEquals(listOf(a(0xFF4179C8, 0.55f), a(0xFF6B51B8, 0.55f), a(0xFF4EA9BC, 0.55f), a(0xFF546CB6, 0.55f)), k.glow.map { it.color })
        assertEquals(0.10f, k.grainAlpha, 0f); assertEquals(26.dp, k.cornerCard); assertEquals(28.dp, k.cardBlur)
        assertEquals(Color(0xFFF2F4F7), k.text); assertShiftOf("muted", Color(0xFF9AA1AC), k.muted, listOf(k.bg, surface) + k.glass.page); assertEquals(Color(0xFFF2F4F7), k.accent)
        assertEquals(k.bg, k.onPrimary); assertEquals(Color(0xFFE8ECF1), k.pillSecondaryText)
        assertShiftOf("warning", Color(0xFFF5C38B), k.warning, listOf(k.bg, surface))
    }

    @Test fun frostLightTable() {
        val k = t(ThemeId.FROST, false); val surface = k.card.compositeOver(k.bg)
        assertEquals(Color(0xFFEDEFF2), k.bg)
        assertEquals(a(0xFFFFFFFF, 0.48f), k.card)
        assertEquals(a(0xFFFFFFFF, 0.80f), k.hairline)
        assertEquals(Color.Black.copy(alpha = 0.06f), k.pillSecondaryBg)
        assertEquals(listOf(Color(0xFF0F1115)), k.primaryStops)
        assertEquals(listOf(a(0xFF9ABFF4, 0.8f), a(0xFFB4A1EC, 0.8f), a(0xFFA0E1EE, 0.8f), a(0xFFA2B5EB, 0.8f)), k.glow.map { it.color })
        assertEquals(0.16f, k.grainAlpha, 0f); assertEquals(26.dp, k.cornerCard); assertEquals(28.dp, k.cardBlur)
        assertEquals(Color(0xFF0F1115), k.text); assertEquals(Color(0xFF0F1115), k.accent); assertEquals(Color.White, k.onPrimary)
        assertEquals(Color(0xFF2A2D33), k.pillSecondaryText)
        assertShiftOf("muted", Color(0xFF6B717B), k.muted, listOf(k.bg, surface))
        assertShiftOf("warning", Color(0xFFF5C38B), k.warning, listOf(k.bg, surface))
    }

    @Test fun alarmThemeStyleIsAlwaysDark() {
        val k = resolveTokens(Appearance(mode = Mode.LIGHT).forAlarm(), systemDark = false, wallpaper = null)
        assertTrue(k.isDark)
        assertEquals(Color(0xFF0A0F0E), k.bg)
        assertEquals(Color.Black, resolveTokens(Appearance(mode = Mode.LIGHT, trueBlack = true).forAlarm(), false, null).bg)
    }

    @Test fun trueBlackOnlyInDark() {
        val a = Appearance(trueBlack = true, mode = Mode.DARK)
        assertEquals(Color.Black, resolveTokens(a, systemDark = false, wallpaper = null).bg)
        val l = Appearance(trueBlack = true, mode = Mode.LIGHT)
        assertEquals(Color(0xFFF2F5F3), resolveTokens(l, systemDark = true, wallpaper = null).bg)
    }

    @Test fun modeSystemFollowsPhoneAndExplicitModeWins() {
        assertTrue(resolveTokens(Appearance(mode = Mode.SYSTEM), true, null).isDark)
        assertTrue(!resolveTokens(Appearance(mode = Mode.SYSTEM), false, null).isDark)
        assertTrue(resolveTokens(Appearance(mode = Mode.DARK), false, null).isDark)
        assertTrue(!resolveTokens(Appearance(mode = Mode.LIGHT), true, null).isDark)
    }

    @Test fun cornersAndGrainSettingsApply() {
        assertEquals(14.dp, resolveTokens(Appearance(corners = Corners.SOFT), true, null).cornerCard)
        assertEquals(4.dp, resolveTokens(Appearance(corners = Corners.SQUARE), true, null).cornerCard)
        assertEquals(0f, resolveTokens(Appearance(grain = false), true, null).grainAlpha, 0f)
    }

    @Test fun warningReadsOnTheCardInEveryThemeAndMode() {
        for (theme in ThemeId.values()) for (dark in listOf(true, false)) for (index in 0..4) {
            val tk = t(theme, dark, index)
            val onCard = tk.card.compositeOver(tk.bg)
            assertTrue("$theme dark=$dark #$index warning on card", Contrast.ratio(tk.warning, onCard) >= 4.5)
        }
    }

    // Bug 4: a grey wallpaper keeps clear selected states (solid text-coloured fill, inverted content).
    private fun mono(dark: Boolean, seed: Int = 0xFF808080.toInt()) = Palettes.tokens(ThemeId.MATERIAL_YOU, dark, 0, seed, null)

    @Test fun greyWallpaperIsMono() {
        val k = mono(true)
        assertTrue(k.mono)
        assertEquals(listOf(k.text), k.primaryStops)
        assertEquals(k.text, k.accent)
    }

    @Test fun colouredWallpaperIsNotMono() {
        val k = Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, 0xFF2F7D6B.toInt(), null)
        assertFalse(k.mono)
        assertEquals(1, k.primaryStops.size)
        assertNotEquals(k.text, k.primaryStops[0])
    }

    @Test fun wallpaperSchemeGreyIsMono() {
        val grey = androidx.compose.material3.darkColorScheme(primary = Color(0xFF9AA0A6))
        assertTrue(Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, null, grey).mono)
        val green = androidx.compose.material3.darkColorScheme(primary = Color(0xFF7FD6B5))
        assertFalse(Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, null, green).mono)
    }

    @Test fun monoLightInverts() {
        val k = mono(false)
        assertTrue(k.primaryStops[0].luminance() < 0.2f)
        assertTrue(k.onPrimary.luminance() > 0.8f)
    }

    @Test fun monoOnPrimaryContrast() {
        for (dark in listOf(true, false)) {
            val k = mono(dark)
            assertTrue("dark=$dark", Contrast.ratio(k.onPrimary, k.primaryStops[0]) >= 4.5)
        }
    }

    @Test fun otherThemesAreNeverMono() {
        for (theme in listOf(ThemeId.BOREALIS)) assertFalse(Palettes.tokens(theme, true, 0, 0xFF808080.toInt(), null).mono)
    }

    // Frost shares grey Material You's rule: emphasis is the solid text colour, the page colour on it.
    @Test fun frostEmphasisIsSolidInk() {
        for (dark in listOf(true, false)) {
            val k = t(ThemeId.FROST, dark)
            assertTrue("dark=$dark", k.mono)
            assertEquals(listOf(k.text), k.primaryStops)
            assertEquals(1f, k.primaryStops[0].alpha, 0f)
            assertEquals(k.text, k.accent)
            assertTrue("dark=$dark", Contrast.ratio(k.onPrimary, k.primaryStops[0]) >= 4.5)
        }
        assertEquals(Color(0xFF0E1013), t(ThemeId.FROST, true).onPrimary)
    }
}
