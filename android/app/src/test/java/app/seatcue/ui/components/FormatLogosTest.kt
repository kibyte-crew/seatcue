package app.seatcue.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.seatcue.data.Appearance
import app.seatcue.ui.create.FormatChip
import app.seatcue.ui.theme.SeatCueTheme
import org.junit.Rule
import androidx.test.core.app.ApplicationProvider
import app.seatcue.testutil.SeatCueTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
class FormatLogosTest {
    @get:Rule val rule = createComposeRule()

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

    // --- chip alignment (bug 3): the logo's letters sit on the text's baseline and are as tall as its capitals ---

    /** Every format as a chip in one column (a test can compose once); chip i is tagged "chip-i". */
    private fun showChips(formats: List<String>) = rule.setContent {
        SeatCueTheme(Appearance()) {
            Column(Modifier.width(360.dp)) { formats.forEachIndexed { i, f -> FormatChip(f, false, {}, Modifier.testTag("chip-$i")) } }
        }
    }

    private fun mark(i: Int, format: String): SemanticsNode {
        val inChip = hasAnyAncestor(hasTestTag("chip-$i"))
        val match = FormatLogos.forFormat(format)?.let { hasContentDescription(it.brand) } ?: hasTestTag("format-generic-icon")
        return rule.onNode(match and inChip, useUnmergedTree = true).fetchSemanticsNode()
    }

    private fun dp(px: Float) = with(rule.density) { px.toDp().value }

