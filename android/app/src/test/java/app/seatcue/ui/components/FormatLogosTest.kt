package app.seatcue.ui.components

import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import app.seatcue.testutil.SeatCueTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class FormatLogosTest {
    private fun brand(format: String) = FormatLogos.forFormat(format)?.brand

    @Test fun dolbyCinemaBeatsAtmos() {
        assertEquals("Dolby Cinema", brand("DOLBY CINEMA 2D"))
        assertEquals("Dolby Cinema", brand("Dolby Cinema Atmos"))
    }

    @Test fun dolbyVisionBeatsAtmos() = assertEquals("Dolby Vision", brand("DOLBY VISION ATMOS"))

    @Test fun laserAtmosShowsAtmos() = assertEquals("Dolby Atmos", brand("LASER 4K ATMOS"))

    @Test fun imaxCaseInsensitive() = assertEquals("IMAX", brand("imax 3d"))

    @Test fun fourDxIgnoresMsInfvsnPrefix() = assertEquals("4DX", brand("MS INFVSN 4DX"))

    @Test fun screenXBarcoAndDts() {
        assertEquals("ScreenX", brand("ScreenX"))
        assertEquals("Barco", brand("HDR By Barco"))
        listOf("DTS:X", "DTS-X", "DTSX", "dts x").forEach { assertEquals(it, "DTS:X", brand(it)) }
    }

    @Test fun theCoresFormatKeywordsAreTheTablesKeywords() {
        // a screen named like one of these is never stripped from a show's format (stripScreenName); a logo and that rule must agree
        assertEquals(FormatLogos.keywords.toSet(), app.seatcue.core.bms.FORMAT_KEYWORDS.toSet())
    }

    @Test fun monoFlags() {
        assertTrue(FormatLogos.forFormat("IMAX")!!.mono)
        assertTrue(!FormatLogos.forFormat("HDR By Barco")!!.mono)
    }

    @Test fun whitespaceIsNormalised() {
        assertEquals("Dolby Cinema", brand("DOLBY  CINEMA"))
        assertEquals("Dolby Cinema", brand("Dolby\u00A0Cinema"))
        assertEquals("DTS:X", brand("DTS \u00A0 X"))
    }

    @Test fun negatives() {
        assertEquals("ScreenX", brand("SCREENX"))
        assertNull(brand("MX4D"))
    }

    @Test fun unknownIsNull() {
        assertNull(brand("MS INFVSN"))
        assertNull(brand("EPIQ"))
        assertNull(brand("LASER"))
        assertNull(brand(""))
    }

    @Test fun everyLogoResourceInflates() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val all = listOf("IMAX", "DOLBY CINEMA", "ATMOS", "DOLBY VISION", "4DX", "SCREENX", "DTS:X", "BARCO")
            .map { FormatLogos.forFormat(it)!! }
        assertEquals(8, all.map { it.brand }.toSet().size)
        all.forEach {
            val d = ContextCompat.getDrawable(ctx, it.res)
            assertNotNull(it.brand, d)
            assertTrue(it.brand, d!!.intrinsicWidth > 0 && d.intrinsicHeight > 0)
        }
        assertNotNull(ContextCompat.getDrawable(ctx, FormatLogos.GENERIC_ICON))
    }
}
