package app.seatcue.ui.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.data.Intervals
import app.seatcue.ui.components.GlassSurface
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.LocalSeatCueTokens

private fun every(ms: Long) = if (ms % 60_000 == 0L) "every ${ms / 60_000} min" else "every ${ms / 1000} s"

/** The sentence the alert will be saved as, the Stage 1 "already open" result, and how and how often it will watch. */
@Composable
fun ReviewStep(state: CreateState, intervals: Intervals, ntfyTopic: String?) {
    val t = LocalSeatCueTokens.current
    val d = state.draft
    val spec = d.toSpec()
    Column(Modifier.fillMaxWidth()) {
        GlassSurface(Modifier.fillMaxWidth()) {
            Text(
                spec?.let { ReviewSentence.build(it, d.theatreNames) } ?: "Something is missing: go back and finish the earlier steps.",
                Modifier.padding(16.dp).testTag("review-sentence"), color = t.text, style = MaterialTheme.typography.titleMedium,
            )
        }
        SectionLabel("Right now")
        when (val r = state.review) {
            ReviewCheck.Idle, ReviewCheck.Checking -> SkeletonCard(Modifier.testTag("skeleton"))
            is ReviewCheck.Live -> Text(
                (if (r.shows == 1) "1 show live right now" else "${r.shows} shows live right now") +
                    (state.reviewCoverage?.let { " (${it.checked} of ${it.total} theatre-dates checked)" } ?: ""),
                color = t.accent, fontSize = 16.sp, modifier = Modifier.testTag("review-check"),
            )
            ReviewCheck.None -> Text(
                state.reviewCoverage?.let { "No shows yet in the ${it.checked} theatre-dates checked (of ${it.total}) — we'll keep checking" } ?: "No shows yet, we'll keep checking",
                color = t.text, fontSize = 16.sp, modifier = Modifier.testTag("review-check"),
            )
            ReviewCheck.Failed -> Text("Couldn't check now, we'll keep trying", color = t.warning, fontSize = 16.sp, modifier = Modifier.testTag("review-check"))
        }
        Text("If BookMyShow is down, the alert is saved and keeps checking", Modifier.padding(top = 8.dp), color = t.muted, fontSize = 13.sp)
        SectionLabel("How it watches")
        Text("Looks for shows ${every(intervals.stage1Ms)}" + if (d.watchSeats) " and for seats ${every(intervals.seatMs)} once a show is listed." else ".", color = t.text, fontSize = 14.sp)
        SectionLabel("Alerts")
        Text(
            (if (d.watchSeats) "A loud alarm when matching seats open, then a notification for any later ones" else "A notification when shows are listed") +
                (ntfyTopic?.let { ". Also sent to ntfy topic $it" } ?: "") + ".",
            color = t.text, fontSize = 14.sp,
        )
        if (state.saveFailed) Notice("Couldn't save the alert. Try again.", Modifier.padding(top = 12.dp))
    }
}
