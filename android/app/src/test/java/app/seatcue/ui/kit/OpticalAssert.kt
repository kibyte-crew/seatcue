package app.seatcue.ui.kit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals

/** The visible gaps, in dp, between a container's edges and the capitals / baseline of the text inside it. */
data class OpticalGaps(val top: Float, val bottom: Float)

private fun ComposeContentTestRule.first(tag: String): SemanticsNode = onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().fetchSemanticsNode()

private fun ComposeContentTestRule.gaps(container: SemanticsNode, text: SemanticsNode): OpticalGaps {
    val d = density.density
    val results = mutableListOf<TextLayoutResult>()
    text.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
    val layout = results.single()
    val cap = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() } * CapHeightRatio
    val first = layout.getLineBaseline(0)
    val last = layout.getLineBaseline(layout.lineCount - 1)
    // A text tagged outside its opticalCentred modifier has a node as tall as its capitals (so shorter than its layout): its top is the cap top; otherwise the node is the whole text box.
    val trimmed = text.size.height < layout.size.height
    val capTop = if (trimmed) text.positionInRoot.y else text.positionInRoot.y + first - cap
    val baseline = if (trimmed) text.positionInRoot.y + cap + (last - first) else text.positionInRoot.y + last
    return OpticalGaps((capTop - container.positionInRoot.y) / d, (container.positionInRoot.y + container.size.height - baseline) / d)
}

/**
 * The visible gaps of the text tagged [textTag] inside the container tagged [containerTag]: container top to the text's first-line cap top, and its last baseline to
 * the container bottom, from the text's [TextLayoutResult]. The text's node must be the text alone (no padding or background of its own).
 */
fun ComposeContentTestRule.opticalGaps(containerTag: String, textTag: String): OpticalGaps =
    gaps(first(containerTag), first(textTag))

/** [opticalGaps] for the first text showing [text] inside the container tagged [containerTag], for a text with no tag of its own. */
fun ComposeContentTestRule.opticalGapsOfText(containerTag: String, text: String): OpticalGaps {
    val inside: SemanticsMatcher = hasText(text) and hasAnyAncestor(hasTestTag(containerTag))
    return gaps(first(containerTag), onAllNodes(inside, useUnmergedTree = true).onFirst().fetchSemanticsNode())
}

/** Asserts the container's visible top gap (to the capitals) equals its visible bottom gap (from the baseline) within [tolerance] dp (plus one pixel); returns the gaps. */
fun ComposeContentTestRule.assertOpticallyCentred(containerTag: String, textTag: String, tolerance: Float = 0.75f): OpticalGaps =
    opticalGaps(containerTag, textTag).also { assertEven("$textTag in $containerTag", it, tolerance, density.density) }

/** [assertOpticallyCentred] for a text found by its [text] instead of a tag. */
fun ComposeContentTestRule.assertOpticallyCentredText(containerTag: String, text: String, tolerance: Float = 0.75f): OpticalGaps =
    opticalGapsOfText(containerTag, text).also { assertEven("\"$text\" in $containerTag", it, tolerance, density.density) }

/** Asserts the visible gaps are [top] and [bottom] dp, within [tolerance]. */
fun ComposeContentTestRule.assertOpticalGaps(containerTag: String, textTag: String, top: Float, bottom: Float, tolerance: Float = 0.75f) {
    val gaps = opticalGaps(containerTag, textTag)
    assertEquals("$textTag top gap in $containerTag", top, gaps.top, tolerance)
    assertEquals("$textTag bottom gap in $containerTag", bottom, gaps.bottom, tolerance)
}

/** Layout is in whole pixels (the capitals are rounded, a centred box is placed on a whole pixel), so the gaps may differ by a pixel on top of [tolerance]. */
private fun assertEven(what: String, gaps: OpticalGaps, tolerance: Float, density: Float) =
    assertEquals("$what: visible top gap ${gaps.top} dp vs bottom gap ${gaps.bottom} dp", gaps.top, gaps.bottom, tolerance + 1f / density)
