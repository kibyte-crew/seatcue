package app.seatcue.ui.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.MotionSpec
import app.seatcue.ui.motion.rememberMotionEnabled
import app.seatcue.ui.theme.LocalSeatCueTokens

/** A multi- or single-select pill with an optional small [sub] line and "listed" [badge]. 48 dp tall hit area; ticks on select. */
@Composable
fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, sub: String? = null, badge: String? = null, enabled: Boolean = true) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else 0.4f).selectable(selected, enabled, Role.Checkbox) { Haptics.tick(view); onClick() },
        contentAlignment = Alignment.CenterStart,
    ) {
        androidx.compose.foundation.layout.Column(
            Modifier.clip(shape).background(if (selected) t.accent.copy(alpha = 0.22f) else t.pillSecondaryBg)
                .border(1.dp, if (selected) t.accent else t.hairline, shape).padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(label, color = if (selected) t.text else t.pillSecondaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, color = t.muted, fontSize = 11.sp)
            if (badge != null) Text(badge, color = t.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) { content() }

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Text(text, modifier.padding(top = 20.dp, bottom = 6.dp), color = t.muted, style = MaterialTheme.typography.labelLarge)
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Text(text, modifier.padding(vertical = 6.dp), color = t.warning, fontSize = 13.sp)
}

/** The gradient primary action. Disabled: dimmed and inert. */
@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalSeatCueTokens.current
    Box(
        modifier.heightIn(min = 52.dp).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(50)).background(t.primaryBrush)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = t.onPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

/** What the user has chosen so far, as short labels for the strip under the progress bar. */
internal fun summaryChips(d: Draft): List<String> = buildList {
    if (d.hasMovie) add(d.title)
    if (d.languages.isNotEmpty()) add(d.languages.sorted().joinToString("/"))
    if (d.theatres.isNotEmpty()) add(if (d.theatres.size == 1) d.theatres[0].name else "${d.theatres.size} theatres")
    d.format?.let(::add)
    if (d.fixedShow != null) add(d.fixedShow.startsAt.toLocalDate().let { "${it.dayOfMonth}/${it.monthValue}" } + " " + d.fixedShow.startsAt.toLocalTime())
    else if (d.dates.isNotEmpty()) add(datesPhrase(d.dates.map { it.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) }))
    windowPhrase(d.windows)?.let(::add)
}

/** The choices strip: each chip slides and fades in the moment it is chosen (static under reduced motion). */
@Composable
fun SummaryStrip(chips: List<String>, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val motion = rememberMotionEnabled()
    Row(modifier.horizontalScroll(rememberScrollState()).animateContentSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (label in chips) androidx.compose.runtime.key(label) {
            val visible = remember { MutableTransitionState(!motion).apply { targetState = true } }
            AnimatedVisibility(
                visible,
                enter = if (motion) slideInVertically(tween(MotionSpec.MICRO * 2)) { it } + fadeIn(tween(MotionSpec.MICRO * 2)) else EnterTransition.None,
            ) {
                Text(
                    label, Modifier.clip(RoundedCornerShape(50)).background(t.accent.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    color = t.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
        }
    }
}
