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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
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
    knob: Dp = 46.dp, trackHeight: Dp = 54.dp, labelSize: TextUnit = 14.sp, glyphSize: TextUnit = 22.sp, labelStartGap: Dp? = null,
) {
    val motion = rememberMotionEnabled()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    BoxWithConstraints(
        modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(27.dp)).background(text.copy(alpha = 0.07f))
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(27.dp)).padding(4.dp),
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - knob).toPx() }
        var dragged by remember { mutableFloatStateOf(0f) }
        val spring = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
        var armed by remember { mutableFloatStateOf(0f) }                     // 1 once past the commit point (for the single tick)
        // The mock puts the label after the knob (labelStartGap from the knob); the default centres it on the track.
        Text(
            label, color = muted, fontSize = labelSize,
            modifier = if (labelStartGap != null) Modifier.align(Alignment.CenterStart).padding(start = knob + labelStartGap) else Modifier.align(Alignment.Center),
        )
        // Trail and halo are drawn once into fixed brushes (drawWithCache, rebuilt only on size/colour change) and moved with a
        // graphicsLayer translation, so dragging allocates nothing per frame.
        val tail = if (glow) accent else text
        val knobPx = with(LocalDensity.current) { knob.toPx() }
        val haloPx = with(LocalDensity.current) { (knob + 30.dp).toPx() }
        Box(
            Modifier.fillMaxWidth().height(knob).align(Alignment.CenterStart)
                .graphicsLayer { translationX = dragged + knobPx / 2f - size.width; alpha = if (dragged > 0f) 1f else 0f }
                .drawWithCache {
                    val brush = Brush.horizontalGradient(listOf(Color.Transparent, tail.copy(alpha = if (glow) 0.45f else 0.35f)), 0f, size.width)
                    onDrawBehind { drawRect(brush) }
                },
        )
        if (glow) Box(
            Modifier.size(knob + 30.dp).align(Alignment.CenterStart)
                .graphicsLayer { translationX = dragged + knobPx / 2f - haloPx / 2f; alpha = if (dragged > 0f) 1f else 0f }
                .drawWithCache {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.6f), Color.Transparent), c, size.width / 2f)
                    onDrawBehind { drawCircle(brush, size.width / 2f, c) }
                },
        )
        Box(
            Modifier.align(Alignment.CenterStart).offset { IntOffset(dragged.roundToInt(), 0) }.size(knob).clip(CircleShape).background(knobBrush)
                // TalkBack cannot drag: double-tap on the knob does what the full slide does.
                .semantics { contentDescription = label; onClick(label = label) { onComplete(); true } }
                .pointerInput(travel, motion) {
                    detectHorizontalDragGestures(
                        onDragStart = { spring[0]?.cancel() },
                        onDragEnd = {
                            if (dragged >= travel * 0.8f) { dragged = travel; onComplete() }
                            else spring[0] = springBack(scope, motion, dragged) { dragged = it }
                            armed = 0f
                        },
                        onDragCancel = { spring[0] = springBack(scope, motion, dragged) { dragged = it }; armed = 0f },
                    ) { _, delta ->
                        dragged = (dragged + delta).coerceIn(0f, travel)
                        val past = if (dragged >= travel * 0.8f) 1f else 0f
                        if (past != armed) { armed = past; if (past == 1f) Haptics.tick(view) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Text("›", color = onKnob, fontSize = glyphSize, fontWeight = FontWeight.ExtraBold) }
    }
}

private fun springBack(scope: kotlinx.coroutines.CoroutineScope, motion: Boolean, from: Float, set: (Float) -> Unit): kotlinx.coroutines.Job? {
    if (!motion) { set(0f); return null }
    return scope.launch { animate(from, 0f, animationSpec = MotionSpec.spring()) { v, _ -> set(v) } }
}
