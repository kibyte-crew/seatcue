package app.seatcue.ui.kit.icons

import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertEquals
import org.junit.Test

class CityGlyphsTest {
    private val keys = listOf("Hyderabad", "Mumbai", "Delhi-NCR", "Bengaluru", "Chennai", "Kolkata", "Pune", "Kochi")

    @Test fun eachCityHasItsOwnGlyph() {
        val glyphs = keys.map { cityGlyph(it) }
        assertEquals(8, glyphs.toSet().size)
        glyphs.forEach { assertNotSame(SymbolIcons.LocationOn, it) }
    }

    @Test fun lookupIgnoresCaseAccentsAndKnownAliases() {
        assertSame(cityGlyph("Bengaluru"), cityGlyph("BENGALURU"))
        assertSame(cityGlyph("Bengaluru"), cityGlyph("bangalore"))
        assertSame(cityGlyph("Delhi-NCR"), cityGlyph("national-capital-region-ncr"))
        assertSame(cityGlyph("Kochi"), cityGlyph("Kōchi"))
    }

    @Test fun unknownCityFallsBackToThePin() {
        assertSame(SymbolIcons.LocationOn, cityGlyph("Chandigarh"))
        assertSame(SymbolIcons.LocationOn, cityGlyph(""))
    }
}
