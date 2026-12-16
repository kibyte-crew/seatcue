package app.seatcue.ui.motion

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Slide-to-open track. Past 80% of the travel on release it calls [onComplete]; otherwise the knob springs back (snaps under
 * reduced motion). While dragging, a glowing trail follows the knob ([glow] false drops the colour glow and keeps a plain
 * [accent] trail, for the high-contrast alarm), with a haptic tick when the knob crosses the commit point.
 */
@Composable
fun GlowTrailKnob(
    onComplete: () -> Unit, accent: Color, text: Color, muted: Color, knobBrush: Brush, onKnob: Color,
    modifier: Modifier = Modifier, glow: Boolean = true, label: String = "Slide to open",
) {
    val knob = 46.dp
    val motion = rememberMotionEnabled()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).background(text.copy(alpha = 0.07f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(27.dp)).padding(4.dp),
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - knob).toPx() }
        var dragged by remember { mutableFloatStateOf(0f) }
        var armed by remember { mutableFloatStateOf(0f) }                     // 1 once past the commit point (for the single tick)
        Text(label, color = muted, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        Box(Modifier.fillMaxWidth().height(46.dp).drawBehind {
            val x = dragged + knob.toPx() / 2f
            if (dragged <= 0f) return@drawBehind
            val tail = if (glow) accent else text
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, tail.copy(alpha = if (glow) 0.45f else 0.35f)), 0f, x),
                size = androidx.compose.ui.geometry.Size(x, size.height),
            )
            if (glow) drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.6f), Color.Transparent), Offset(x, size.height / 2f), 38.dp.toPx()), 38.dp.toPx(), Offset(x, size.height / 2f))
        })
        Box(
            Modifier.offset { IntOffset(dragged.roundToInt(), 0) }.size(knob).clip(CircleShape).background(knobBrush)
                .semantics { contentDescription = label }
                .pointerInput(travel, motion) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragged >= travel * 0.8f) { dragged = travel; onComplete() }
                            else springBack(scope, motion, dragged) { dragged = it }
                            armed = 0f
                        },
                        onDragCancel = { springBack(scope, motion, dragged) { dragged = it }; armed = 0f },
                    ) { _, delta ->
                        dragged = (dragged + delta).coerceIn(0f, travel)
                        val past = if (dragged >= travel * 0.8f) 1f else 0f
                        if (past != armed) { armed = past; if (past == 1f) Haptics.tick(view) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Text("›", color = onKnob, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

private fun springBack(scope: kotlinx.coroutines.CoroutineScope, motion: Boolean, from: Float, set: (Float) -> Unit) {
    if (!motion) { set(0f); return }
    scope.launch { animate(from, 0f, animationSpec = MotionSpec.spring()) { v, _ -> set(v) } }
}
