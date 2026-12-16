package app.seatcue.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import app.seatcue.data.Appearance
import app.seatcue.data.Corners
import app.seatcue.data.Mode
import app.seatcue.data.ThemeId
import org.junit.Assert.assertEquals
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
        assertEquals(Color(0xFF2F7D6B), k.accent)
        assertEquals(listOf(Color(0xFF2F7D6B), Color(0xFF6B5BA8)), k.primaryStops)
        assertEquals(0.06f, k.grainAlpha, 0f)
    }

    @Test fun frostLightMatchesSpec() {
        val k = t(ThemeId.FROST, false)
        assertEquals(Color(0xFFEDEFF2), k.bg)
        assertEquals(listOf(Color(0xFF0F1115)), k.primaryStops)
        assertEquals(Color(0xFFFFFFFF), k.onPrimary)
        assertEquals(24.dp, k.cardBlur)
        assertEquals(26.dp, k.cornerCard)
        assertEquals(0f, k.grainAlpha, 0f)
    }

    @Test fun frostDarkMatchesSpec() {
        val k = t(ThemeId.FROST, true)
        assertEquals(Color(0xFF0E1013), k.bg)
        assertEquals(Color(0xFFFFFFFF), k.accent)
        assertEquals(3, k.glow.size)
    }

    private val seeds = listOf(0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF000080, 0xFFFFFFFF).map { it.toInt() }

    /** Text pairs the guard promises (spec default palette index 0 is verbatim, so only text/onPrimary are guarded there). */
    private fun assertReadable(label: String, k: SeatCueTokens, verbatim: Boolean) {
        fun check(name: String, fg: Color, bg: Color) =
            assertTrue("$label $name ${Contrast.ratio(fg, bg)}", Contrast.ratio(fg.compositeOver(bg), bg) >= 4.5)
        val card = k.card.compositeOver(k.bg)
        check("text/bg", k.text, k.bg)
        check("text/card", k.text, card)
        k.primaryStops.forEach { check("onPrimary/primary", k.onPrimary, it.compositeOver(k.bg)) }
        if (!verbatim) {
            check("muted/bg", k.muted, k.bg)
            check("accent/bg", k.accent, k.bg)
            check("pillText/pill", k.pillSecondaryText, k.pillSecondaryBg.compositeOver(k.bg))
            check("warning/bg", k.warning, k.bg)
            check("failure/bg", k.failure, k.bg)
        }
    }

    @Test fun everyPaletteTextContrastAtLeast4_5() {
        for (theme in ThemeId.entries) for (dark in listOf(true, false)) for (i in 0..4)
            assertReadable("$theme dark=$dark #$i", t(theme, dark, i), verbatim = i == 0 && theme != ThemeId.MATERIAL_YOU)
    }

    @Test fun anySeedYieldsReadableText() {
        for (theme in ThemeId.entries) for (dark in listOf(true, false)) for (s in seeds)
            assertReadable("$theme dark=$dark seed=${Integer.toHexString(s)}", t(theme, dark, 0, s), verbatim = false)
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
}
