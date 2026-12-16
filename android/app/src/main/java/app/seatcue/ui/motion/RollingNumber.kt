package app.seatcue.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle

/**
 * A number whose digits roll (slide + fade, 250 ms) to the new value, each digit independently so 39 -> 40 only rolls what changed.
 * Digits are keyed from the right (units stay units as the length changes). Reduced motion: plain text. Screen readers get the
 * whole number as one description.
 */
@Composable
fun RollingNumber(value: Int, style: TextStyle = LocalTextStyle.current, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val text = value.toString()
    if (!rememberMotionEnabled()) {
        Text(text, modifier, color = color, style = style)
        return
    }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, ch ->
            key(text.length - i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val up = targetState > initialState
                        (slideInVertically(tween(MotionSpec.MICRO + 50, easing = MotionSpec.Easing)) { if (up) it else -it } + fadeIn(tween(MotionSpec.MICRO))) togetherWith
                            (slideOutVertically(tween(MotionSpec.MICRO + 50, easing = MotionSpec.Easing)) { if (up) -it else it } + fadeOut(tween(MotionSpec.MICRO / 2)))
                    },
                    label = "digit",
                ) { Text(it.toString(), color = color, style = style) }
            }
        }
    }
}
