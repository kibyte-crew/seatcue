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

    @Test fun chipTextHasNoDanglingConnectors() {
        val connectors = setOf("BY", "WITH", "AND", "+", "&", "-", "/")
        val formats = extraFormats + listOf(
            "2K DOLBY",
            "2K LASER DOLBY 7.1",
            "4DX",
            "4K ",
            "4K ATMOS",
            "4K DOLBY 7.1",
            "4K DOLBY ATMOS",
            "4K LASER",
            "4K LASER DOLBY 7.1",
            "4K RGB Dolby 7.1 ",
            "4K RGB LASER LARGE SCREEN DOLBY 7.1",
            "4K RGB LASER LARGE SCREEN DOLBY ATMOS",
            "7.1 DOLBY",
            "ATMOS",
            "ATMOS + LASER",
            "ATMOS REAL D",
            "BARCO 4K SMART LASER",
            "BARCO FLAGSHIP  DOLBY ATMOS",
            "BARCO LASER DOLBY ATMOS",
            "BARCO LASER PROJECTION",
            "BIGPIX",
            "CHANDRAKALA AIR COOLED",
            "CLUB",
            "Christie 4k Laser",
            "DINE-IN",
            "DOLBY 7.1",
            "DOLBY 7.1  ",
            "DOLBY CINEMA",
            "DOLBY CINEMAS",
            "Dolby Atmos",
            "EPIQ",
            "GOLD",
            "HDR BY BARCO",
            "ICE",
            "IMAX",
            "INFINITY VISION DOLBY ATMOS",
            "INSIGNIA",
            "Infinity Vision 2D",
            "Infinity Vision 3D",
            "JUNIOR",
            "KIDDLES",
            "LALITHA AIR CONDITIONED",
            "LASER",
            "LASER & 7.1",
            "LASER 4K ATMOS",
            "LASER ATMOS",
            "LASER DOLBY ATMOS",
            "LASER DOLBY DIGITAL 7.1",
            "LAXMIKALA DOLBY ATMOS BARCO LASER",
            "LED SCREEN DOLBY ATMOS",
            "LUXE",
            "M B LUXE",
            "MACRO XE",
            "MB LUXE",
            "PCX HDR by BARCO",
            "PCX Screen",
            "PLAYHOUSE",
            "PXL",
            "SCREEN 1",
            "SCREEN 2",
            "SCREEN 3",
            "SCREEN 4",
            "SCREEN X",
            "SHASHIKALA AIR CONDITIONED",
            "VIP SCREEN",
        )
        formats.forEach { f ->
            val words = FormatLogos.chipText(f).split(" ").filter { it.isNotEmpty() }
            val brand = FormatLogos.forFormat(f)?.brand?.lowercase()?.split(" ").orEmpty()
            if (words.isNotEmpty()) {
                assertTrue("'$f' starts with a connector: $words", words.first().uppercase() !in connectors)
                assertTrue("'$f' ends with a connector: $words", words.last().uppercase() !in connectors)
            }
            words.forEach { w -> assertTrue("'$f' keeps plural brand word $w", brand.none { b -> w.lowercase() == b + "s" }) }
        }
        assertEquals("HDR", FormatLogos.chipText("HDR BY BARCO"))
        assertEquals("PCX HDR", FormatLogos.chipText("PCX HDR by BARCO"))
        assertEquals("Laser", FormatLogos.chipText("ATMOS + LASER"))
        assertEquals("", FormatLogos.chipText("DOLBY CINEMAS"))
        assertEquals("Laser 4K", FormatLogos.chipText("LASER 4K ATMOS"))
        assertEquals("Barco Flagship", FormatLogos.chipText("BARCO FLAGSHIP  DOLBY ATMOS"))
    }

    private val extraFormats = listOf(
        "4K",
            "4K RGB Dolby 7.1",
            "Atmos",
            "DOLBY ATMOS / 4K RGB LASER  DOLBY ATMOS / 4K RGB LASER",
            "DOLBY ATMOS RGB LASER",
            "distinct=119",
    )

    @Test fun screenXWithASpaceHasTheScreenXLogo() {
        assertEquals("ScreenX", brand("SCREEN X"))
        assertEquals("ScreenX", brand("SCREEN X 2D"))
        assertEquals("", FormatLogos.chipText("SCREEN X"))
        listOf("SCREEN 1", "SCREEN 7", "SCREEN XL", "SCREEN").forEach { assertNull(it, brand(it)) }
    }

    @Test fun screenXIsAFormatKeywordOnlyAsWholeWords() {
        assertEquals("1:SCREEN X", app.seatcue.core.bms.stripScreenName("1:SCREEN X", "1:SCREEN X"))   // a screen named like a format is not stripped
        assertEquals("2D", app.seatcue.core.bms.stripScreenName("SCREEN XL 2D", "1:SCREEN XL"))
    }

    @Test fun displayNameTitleCasesPlainCapsWords() {
        fun d(f: String) = FormatLogos.displayName(f)
        assertEquals("Laser Dolby Digital 7.1", d("LASER DOLBY DIGITAL 7.1"))
        assertEquals("Chandrakala Air Cooled", d("CHANDRAKALA AIR COOLED"))
        assertEquals("M B Luxe", d("M B LUXE"))
        assertEquals("Dine-In", d("DINE-IN"))
        assertEquals("PCX Screen", d("PCX Screen"))
        assertEquals("ICE", d("ICE")); assertEquals("EPIQ", d("EPIQ")); assertEquals("HDR by Barco", d("HDR BY BARCO"))
        assertEquals("4K RGB Laser Large Screen", d("4K RGB LASER LARGE SCREEN"))
        assertEquals("Christie 4k Laser", d("Christie 4k Laser")); assertEquals("A/C", d("A/C")); assertEquals("DTS:X", d("DTS:X"))
        assertEquals("ScreenX", d("SCREENX"))
    }

    @Test fun chipTextFollowsTheDisplayCasing() {
        assertEquals("4K Smart Laser", FormatLogos.chipText("BARCO 4K SMART LASER"))
        assertEquals("4K RGB Laser Large Screen", FormatLogos.chipText("4K RGB LASER LARGE SCREEN DOLBY ATMOS"))
        assertEquals("Infinity Vision", FormatLogos.chipText("INFINITY VISION DOLBY ATMOS"))
    }
}
