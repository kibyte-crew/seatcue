package app.seatcue.ui.kit

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import org.junit.Assert.assertTrue

/** The height and width, in dp, of the node's touch bounds. */
fun SemanticsNodeInteraction.touchSizeDp(): Pair<Float, Float> = fetchSemanticsNode().touchSizeDp()

private fun SemanticsNode.touchSizeDp(): Pair<Float, Float> {
    val b = touchBoundsInRoot
    val d = layoutInfo.density.density
    return b.height / d to b.width / d
}

/** Asserts the node's touch bounds are at least [min] dp (48 by default) in both dimensions. */
fun SemanticsNodeInteraction.assertTouchTargetAtLeast(min: Float = 48f, label: String = "node"): SemanticsNodeInteraction {
    val (h, w) = touchSizeDp()
    assertTrue("$label touch height $h dp < $min dp", h >= min - 0.05f)
    assertTrue("$label touch width $w dp < $min dp", w >= min - 0.05f)
    return this
}
