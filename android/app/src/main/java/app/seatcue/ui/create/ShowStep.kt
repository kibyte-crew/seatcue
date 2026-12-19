package app.seatcue.ui.create

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.seatcue.ui.components.THEATRE_ZONE
import app.seatcue.ui.components.ShowTicket
import app.seatcue.ui.components.ticketFormat
import app.seatcue.ui.kit.StateMessage
import app.seatcue.ui.kit.icons.SymbolIcons
import java.time.Instant
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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

private val STUB_BASE = 148.dp

/** Step 3 (mock "Which show?"): watch every matching show, or one show that is already listed. One radio group across the cards. */
@Composable
fun ShowStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    val fixed = state.draft.fixedShow
    // One stub width for every ticket here (fits "12:05 PM" at 26 sp); it grows with the font scale, up to 1.3x, like the text inside it.
    val stubWidth = (STUB_BASE * LocalDensity.current.fontScale.coerceIn(1f, 1.3f))
    RadioCard(
        "Any matching show", showAnyHelp(), fixed == null,
        { Haptics.tick(view); vm.chooseShow(null) }, badge = "Recommended",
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
        state.matchingListed.isEmpty() -> StateMessage(SymbolIcons.CalendarClock, "No shows listed yet", "Any matching show will catch them the moment they appear.")
        else -> state.matchingListed.forEach { s ->
            val picked = fixed?.sessionId == s.sessionId && fixed.venueCode == s.venueCode
            Box(
                Modifier.padding(start = SidePad, end = SidePad, bottom = 14.dp).testTag("show-option")
                    .clickable(role = Role.RadioButton, onClick = { Haptics.tick(view); vm.chooseShow(s) }).semantics { selected = picked },
            ) {
                ShowTicket(s.startsAt.atZone(THEATRE_ZONE).toInstant(), s.venueName, s.screen, s.ticketFormat(), { Instant.now() }, selected = picked, fixedStubWidth = stubWidth)
                if (picked) Box(
                    Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(22.dp).background(Contrast.ensure(t.text, t.bg), CircleShape).testTag("show-tick"),
                    contentAlignment = Alignment.Center,
                ) { Icon(SymbolIcons.Check, null, tint = t.bg, modifier = Modifier.size(15.dp)) }
            }
        }
    }
    if (state.listedPartial && !state.listedLoading) {
        Text(
            "Some theatres couldn't be checked", Modifier.padding(start = SidePad, end = SidePad, top = 4.dp).testTag("listed-partial"),
            color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp,
        )
    }
}
