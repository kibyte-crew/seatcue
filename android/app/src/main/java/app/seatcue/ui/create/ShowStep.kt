package app.seatcue.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.watch.WatchEngine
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

/** The help line under "Any matching show"; the cap is the real one the watcher applies. */
internal fun showAnyHelp() = "Wait for shows, then watch seats in the earliest ${WatchEngine.MAX_WATCHED}. Works even before booking opens."

/** Short venue for a show card: the part before ":" without the generic words, then the first word after it ("ALLU Cinemas: Kokapet" -> "ALLU Kokapet"). */
internal fun venueLabel(name: String): String {
    if (!name.contains(':')) return name
    val head = name.substringBefore(':').split(WHITESPACE).filter { it.isNotEmpty() && it.lowercase() !in GENERIC_VENUE_WORDS }.joinToString(" ")
    val place = name.substringAfter(':').trim().split(WHITESPACE).firstOrNull().orEmpty().trimEnd(',', ';', '.', '-')
    return listOf(head, place).filter { it.isNotEmpty() }.joinToString(" ")
}

private val WHITESPACE = Regex("\\s+")
private val GENERIC_VENUE_WORDS = setOf("cinemas", "cinema", "cineplex", "multiplex", "theatre", "theatres")
private val LEADING_NUMBER = Regex("^\\s*\\d+\\s*:\\s*")

/** A screen name for display: no leading "<digits>:", all-caps words in title case, known acronyms (IMAX, 4DX) as they are ("3:CHANDRAKALA" -> "Chandrakala"). */
internal fun screenLabel(name: String): String =
    name.replace(LEADING_NUMBER, "").trim().split(WHITESPACE).joinToString(" ") { w ->
        when {
            FormatLogos.forFormat(w) != null -> FormatLogos.displayName(w)
            w.length > 1 && w.all { it.isLetter() && it.isUpperCase() } -> w.lowercase().replaceFirstChar { it.uppercase() }
            else -> w
        }
    }

/** Step 3 (mock "Which show?"): watch every matching show, or one show that is already listed. One radio group across the cards. */
@Composable
fun ShowStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val fixed = state.draft.fixedShow
    RadioCard(
        "Any matching show", showAnyHelp(), fixed == null,
        { Haptics.tick(view); vm.chooseShow(null) },
    )
    SectionLabel("Or a show already listed")
    when {
        state.listedLoading -> { SkeletonCard(Modifier.testTag("skeleton").padding(horizontal = SidePad)); SkeletonCard(Modifier.padding(start = SidePad, end = SidePad, top = 8.dp).testTag("skeleton")) }
        state.listedFailed -> Column(Modifier.padding(horizontal = SidePad)) {
            Text("Couldn't check listed shows", color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp, modifier = Modifier.testTag("listed-failed"))
            Text(
                "Retry", Modifier.testTag("listed-retry").clickable(role = Role.Button, onClick = vm::retryListed).padding(top = 6.dp, bottom = 12.dp, end = 24.dp),
                color = Contrast.ensure(t.accent, t.bg), fontSize = 16.sp, fontWeight = FontWeight.Bold,
            )
        }
        state.matchingListed.isEmpty() -> Text(
            "No matching shows are listed yet. \"Any matching show\" will catch them when they appear.",
            Modifier.padding(horizontal = SidePad), color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp,
        )
        else -> state.matchingListed.forEach { s ->
            RadioCard(
                "${s.startsAt.format(WHEN)} · ${venueLabel(s.venueName)}", listOf(screenLabel(s.screen), FormatLogos.displayName(s.attributes)).filter { it.isNotBlank() }.joinToString(" · "),
                fixed?.sessionId == s.sessionId && fixed.venueCode == s.venueCode, { Haptics.tick(view); vm.chooseShow(s) }, titleMaxLines = 1,
            )
        }
    }
    if (state.listedPartial && !state.listedLoading) {
        Text(
            "Some theatres couldn't be checked", Modifier.padding(start = SidePad, end = SidePad, top = 4.dp).testTag("listed-partial"),
            color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp,
        )
    }
}