    /** First baseline of the text inside chip [i], in dp from the root. */
    private fun textBaseline(i: Int, text: String): Float {
        val node = rule.onNode(hasText(text) and hasAnyAncestor(hasTestTag("chip-$i")), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return dp(node.positionInRoot.y + results[0].getLineBaseline(0))   // positionInRoot: the text box may hang above the chip, which boundsInRoot would clip
    }

    private val withText = listOf("DOLBY ATMOS LASER 4K", "HDR BY BARCO", "IMAX LASER", "SCREENX LASER", "DTS:X LASER", "MS INFVSN")

    @Test fun logoBaselineMatchesTextBaseline() {
        showChips(withText)
        withText.forEachIndexed { i, f ->
            val m = mark(i, f)
            val markBaseline = dp(m.boundsInRoot.top + FormatLogos.baselineOf(f) * m.size.height)
            assertEquals(f, textBaseline(i, FormatLogos.chipText(f)), markBaseline, 0.5f)
        }
    }

    @Test fun logoCapHeightMatchesText() {
        showChips(withText.dropLast(1))   // the generic icon is 1.15 x the caps by design (genericIconCentredOnCaps)
        withText.dropLast(1).forEachIndexed { i, f ->
            val letters = (FormatLogos.baselineOf(f) - FormatLogos.capTopOf(f)) * dp(mark(i, f).size.height.toFloat())
            assertEquals(f, 14.5f * 0.727f, letters, 0.75f)
        }
    }

    @Test fun logoOnlyChipCentred() {
        val formats = listOf("DOLBY CINEMA", "4DX")
        showChips(formats)
        formats.forEachIndexed { i, f ->
            val chip = rule.onNodeWithTag("chip-$i", useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(f, dp(chip.boundsInRoot.center.y), dp(mark(i, f).boundsInRoot.center.y), 0.5f)
        }
    }

    @Test fun genericIconCentredOnCaps() {
        showChips(listOf("MS INFVSN"))
        val capsCentre = textBaseline(0, FormatLogos.chipText("MS INFVSN")) - 14.5f * 0.727f / 2
        assertEquals(capsCentre, dp(mark(0, "MS INFVSN").boundsInRoot.center.y), 0.5f)
    }

    @Test fun barcoTileCentredOnCaps() {
        showChips(listOf("HDR BY BARCO"))
        val m = mark(0, "HDR BY BARCO")
        assertEquals(16f, dp(m.size.height.toFloat()), 0.01f)
        assertEquals(textBaseline(0, "HDR") - 14.5f * 0.727f / 2, dp(m.boundsInRoot.center.y), 0.5f)
    }

    @Test fun imaxOnlyChipKeepsSize() {
        showChips(listOf("IMAX"))
        assertEquals(16f, dp(mark(0, "IMAX").size.height.toFloat()), 0.01f)
    }

    @Test fun chipHeightUnchanged() {
        showChips(listOf("DOLBY ATMOS LASER 4K"))
        assertEquals(39f, dp(rule.onNodeWithTag("chip-0", useUnmergedTree = true).fetchSemanticsNode().size.height.toFloat()), 0.01f)
    }

    @Test fun badgeDolbyCinemaReadable() {
        rule.setContent { SeatCueTheme(Appearance()) { FormatBadge("Dolby Cinema", "DOLBY CINEMA") } }
        val m = rule.onNode(hasContentDescription("Dolby Cinema") and hasAnyAncestor(hasTestTag("ticket-format")), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(dp(m.size.height.toFloat()) >= 18f)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun badgeMarkAndWordsShareACentreLine() {
        val formats = listOf("DOLBY ATMOS LASER 4K", "IMAX LASER", "HDR BY BARCO", "SCREENX LASER", "DTS:X LASER")
        rule.setContent {
            SeatCueTheme(Appearance()) {
                Column(Modifier.width(360.dp)) { formats.forEachIndexed { i, f -> Box(Modifier.testTag("badge-$i")) { FormatBadge(FormatLogos.displayName(f), f) } } }
            }
        }
        formats.forEachIndexed { i, f ->
            val inBadge = hasAnyAncestor(hasTestTag("badge-$i"))
            val m = rule.onNode(hasContentDescription(FormatLogos.forFormat(f)!!.brand) and inBadge, useUnmergedTree = true).fetchSemanticsNode()
            val words = rule.onNode(hasTestTag("ticket-format-text") and inBadge, useUnmergedTree = true).fetchSemanticsNode()
            val results = mutableListOf<TextLayoutResult>()
            words.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            assertEquals("$f: one line", 1, results[0].lineCount)
            assertEquals(f, dp(words.boundsInRoot.center.y), dp(m.boundsInRoot.center.y), 0.5f)
        }
    }

    @Test fun badgeStackedDolbyWithWordsKeepsItsFloor() {
        rule.setContent { SeatCueTheme(Appearance()) { FormatBadge("Dolby Cinema Laser", "DOLBY CINEMA LASER") } }
        val m = rule.onNode(hasContentDescription("Dolby Cinema") and hasAnyAncestor(hasTestTag("ticket-format")), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("mark ${dp(m.size.height.toFloat())} dp", dp(m.size.height.toFloat()) >= 18f - 0.01f)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun chipsHoldTheirContentAtFontScale2() {
        val formats = listOf("DOLBY CINEMA LASER", "DOLBY VISION ATMOS LASER", "DOLBY ATMOS LASER 4K", "HDR BY BARCO")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                SeatCueTheme(Appearance()) { Column(Modifier.width(360.dp)) { formats.forEachIndexed { i, f -> FormatChip(f, false, {}, Modifier.testTag("chip-$i")) } } }
            }
        }
        formats.forEachIndexed { i, f ->
            val chip = rule.onNodeWithTag("chip-$i", useUnmergedTree = true).fetchSemanticsNode()
            assertEquals("$f: chip height", 39f, dp(chip.size.height.toFloat()), 0.01f)
            val words = rule.onNode(hasText(FormatLogos.chipText(f)) and hasAnyAncestor(hasTestTag("chip-$i")), useUnmergedTree = true).fetchSemanticsNode()
            // layout positions and sizes, not boundsInRoot: those are clipped by the chip, which would hide the very overflow this checks
            val wordsLayout = mutableListOf<TextLayoutResult>().also { words.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
            val cap = with(wordsLayout.layoutInput.density) { wordsLayout.layoutInput.style.fontSize.toPx() } * 0.727f
            // the words' box has room above its capitals and below its baseline that is not ink: what must stay inside the chip is capital top to baseline
            listOf("mark" to mark(i, f), "words" to words).forEach { (what, n) ->
                val left = n.positionInRoot.x; val right = left + n.size.width
                val top = if (what == "words") n.positionInRoot.y + wordsLayout.getLineBaseline(0) - cap else n.positionInRoot.y
                val bottom = if (what == "words") n.positionInRoot.y + wordsLayout.getLineBaseline(wordsLayout.lineCount - 1) else n.positionInRoot.y + n.size.height
                val box = chip.boundsInRoot
                assertTrue(
                    "$f: $what ($left, $top, $right, $bottom) outside the chip $box",
                    top >= box.top - 0.5f && bottom <= box.bottom + 0.5f && left >= box.left - 0.5f && right <= box.right + 0.5f,
                )
            }
        }
    }
}
