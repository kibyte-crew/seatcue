package app.seatcue.core.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatChipsTest {
    @Test fun editionBaseStripsDimension() {
        assertEquals("DOLBY CINEMA", FormatChips.editionBase("DOLBY CINEMA 2D"))
        assertEquals("4DX", FormatChips.editionBase("4DX 3D"))
        assertEquals("MS INFVSN 4DX", FormatChips.editionBase("MS INFVSN 4DX 3D"))
        assertEquals("HDR By Barco", FormatChips.editionBase("HDR By Barco"))
        assertEquals("EPIQ", FormatChips.editionBase("EPIQ"))
        assertNull(FormatChips.editionBase("2D"))
        assertNull(FormatChips.editionBase("3d"))
    }

    @Test fun chipsDedupeContained() {
        val chips = FormatChips.build(mapOf("A" to setOf("DOLBY CINEMA"), "B" to setOf("DOLBY  cinema 2d")))
        assertEquals(listOf(FormatChip("DOLBY CINEMA", setOf("A", "B"))), chips)
    }

    @Test fun chipsMergeVenues() {
        val chips = FormatChips.build(mapOf("A" to setOf("IMAX", "4DX"), "B" to setOf("imax"), "C" to setOf("IMAX")))
        assertEquals(listOf("IMAX", "4DX"), chips.map { it.label })
        assertEquals(setOf("A", "B", "C"), chips[0].venueCodes)
        assertEquals(setOf("A"), chips[1].venueCodes)
    }
}
