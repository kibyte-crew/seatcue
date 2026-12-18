package app.seatcue.ui.settings

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import app.seatcue.data.ThemeId
import app.seatcue.ui.theme.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PaletteSwatchStopsTest {
    private val blue = darkColorScheme(primary = Color(0xFF3F6FE0))
    private val grey = darkColorScheme(primary = Color(0xFF9AA0A6))
    private val teal = Color(0xFF2F7D6B)

    @Test fun materialYouSwatchOneIsDrawnFromTheWallpaper() {
        val stops = paletteSwatchStops(ThemeId.MATERIAL_YOU, true, 0, blue)
        assertEquals(Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, null, blue).primaryStops, stops)
        assertEquals(listOf(blue.primary), stops)
        assertNotEquals(listOf(teal), stops)
    }

    @Test fun materialYouSwatchOneOnAGreyWallpaperIsGrey() {
        val stops = paletteSwatchStops(ThemeId.MATERIAL_YOU, true, 0, grey)
        assertEquals(Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, null, grey).primaryStops, stops)
        assertNotEquals(listOf(grey.primary), stops)
    }

    @Test fun materialYouSwatchOneWithoutAWallpaperIsTheTealFallback() {
        assertEquals(Palettes.tokens(ThemeId.MATERIAL_YOU, true, 0, null, null).primaryStops, paletteSwatchStops(ThemeId.MATERIAL_YOU, true, 0, null))
    }

    @Test fun materialYouOtherSwatchesIgnoreTheWallpaper() {
        for (i in 1..4) assertEquals(paletteSwatchStops(ThemeId.MATERIAL_YOU, true, i, null), paletteSwatchStops(ThemeId.MATERIAL_YOU, true, i, blue))
    }

    @Test fun borealisAndFrostSwatchOneIgnoreTheWallpaper() {
        for (theme in listOf(ThemeId.BOREALIS, ThemeId.FROST))
            assertEquals(paletteSwatchStops(theme, true, 0, null), paletteSwatchStops(theme, true, 0, blue))
    }
}
