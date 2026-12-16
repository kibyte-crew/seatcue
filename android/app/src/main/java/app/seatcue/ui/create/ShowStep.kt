package app.seatcue.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)

/** Step 3: watch every matching show, or one show that is already listed. */
@Composable
fun ShowStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val fixed = state.draft.fixedShow
    Column(Modifier.fillMaxWidth()) {
        SelectChip("Any matching show", fixed == null, { vm.chooseShow(null) }, Modifier.fillMaxWidth(), sub = "Watch every show that fits, now and when new ones are listed")
        SectionLabel("Or one show that's already listed")
        when {
            state.listedLoading -> { SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.padding(top = 8.dp).testTag("skeleton")) }
            state.matchingListed.isEmpty() -> Text("No matching shows are listed yet. \"Any matching show\" will catch them when they appear.", color = t.muted, fontSize = 13.sp)
            else -> state.matchingListed.forEach { s ->
                SelectChip(
                    "${s.venueName} · ${s.startsAt.format(WHEN)}", fixed?.sessionId == s.sessionId && fixed.venueCode == s.venueCode,
                    { vm.chooseShow(s) }, Modifier.fillMaxWidth().padding(top = 2.dp), sub = listOf(s.attributes, s.language, s.screen).filter { it.isNotBlank() }.joinToString(" · "),
                )
            }
        }
    }
}
