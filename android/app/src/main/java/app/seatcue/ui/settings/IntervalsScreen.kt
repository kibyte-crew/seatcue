package app.seatcue.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.appGraph
import app.seatcue.data.Intervals
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.RollingNumber
import app.seatcue.ui.theme.LocalSeatCueTokens
import kotlinx.coroutines.launch

private const val SEAT_STEP_MS = 5_000L
private const val SEAT_MAX_MS = 300_000L
private const val SHOW_STEP_MS = 60_000L
private const val SHOW_MAX_MS = 30 * 60_000L

@Composable
fun IntervalsScreen(onBack: () -> Unit) {
    val prefs = LocalContext.current.appGraph.prefs
    val intervals by prefs.intervals.collectAsState(Intervals())
    val scope = rememberCoroutineScope()
    IntervalsContent(intervals, { scope.launch { prefs.setSeatMs(it) } }, { scope.launch { prefs.setStage1Ms(it) } }, onBack)
}

/** The setters clamp to the minimums, and the steppers stop there too; a change applies from the watcher's next poll. */
@Composable
fun IntervalsContent(intervals: Intervals, onSeatMs: (Long) -> Unit, onShowMs: (Long) -> Unit, onBack: () -> Unit) {
    SettingsScaffold("Check intervals", onBack) {
        SettingsCard {
            Stepper(
                "Seat check", "How often a show's seats are checked once it is open. Min 30 s", "seat",
                value = (intervals.seatMs / 1000).toInt(), unit = "s", min = Intervals.MIN_SEAT_MS, max = SEAT_MAX_MS, current = intervals.seatMs,
                step = SEAT_STEP_MS, onChange = onSeatMs,
            )
            Stepper(
                "Show check", "How often we look for new shows while waiting for them to open. Min 5 min", "show",
                value = (intervals.stage1Ms / 60_000).toInt(), unit = "min", min = Intervals.MIN_STAGE1_MS, max = SHOW_MAX_MS, current = intervals.stage1Ms,
                step = SHOW_STEP_MS, onChange = onShowMs,
            )
        }
        Text("Shorter intervals notice a seat sooner, but use more battery and risk BookMyShow slowing the app down.", color = LocalSeatCueTokens.current.muted, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
private fun Stepper(title: String, subtitle: String, tag: String, value: Int, unit: String, min: Long, max: Long, current: Long, step: Long, onChange: (Long) -> Unit) {
    val t = LocalSeatCueTokens.current
    Column {
        RowLabel(title, subtitle, null)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            StepButton("−", "Decrease $title", current - step >= min, Modifier.testTag("$tag-minus")) { onChange(current - step) }
            Row(verticalAlignment = Alignment.Bottom) {
                RollingNumber(value, androidx.compose.ui.text.TextStyle(fontSize = 32.sp), Modifier.testTag("$tag-value"), t.text)
                Text(" $unit", color = t.muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            StepButton("+", "Increase $title", current + step <= max, Modifier.testTag("$tag-plus")) { onChange(current + step) }
        }
    }
}

@Composable
private fun StepButton(label: String, description: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    Text(
        label,
        modifier.alpha(if (enabled) 1f else 0.35f).heightIn(min = 48.dp).clip(CircleShape).background(t.pillSecondaryBg)
            .clickable(enabled, role = Role.Button) { Haptics.tick(view); onClick() }
            .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 20.dp).semantics { contentDescription = description },
        color = t.pillSecondaryText, fontSize = 22.sp,
    )
}
