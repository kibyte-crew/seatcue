package app.seatcue.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import android.graphics.Region
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.seatcue.data.Appearance
import app.seatcue.data.Motion
import app.seatcue.testutil.NoAnimationsRule
import app.seatcue.testutil.SeatCueTestRunner
import app.seatcue.ui.theme.SeatCueTheme
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(SeatCueTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShowTicketTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoAnimationsRule()).around(compose)

    // Saturday 13 Dec 2025, 7:30 PM in the theatre's zone (IST).
    private val start = LocalDateTime.of(2025, 12, 13, 19, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant()
    private fun at(before: Duration) = start.minus(before)

    @Test fun startsInLabelRules() {
        assertEquals("in 30 min", startsInLabel(start, at(Duration.ofMinutes(30))))
        assertEquals("in 59 min", startsInLabel(start, at(Duration.ofMinutes(59))))
        assertEquals("in 2 h", startsInLabel(start, at(Duration.ofMinutes(170))))
        assertEquals("in 23 h", startsInLabel(start, at(Duration.ofHours(23).plusMinutes(59))))
        assertNull(startsInLabel(start, at(Duration.ofHours(24))))
        assertNull(startsInLabel(start, start.plus(Duration.ofMinutes(5))))
    }

    @Test fun startsInLabelWithUnalignedNow() {
        val b = at(Duration.ofMinutes(30))
        assertEquals("in 30 min", startsInLabel(start, b.plusMillis(4)))
        assertEquals("in 30 min", startsInLabel(start, b.plusSeconds(30)))
        val h = at(Duration.ofHours(2))
        assertEquals("in 2 h", startsInLabel(start, h.plusMillis(4)))
        assertEquals("in 2 h", startsInLabel(start, h.plusSeconds(30)))
    }

    @Test fun noZeroMinuteLabel() {
        // Every instant up to the start reads as at least a minute (never "in 0 min"); from the start on, no tag.
        for (sec in 1L until 180L) assertTrue("in 0 min at -${sec}s", startsInLabel(start, start.minusSeconds(sec))!!.let { it != "in 0 min" })
        assertEquals("in 1 min", startsInLabel(start, start.minusMillis(1)))
        assertEquals("in 1 min", startsInLabel(start, at(Duration.ofSeconds(30))))
        assertNull(startsInLabel(start, start))
        assertEquals("in 1 min", startsInLabel(start, at(Duration.ofMinutes(1)).plusSeconds(20)))
    }

    @Test fun ticketFormatIsAttributesThenEditionThenNull() {
        fun s(attr: String, ed: String) = app.seatcue.core.model.Show("V", "n", "d", "s", "e", "t", ed, "l", attr, "sc", LocalDateTime.of(2025, 12, 13, 19, 30))
        assertEquals("DOLBY CINEMA", s("DOLBY CINEMA", "2D").ticketFormat())
        assertEquals("2D", s("", "2D").ticketFormat())
        assertNull(s("", " ").ticketFormat())
    }

    private fun show(now: Instant = at(Duration.ofMinutes(170)), format: String? = "DOLBY CINEMA", fontScale: Float = 1f, width: Int? = null) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                ShowTicket(start, "ALLU Kokapet", "Screen 1", format, { now }, if (width != null) Modifier.width(width.dp) else Modifier)
            }
        }
    }

    private fun text(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

    @Test fun ticketShowsTimeDateVenueScreenFormat() {
        show()
        text("ticket-time").assertTextEquals("7:30 PM")
        text("ticket-date").assertTextEquals("Sat 13 Dec")
        text("ticket-tag").assertTextEquals("in 2 h")
        text("ticket-venue").assertTextEquals("ALLU Kokapet")
        text("ticket-screen").assertTextEquals("Screen 1")
        text("ticket-format").assertExists()
    }

    @Test fun unknownFormatIsATextBadgeAndNoFormatIsNoBadge() {
        show(format = "Laser 4K")
        text("ticket-format").assertTextEquals("Laser 4K")
    }

    @Test fun ticketFormatBadgeShowsLogoAndName() {
        show(format = "HDR BY BARCO")
        text("ticket-format").assertExists()
        compose.onNode(hasContentDescription("Barco") and hasAnyAncestor(hasTestTag("ticket-format")), useUnmergedTree = true).assertExists()
        text("ticket-format-text").assertTextEquals("HDR")
    }

    @Test fun ticketFormatBadgeOfAPureBrandIsLogoOnly() {
        show(format = "IMAX")
        compose.onNode(hasContentDescription("IMAX") and hasAnyAncestor(hasTestTag("ticket-format")), useUnmergedTree = true).assertExists()
        text("ticket-format-text").assertDoesNotExist()
    }

    @Test fun ticketFormatBadgeOfAnUnknownFormatIsItsFullText() {
        show(format = "EPIQ")
        text("ticket-format").assertTextEquals("EPIQ")
    }

    @Test fun noFormatNoBadge() {
        show(format = null)
        text("ticket-format").assertDoesNotExist()
    }

    @Test fun noTagWhenFarOrStarted() {
        show(now = at(Duration.ofHours(30)))
        text("ticket-tag").assertDoesNotExist()
    }

    @Test fun ticketVenueHasPinIcon() {
        show()
        text("ticket-pin").assertExists()
    }

    @Test fun ticketTimeNeverWraps() {
        show(fontScale = 1.5f, width = 360)
        // The time is one line that fits (it shrinks instead of wrapping or overflowing).
        val r = mutableListOf<TextLayoutResult>()
        text("ticket-time").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
        assertTrue("time wrapped (${r.single().lineCount} lines) or overflows", r.single().lineCount == 1 && !r.single().didOverflowWidth)
        text("ticket-time").assertTextEquals("7:30 PM")
    }

    @Test fun stubIsThirtyPercentOfTheTicket() {
        show(width = 318)
        val ticket = text("ticket").fetchSemanticsNode().boundsInRoot.width
        val stub = text("ticket-stub").fetchSemanticsNode().boundsInRoot.width
        assertEquals(0.30f, stub / ticket, 0.01f)
    }

    @Test fun perforationDotsStayBetweenTheNotchesEvenlySpaced() {
        for (h in listOf(60f, 75f, 88.5f, 100f, 123f, 160f, 190.3f, 220f)) {
            val ys = perforationDots(h, 7f, 2.5f, 5f, 4f)
            assertTrue("$h: count ${ys.size}", ys.size >= 2)
            assertTrue("$h: first dot ${ys.first() - 1.25f} above the span", ys.first() - 1.25f >= 11f - 0.001f)
            assertTrue("$h: last dot ${ys.last() + 1.25f} below the span", ys.last() + 1.25f <= h - 11f + 0.001f)
            val pitch = ys.zipWithNext { a, b -> b - a }
            assertTrue("$h: uneven $pitch", pitch.max() - pitch.min() <= 0.5f)
            assertEquals("$h: full dot at each end", h - 11f - 1.25f, ys.last(), 0.001f)
        }
    }

    @Test fun stubTextIsNeverClippedAtLargeFontScales() {
        // The widest stub content at a 360 dp phone (card inner width 318 dp): "10:30 PM", "Mon 21 Dec" and "in 5 h".
        val late = LocalDateTime.of(2026, 12, 21, 22, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant()
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    ShowTicket(late, "ALLU Kokapet", "Screen 1", null, { late.minus(Duration.ofMinutes(5 * 60 + 20)) }, Modifier.width(318.dp))
                }
            }
        }
        for (s in listOf(1f, 1.3f, 1.5f)) {
            compose.runOnIdle { scale = s }
            compose.waitForIdle()
            val stub = text("ticket-stub").fetchSemanticsNode().boundsInRoot
            for (tag in listOf("ticket-time", "ticket-date", "ticket-tag")) {
                val node = text(tag).fetchSemanticsNode()
                val b = node.boundsInRoot
                assertTrue("$tag x$s outside the stub: $b in $stub", b.left >= stub.left - 0.5f && b.right <= stub.right + 0.5f && b.top >= stub.top - 0.5f && b.bottom <= stub.bottom + 0.5f)
                val r = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
                assertTrue("$tag x$s overflows its width", !r.single().didOverflowWidth)
                assertTrue("$tag x$s ellipsized", (0 until r.single().lineCount).none { r.single().isLineEllipsized(it) })
            }
            text("ticket-time").assertTextEquals("10:30 PM")
            text("ticket-date").assertTextEquals("Mon 21 Dec")
            text("ticket-tag").assertTextEquals("in 5 h")
        }
    }

    @Test fun stubFitFactorsStepSixPercentToExactlyTheFloor() {
        val f = stubFitFactors().toList()
        assertEquals(1f, f.first(), 0f)
        assertEquals(0.94f, f[1], 0.0001f)
        assertEquals(0.6f, f.last(), 0f)
        assertEquals(1, f.count { it <= 0.6f })
        assertTrue(f.zipWithNext().all { (a, b) -> b < a })
    }

    @Test fun stubTimeGrowsBackWhenThereIsRoomAgain() {
        var w by mutableFloatStateOf(220f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                    ShowTicket(start, "ALLU Kokapet", "Screen 1", null, { at(Duration.ofHours(30)) }, Modifier.width(w.dp))
                }
            }
        }
        fun size(): Float {
            val r = mutableListOf<TextLayoutResult>()
            text("ticket-time").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
            return r.single().layoutInput.style.fontSize.value
        }
        val narrow = size()
        compose.runOnIdle { w = 318f }
        compose.waitForIdle()
        assertTrue("grew back from $narrow to ${size()}", size() > narrow)
    }

    @Test fun formatBadgeSurvivesANaturalSizeParent() {
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                androidx.compose.foundation.layout.Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                    FormatBadge("HDR", "HDR BY BARCO")
                    FormatBadge("IMAX", "IMAX")
                }
            }
        }
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag("ticket-format"), useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun formatBadgeWordsKeepTheThemeTextStyle() {
        compose.setContent {
            SeatCueTheme(Appearance(animations = Motion.REDUCED)) {
                androidx.compose.material3.MaterialTheme(typography = androidx.compose.material3.Typography(bodyLarge = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif))) {
                    FormatBadge("HDR", "HDR BY BARCO")
                }
            }
        }
        val r = mutableListOf<TextLayoutResult>()
        text("ticket-format-text").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
        assertEquals(androidx.compose.ui.text.font.FontFamily.Serif, r.single().layoutInput.style.fontFamily)
        assertEquals(androidx.compose.ui.text.style.LineHeightStyle.Trim.Both, r.single().layoutInput.style.lineHeightStyle?.trim)
    }

    @Test fun ticketOneTalkBackDescription() {
        show()
        val d = compose.onNodeWithTag("ticket").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertEquals(listOf("7:30 PM, Saturday 13 December, in 2 hours, ALLU Kokapet, Screen 1, Dolby Cinema"), d)
    }

    private fun ticketOutline() = TicketShape(dividerX = 90f, notchRadius = 7f, corner = 12f, fillet = 3.5f)
        .createOutline(Size(300f, 100f), LayoutDirection.Ltr, Density(1f))

    @Test fun ticketShapeIsGenericPathSpanningTheTicket() {
        val outline = ticketOutline()
        assertTrue(outline is Outline.Generic)
        val b = (outline as Outline.Generic).path.getBounds()
        assertEquals(listOf(0f, 0f, 300f, 100f), listOf(b.left, b.top, b.right, b.bottom).map { Math.round(it).toFloat() })
    }

    @Test fun ticketShapeNotchesAreCutOut() {
        val path = (ticketOutline() as Outline.Generic).path.asAndroidPath()
        val region = Region().apply { setPath(path, Region(0, 0, 300, 100)) }
        assertTrue("top notch is cut", !region.contains(90, 2))
        assertTrue("bottom notch is cut", !region.contains(90, 98))
        assertTrue("body is solid", region.contains(20, 50))
        assertTrue("divider middle is solid", region.contains(90, 50))
    }

    @Test fun frameCutsTheNotchAtTheStubEdgeInTheFirstFrame() {
        show()
        val stubRight = text("ticket-stub").fetchSemanticsNode().boundsInRoot.right
        val ticket = compose.onNodeWithTag("ticket").fetchSemanticsNode().boundsInRoot
        val img = compose.onNodeWithTag("ticket").captureToImage().toPixelMap()
        val density = compose.density.density
        val dividerPx = stubRight - ticket.left
        // The capture is opaque: a cut-out shows the backdrop, i.e. the colour outside the rounded corner at (0, 0).
        val backdrop = img[0, 0]
        fun at(x: Float) = img[x.toInt(), 1]
        assertEquals("notch cut at stub edge", backdrop, at(dividerPx))
        assertEquals("notch cut 0.5 dp to the left", backdrop, at(dividerPx - 0.5f * density))
        assertTrue("body drawn right of the notch", at(dividerPx + 12f * density) != backdrop)
        assertTrue("body drawn left of the notch", at(dividerPx - 12f * density) != backdrop)
    }

    @Test fun ticketNotchIsAHalfCircleOfTheGivenRadius() {
        val path = (ticketOutline() as Outline.Generic).path.asAndroidPath()
        val region = Region().apply { setPath(path, Region(0, 0, 300, 100)) }
        assertTrue("inside the circle at its depth", !region.contains(90, 6))
        assertTrue("just below the circle is solid", region.contains(90, 9))
        assertTrue("bottom notch mirrors it", !region.contains(90, 93) && region.contains(90, 90))
        assertTrue("wide of the fillet is solid at the edge", region.contains(90 - 12, 1) && region.contains(90 + 12, 1))
    }

    @Test fun ticketNotchRadiusIsCappedAtAQuarterOfTheHeight() {
        assertEquals(7f, effectiveNotchRadius(7f, 100f), 0f)
        assertEquals(5f, effectiveNotchRadius(7f, 20f), 0f)
        val bounds = ticketPath(Size(300f, 20f), 90f, 7f, 3.5f, 12f).getBounds()
        assertEquals(listOf(0f, 0f, 300f, 20f), listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).map { Math.round(it).toFloat() })
    }

    private fun sharpestTurn(shape: TicketShape): Double {
        val path = (shape.createOutline(Size(300f, 100f), LayoutDirection.Ltr, Density(1f)) as Outline.Generic).path.asAndroidPath()
        val measure = android.graphics.PathMeasure(path, true)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        var prev = 0.0
        var worst = 0.0
        var d = 0f
        while (d <= measure.length) {
            measure.getPosTan(d, pos, tan)
            val a = Math.toDegrees(kotlin.math.atan2(tan[1].toDouble(), tan[0].toDouble()))
            if (d > 0f) worst = maxOf(worst, Math.abs(((a - prev + 540) % 360) - 180))
            prev = a
            d += 0.25f
        }
        return worst
    }

    @Test fun ticketOutlineHasNoSharpPointWhereTheNotchMeetsTheEdge() {
        // A fillet of r turns by step / r radians per step (4.1 degrees at r = 3.5, step = 0.25); a sharp 90 degree corner turns all at once.
        val rounded = sharpestTurn(TicketShape(dividerX = 90f, notchRadius = 7f, corner = 12f, fillet = 3.5f))
        assertTrue("sharpest turn per step: $rounded degrees", rounded < 8.0)
        assertTrue("without the fillet the join is sharp", sharpestTurn(TicketShape(dividerX = 90f, notchRadius = 7f, corner = 12f, fillet = 0f)) > 45.0)
    }

    /** Badge top to the first row's visible top, and the last row's baseline to the badge bottom, in dp. */
    private fun badgeInkGaps(width: Int, raw: String): Triple<Float, Float, Int> {
        compose.setContent { SeatCueTheme(Appearance(animations = Motion.REDUCED)) { Box(Modifier.width(width.dp)) { FormatBadge(FormatLogos.displayName(raw), raw) } } }
        val d = compose.density.density
        val badge = text("ticket-format").fetchSemanticsNode()
        val badgeTop = badge.positionInRoot.y
        val mark = text("ticket-format-mark").fetchSemanticsNode()
        val markInkTop = mark.positionInRoot.y + FormatLogos.capTopOf(raw) * mark.size.height
        val words = text("ticket-format-text").fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        words.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        val wordsCapTop = words.positionInRoot.y + layout.getLineBaseline(0) - 11.5f * 0.727f * compose.density.fontScale * d
        val wordsBaseline = words.positionInRoot.y + layout.getLineBaseline(layout.lineCount - 1)
        val top = (minOf(markInkTop, wordsCapTop) - badgeTop) / d
        val bottom = (badgeTop + badge.size.height - wordsBaseline) / d
        return Triple(top, bottom, layout.lineCount)
    }

    @Test fun twoRowFormatBadgeHasEqualInkGapsAboveAndBelow() {
        val (top, bottom, lines) = badgeInkGaps(110, "DOLBY ATMOS BARCO FLAGSHIP")
        val mark = text("ticket-format-mark").fetchSemanticsNode().positionInRoot.y
        val words = text("ticket-format-text").fetchSemanticsNode().positionInRoot.y
        assertTrue("logo row above the words row (mark $mark, words $words)", words > mark)
        assertEquals("top gap $top vs bottom gap $bottom ($lines lines)", top, bottom, 0.75f)
        assertEquals(7f, top, 0.75f)
    }

    @Test fun oneRowFormatBadgeHasEqualInkGapsAboveAndBelow() {
        val (top, bottom, _) = badgeInkGaps(360, "DOLBY ATMOS BARCO FLAGSHIP")
        val mark = text("ticket-format-mark").fetchSemanticsNode().positionInRoot.y
        val words = text("ticket-format-text").fetchSemanticsNode()
        assertTrue("one row: the words start beside the logo", words.positionInRoot.y < mark + text("ticket-format-mark").fetchSemanticsNode().size.height)
        assertEquals("top gap $top vs bottom gap $bottom", top, bottom, 0.75f)
        assertEquals(7f, top, 0.75f)
    }
}
