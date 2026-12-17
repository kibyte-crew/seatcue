package app.seatcue.ui.create

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.FormatLogos
import app.seatcue.ui.kit.RadioCard
import app.seatcue.ui.kit.SectionLabel
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN = DateTimeFormatter.ofPattern("EEE d · h:mm a", Locale.ENGLISH)

/** Step 3 (mock "Which show?"): watch every matching show, or one show that is already listed. One radio group across the cards. */
@Composable
fun ShowStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val fixed = state.draft.fixedShow
    RadioCard(
        "Any matching show", "Wait for shows, then watch seats in the earliest 5. Works even before booking opens.", fixed == null,
        { Haptics.tick(view); vm.chooseShow(null) },
    )
    SectionLabel("Or a show already listed")
    when {
        state.listedLoading -> { SkeletonCard(Modifier.testTag("skeleton").padding(horizontal = SidePad)); SkeletonCard(Modifier.padding(start = SidePad, end = SidePad, top = 8.dp).testTag("skeleton")) }
        state.matchingListed.isEmpty() -> Text(
            "No matching shows are listed yet. \"Any matching show\" will catch them when they appear.",
            Modifier.padding(horizontal = SidePad), color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp,
        )
        else -> state.matchingListed.forEach { s ->
            RadioCard(
                "${s.startsAt.format(WHEN)} · ${s.venueName}", listOf(s.screen, FormatLogos.displayName(s.attributes)).filter { it.isNotBlank() }.joinToString(" · "),
                fixed?.sessionId == s.sessionId && fixed.venueCode == s.venueCode, { Haptics.tick(view); vm.chooseShow(s) }, titleMaxLines = 1,
            )
        }
    }
}
