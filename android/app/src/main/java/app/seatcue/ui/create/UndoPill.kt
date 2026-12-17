package app.seatcue.ui.create

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.kit.OrbSize
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.motion.rememberSlideMotion
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.delay

/** How long "Cleared N seats · Undo" stays (owner, 5.4.1) and how long it takes to fade in or out. */
internal const val UNDO_MS = 5_000L
internal const val UNDO_FADE_MS = 150

/**
 * The pill after "Clear": "Cleared 14 seats · Undo", at the bottom start, on the band of the step button (the button is at the end, so it never sits
 * on it: the pill gets only the space left of the button). It fades in and out in 150 ms (not at all under Reduced motion) and calls [onTimeout] after
 * 5 s, or the longer time the user's accessibility settings ask for; [cleared] changing (a new Clear) restarts the time, null hides it.
 *
 * For TalkBack, as Home's Material snackbar: the pill is a polite live region, and when touch exploration is on the focus moves to Undo as
 * the pill appears (the Clear button it was on has just gone, and the pill comes last in the reading order).
 */
@Composable
internal fun UndoPill(cleared: ClearedMarks?, onUndo: () -> Unit, onTimeout: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val fade = rememberSlideMotion()
    val context = LocalContext.current
    val timeout = LocalAccessibilityManager.current
        ?.calculateRecommendedTimeoutMillis(UNDO_MS, containsIcons = false, containsText = true, containsControls = true) ?: UNDO_MS
    // what the pill said last, so it can finish fading out after the state has gone
    var lastCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(cleared) {
        if (cleared == null) return@LaunchedEffect
        lastCount = cleared.marks.size
        delay(timeout); onTimeout()
    }
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(start = SidePad, end = SidePad + OrbSize + 12.dp, bottom = SidePad + (OrbSize - 48.dp) / 2),
        contentAlignment = Alignment.BottomStart,
    ) {
        AnimatedVisibility(
            visible = cleared != null,
            enter = if (fade) fadeIn(tween(UNDO_FADE_MS)) else EnterTransition.None,
            exit = if (fade) fadeOut(tween(UNDO_FADE_MS)) else ExitTransition.None,
        ) {
            val n = cleared?.marks?.size ?: lastCount
            val seats = "$n ${if (n == 1) "seat" else "seats"}"
            val undoFocus = remember { FocusRequester() }
            LaunchedEffect(cleared) { if (cleared != null && context.touchExplorationOn()) undoFocus.requestFocus() }
            val shape = RoundedCornerShape(24.dp)
            Row(
                Modifier.testTag("undo-pill").semantics { liveRegion = LiveRegionMode.Polite }
                    .heightIn(min = 48.dp).background(t.bg, shape).border(1.dp, t.accent.copy(alpha = 0.12f), shape).padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // "Undo" is measured first and whole: with large text it is the sentence that wraps
                Text("Cleared $seats · ", Modifier.weight(1f, fill = false), color = Contrast.ensure(t.muted, t.bg), fontSize = 12.sp, maxLines = 2)
                Box(
                    // canFocus: a clickable takes focus only from a keyboard, and TalkBack is in touch mode
                    Modifier.testTag("undo-clear").heightIn(min = 48.dp).focusRequester(undoFocus).focusProperties { canFocus = true }.clickable(role = Role.Button, onClick = onUndo).padding(horizontal = 14.dp)
                        .semantics { contentDescription = "Undo clearing $seats" },
                    contentAlignment = Alignment.Center,
                ) { Text("Undo", color = Contrast.ensure(t.accent, t.bg), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
    }
}

/** TalkBack, not just any accessibility service (a password manager or keyboard helper is "enabled" too and must not have the focus moved). */
private fun Context.touchExplorationOn() = (getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true
