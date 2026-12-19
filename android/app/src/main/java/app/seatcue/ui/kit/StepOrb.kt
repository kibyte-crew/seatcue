package app.seatcue.ui.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.motion.MotionSpec
import app.seatcue.ui.motion.rememberLoopPhase
import app.seatcue.ui.motion.rememberSlideMotion
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens

enum class StepCtaIcon { Arrow, Check }

internal val OrbSize = 56.dp
private val RingWidth = 4.dp
private val GlowReach = 18.dp   // how far the soft halo feathers out past the orb's edge; < the dock's side padding so it never touches the screen edge

/** What the orb disc is made of: the [stops] it is painted with (one = solid) and the [icon] colour drawn on them. */
internal class OrbFill(val stops: List<Color>, val icon: Color) {
    val brush: Brush get() = if (stops.size == 1) SolidColor(stops[0]) else Brush.horizontalGradient(stops)
}

internal fun orbDisabledDisc(t: SeatCueTokens): Color = lerp(t.bg, t.text, 0.12f)

internal fun orbDisabledFill(t: SeatCueTokens): OrbFill = orbDisabledDisc(t).let { OrbFill(listOf(it), Contrast.ensure(t.muted, it, 3.0)) }

/** The enabled orb: the theme's primary fill, unless that is too close to the disabled disc (Frost dark: a faint 16% white), then the accent. */
internal fun orbEnabledFill(t: SeatCueTokens): OrbFill {
    val off = orbDisabledDisc(t)
    val stops = if (t.primaryStops.all { Contrast.ratio(it, off) >= 3.0 }) t.primaryStops
    else listOf(Contrast.ensure(t.accent, off, 3.0))
    return OrbFill(stops, stops.fold(t.onPrimary) { c, stop -> Contrast.ensure(c, stop) })
}

/**
 * The Create step button (owner pick C): a 56 dp round arrow with the theme's primary fill and a soft halo that breathes (1.25 s each way, reaching 18 dp past the disc; a static 0.5 alpha when motion is off), ringed by step [progress]
 * (0..1). The ring fill animates over the slide's duration with the step slide, or snaps when slide motion is off. Disabled = a dark disc, no halo.
 * [busy] swaps the icon for a spinner. [label] is the accessible name; the caller adds the test tag through [modifier].
 */
@Composable
fun StepOrb(progress: Float, enabled: Boolean, busy: Boolean, icon: StepCtaIcon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val shown = animateFloatAsState(progress, if (rememberSlideMotion()) tween(MotionSpec.TRANSITION) else snap(), label = "orb-ring")
    val ringColor = Contrast.ensure(t.primaryStops.last(), t.bg, 3.0)
    val track = t.accent.copy(alpha = 0.18f)
    val fill = if (enabled) orbEnabledFill(t) else orbDisabledFill(t)
    val iconColor = fill.icon
    // Breathing soft halo while enabled: 0.35 <-> 0.7, 1.25 s each way, ease-in-out; a static 0.5 when motion is off. Read in the draw phase only.
    val glowStatic = (0.5f - 0.35f) / 0.35f
    // The loop only runs while the orb is enabled: a disabled orb draws no halo, so it should not keep ticking.
    val glow = if (enabled) rememberLoopPhase(1250, staticValue = glowStatic, reverse = true) else remember { mutableFloatStateOf(glowStatic) }
    Box(
        modifier.size(OrbSize)
            .then(if (enabled) Modifier.drawBehind {
                val r = size.minDimension / 2
                val outer = r + GlowReach.toPx()
                val a = 0.35f + 0.35f * glow.value
                drawCircle(
                    Brush.radialGradient(
                        r / outer to ringColor.copy(alpha = a), (r + (outer - r) * 0.3f) / outer to ringColor.copy(alpha = a * 0.45f),
                        (r + (outer - r) * 0.6f) / outer to ringColor.copy(alpha = a * 0.15f), 1f to Color.Transparent,
                        center = center, radius = outer,
                    ),
                    outer, center,
                )
            } else Modifier)
            .then(if (enabled) Modifier.shadow(14.dp, CircleShape, ambientColor = t.accent.copy(alpha = 0.6f), spotColor = t.accent.copy(alpha = 0.6f)) else Modifier)
            .clip(CircleShape).background(t.bg)
            .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f) }   // the target: reading the animated value would rebuild the semantics every frame
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(OrbSize)) {
            val w = RingWidth.toPx()
            val arc = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), arc, style = Stroke(w))
            drawArc(if (enabled) ringColor else ringColor.copy(alpha = 0.5f), -90f, 360f * shown.value.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        Box(
            Modifier.padding(RingWidth + 1.dp).size(OrbSize - (RingWidth + 1.dp) * 2).clip(CircleShape)
                .background(fill.brush),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = iconColor, strokeWidth = 2.5.dp)
            else Canvas(Modifier.size(20.dp)) {
                val s = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val p = Path()
                if (icon == StepCtaIcon.Check) {
                    p.moveTo(size.width * 0.12f, size.height * 0.54f); p.lineTo(size.width * 0.40f, size.height * 0.80f); p.lineTo(size.width * 0.88f, size.height * 0.22f)
                } else {
                    p.moveTo(size.width * 0.10f, size.height * 0.5f); p.lineTo(size.width * 0.90f, size.height * 0.5f)
                    p.moveTo(size.width * 0.55f, size.height * 0.15f); p.lineTo(size.width * 0.90f, size.height * 0.5f); p.lineTo(size.width * 0.55f, size.height * 0.85f)
                }
                drawPath(p, iconColor, style = s)
            }
        }
    }
}

/**
 * The bottom strip of a Create step: the [StepOrb] at the end and, while it is disabled, a small hint pill at the start. One dock is drawn above the
 * sliding pages so the ring animates between steps; the hint fades (150 ms) when it appears, goes or changes, with no layout jump.
 */
@Composable
fun StepCtaDock(
    progress: Float, enabled: Boolean, busy: Boolean, icon: StepCtaIcon, label: String, tag: String, hint: String?, onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = LocalSeatCueTokens.current
    val fade = rememberSlideMotion()
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(start = SidePad, end = SidePad, bottom = SidePad)) {
        AnimatedContent(
            if (enabled) null else hint, Modifier.align(Alignment.BottomStart).padding(bottom = 8.dp),
            transitionSpec = {
                if (fade) fadeIn(tween(150)) togetherWith fadeOut(tween(150)) using SizeTransform(clip = false) { _, _ -> snap() }
                else EnterTransition.None togetherWith ExitTransition.None
            },
            label = "cta-hint",
        ) { text ->
            if (text != null) {
                val shape = RoundedCornerShape(12.dp)
                Text(
                    text, color = Contrast.ensure(t.muted, t.bg), fontSize = 12.sp, lineHeight = 15.sp,
                    modifier = Modifier.testTag("cta-hint").widthIn(max = 180.dp).background(t.bg, shape).border(1.dp, t.accent.copy(alpha = 0.12f), shape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        StepOrb(progress, enabled, busy, icon, label, onClick, Modifier.align(Alignment.BottomEnd).testTag(tag))
    }
}
