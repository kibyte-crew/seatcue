package app.seatcue.ui.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.Theatre
import app.seatcue.core.model.TimeWindow
import app.seatcue.ui.motion.Haptics
import app.seatcue.ui.motion.RollingNumber
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val SHOWN_WITHOUT_SEARCH = 30
private val DATE_FORMAT = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** Step 2: theatres, the format chips they offer, dates and times of day. */
@Composable
fun TheatresStep(state: CreateState, vm: CreateViewModel, today: LocalDate) {
    val t = LocalSeatCueTokens.current
    val d = state.draft
    Column(Modifier.fillMaxWidth()) {
        if (state.theatresFromSearch) Notice("BookMyShow's cinema list couldn't be read, so these theatres come from search. Type a theatre's name to find it.")
        OutlinedTextField(
            state.theatreQuery, vm::setTheatreQuery, Modifier.fillMaxWidth().testTag("theatre-search"), singleLine = true,
            label = { Text("Search theatres") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        when {
            state.theatresLoading -> { SkeletonCard(Modifier.padding(top = 8.dp).testTag("skeleton")); SkeletonCard(Modifier.padding(top = 8.dp).testTag("skeleton")) }
            state.theatresFailed -> Notice("Couldn't load the theatres. Go back and try again in a moment.")
            else -> {
                val selected = d.theatres
                val rest = state.filteredTheatres.filter { c -> selected.none { it.code == c.code } }
                    .let { if (state.theatreQuery.isBlank()) it.take(SHOWN_WITHOUT_SEARCH) else it }
                val shown = if (state.theatreQuery.isBlank()) selected + rest else state.filteredTheatres
                shown.forEach { th -> TheatreRow(th, th.code in selected.map { it.code }, state.formats[th.code], vm) }
                if (state.theatreQuery.isBlank() && state.theatres.size > shown.size) Text("Search to narrow ${state.theatres.size} theatres", color = t.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (d.theatres.isNotEmpty()) {
            SectionLabel("Format")
            ChipFlow {
                SelectChip("Any", d.format == null, { vm.selectFormat(null) })
                state.formatChips.forEach { chip ->
                    FormatChipView(chip.label, chip.venueCodes.size, d.theatres.size, d.format == chip.label, state.isListed(chip.label), state.listedCoverage) { vm.selectFormat(chip.label) }
                }
            }
            state.listedCoverage?.let { Text("Listings checked for ${it.checked} of ${it.total} theatre-dates, so some formats may be listed that we haven't seen.", color = t.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
            if (state.draft.theatres.any { state.formats[it.code] is TheatreFormats.Loading }) SkeletonCard(Modifier.padding(top = 8.dp).testTag("skeleton"))
        }
        SectionLabel("Dates")
        ChipFlow {
            dateOptions(today).forEach { date ->
                SelectChip(date.format(DATE_FORMAT), date in d.dates, { vm.toggleDate(date) }, sub = dateLabel(date, state.releaseDate))
            }
        }
        SectionLabel("Time of day")
        ChipFlow {
            SelectChip("Any", d.timeChips.isEmpty(), { vm.toggleTimeChip(TimeChip.ANY) })
            listOf(TimeChip.MORNING to "Morning", TimeChip.AFTERNOON to "Afternoon", TimeChip.EVENING to "Evening", TimeChip.NIGHT to "Night", TimeChip.CUSTOM to "Custom").forEach { (chip, label) ->
                SelectChip(label, chip in d.timeChips, { vm.toggleTimeChip(chip) })
            }
        }
        val custom = d.custom
        if (TimeChip.CUSTOM in d.timeChips && custom != null) CustomWindow(custom, vm::setCustomWindow)
    }
}

@Composable
private fun TheatreRow(theatre: Theatre, selected: Boolean, formats: TheatreFormats?, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        SelectChip(theatre.name, selected, { vm.toggleTheatre(theatre.code) }, Modifier.fillMaxWidth(), sub = theatre.address.takeIf { it.isNotBlank() })
        if (selected) when (formats) {
            is TheatreFormats.Ready -> Text(
                if (formats.formats.isEmpty()) "No special formats listed" else formats.formats.sorted().joinToString(" · "),
                Modifier.padding(start = 14.dp, bottom = 4.dp), color = t.muted, fontSize = 12.sp,
            )
            TheatreFormats.Unavailable -> Text("Formats unavailable", Modifier.padding(start = 14.dp, bottom = 4.dp), color = t.warning, fontSize = 12.sp)
            else -> Text("Looking up formats…", Modifier.padding(start = 14.dp, bottom = 4.dp), color = t.muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FormatChipView(label: String, n: Int, m: Int, selected: Boolean, listed: Boolean, coverage: Coverage?, onClick: () -> Unit) =
    SelectChip(label, selected, onClick, badge = if (listed) "Listed for this movie" + (coverage?.let { " (checked ${it.checked} of ${it.total})" } ?: "") else null, sub = "$n of $m ${if (m == 1) "theatre" else "theatres"}")

@Composable
private fun CustomWindow(w: TimeWindow, onChange: (TimeWindow) -> Unit) {
    Column(Modifier.padding(top = 4.dp)) {
        StepperRow("From", w.from ?: LocalTime.of(18, 0)) { onChange(TimeWindow(it, w.to)) }
        StepperRow("To", w.to ?: LocalTime.of(21, 0)) { onChange(TimeWindow(w.from, it)) }
    }
}

@Composable
private fun StepperRow(label: String, time: LocalTime, onChange: (LocalTime) -> Unit) {
    val t = LocalSeatCueTokens.current
    val view = LocalView.current
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = t.muted, modifier = Modifier.padding(end = 4.dp))
        SelectChip("−", false, { onChange(time.minusMinutes(30)) })
        Text(time.format(CLOCK), color = t.text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        SelectChip("+", false, { onChange(time.plusMinutes(30)) })
    }
}
