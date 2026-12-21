package app.seatcue.ui.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.Theatre
import app.seatcue.core.model.TimeWindow
import app.seatcue.core.bms.TheatreMark
import app.seatcue.ui.components.FormatLogos
import app.seatcue.ui.components.FormatMark
import app.seatcue.ui.components.FormatMarkAtHeight
import app.seatcue.ui.components.capHeightOf
import app.seatcue.ui.components.TheatreLogo
import app.seatcue.ui.kit.CheckRow
import app.seatcue.ui.kit.HairlineCard
import app.seatcue.ui.kit.MockChipHeight
import app.seatcue.ui.kit.MockChip
import app.seatcue.ui.kit.SearchField
import app.seatcue.ui.kit.SectionLabel
import app.seatcue.ui.kit.chipTextColor
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val SidePad = 21.dp
private const val FIRST_DATES = 7
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/**
 * Step 2 content: the theatre search with its dropdown of every theatre in the city (a lazy list, composed only while the field is
 * focused), the chosen theatres as check rows, then the format, date and time-window chips.
 */
@Composable
fun TheatresStep(state: CreateState, vm: CreateViewModel, today: LocalDate) {
    val d = state.draft
    val t = LocalSeatCueTokens.current
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val fieldBottom = remember { mutableIntStateOf(0) }
    SearchField(
        state.theatreQuery, "Search theatres (e.g. \"allu\", \"pvr\")", vm::setTheatreQuery, { focused = it },
        Modifier.testTag("theatre-search").onGloballyPositioned { fieldBottom.intValue = (it.positionInWindow().y + it.size.height).toInt() },
    )
    if (state.theatresFailed) TheatresFailed(vm::retryTheatres)
    CompositionLocalProvider(LocalDropdownTop provides fieldBottom) {
        AnimatedVisibility(focused && !state.theatresFailed, enter = fadeIn(tween(150)), exit = fadeOut(tween(100))) {
            TheatreDropdown(state) { th ->
                vm.toggleTheatre(th.code)
                vm.setTheatreQuery("")
                focus.clearFocus()
            }
        }
    }

    val fit = d.format?.let { state.formatFit(it) }
    d.theatres.forEach { th ->
        val sub = theatreSubLine(th.code, state.formats[th.code], d.format, fit)
        CheckRow(
            th.name, sub.text, true, { vm.toggleTheatre(th.code) },
            leading = { TheatreLogo(state.logoFor(th.code, th.name), th.name) }, modifier = Modifier.testTag("theatre-row"),
            subtitleColor = if (sub.warn) t.warning else null, subtitleTag = "theatre-sub",
            onSubtitleClick = if (state.formats[th.code] == TheatreFormats.Unavailable) { { vm.retryFormats(th.code) } } else null,
        )
    }

    if (d.theatres.isNotEmpty()) {
        SectionLabel("Format")
        ChipGroup {
            MockChip("Any", d.format == null, { vm.selectFormat(null) }, modifier = Modifier.testTag("format-any"))
            state.formatChips.forEachIndexed { i, chip -> FormatChip(chip.label, d.format == chip.label, { vm.selectFormat(chip.label) }, Modifier.testTag("format-$i")) }
        }
    }

    SectionLabel("Dates")
    val options = dateOptions(today)
    // The first week; "More dates" reveals the rest in place. A selected date beyond the first week starts the list expanded.
    var expanded by remember { mutableStateOf(d.dates.any { it !in options.take(FIRST_DATES) }) }
    val shown = if (expanded) options else options.take(FIRST_DATES)
    ChipGroup {
        shown.forEach { date -> MockChip(dateChipLabel(date, state.releaseDate), date in d.dates, { vm.toggleDate(date) }, modifier = Modifier.testTag("date-$date")) }
        if (!expanded) {
            val hidden = options.drop(FIRST_DATES).firstNotNullOfOrNull { dateLabel(it, state.releaseDate)?.takeIf { l -> l == "Premiere" || l == "Opening day" } }
            MockChip(if (hidden != null) "More dates · $hidden" else "More dates", false, { expanded = true }, modifier = Modifier.testTag("dates-more"), action = true)
        }
    }

    SectionLabel("Time window")
    ChipGroup {
        MockChip("Any", d.timeChips.isEmpty(), { vm.toggleTimeChip(TimeChip.ANY) }, modifier = Modifier.testTag("time-any"))
        listOf(TimeChip.MORNING to "Morning", TimeChip.AFTERNOON to "Afternoon", TimeChip.EVENING to "Evening", TimeChip.NIGHT to "Night", TimeChip.CUSTOM to "Custom").forEach { (chip, label) ->
            MockChip(label, chip in d.timeChips, { vm.toggleTimeChip(chip) }, modifier = Modifier.testTag("time-${chip.name.lowercase()}"))
        }
    }
    val custom = d.custom
    if (TimeChip.CUSTOM in d.timeChips && custom != null) CustomWindow(custom, vm::setCustomWindow)
}

/** A theatre row's grey sub-line; [warn] paints it in the warning colour. */
internal data class SubLine(val text: String?, val warn: Boolean = false)

/**
 * The sub-line of a ticked theatre: its formats while no format is chosen; once one is chosen, whether this theatre lists it
 * ("Lists X ✓") or has never listed it ("Never listed X", warning). A theatre still loading keeps saying so; a failed one says "Couldn't check formats".
 */
internal fun theatreSubLine(code: String, f: TheatreFormats?, format: String?, fit: FormatFit?): SubLine {
    if (format == null || fit == null || f !is TheatreFormats.Ready) return SubLine(formatsLine(f))
    val name = FormatLogos.displayName(format)
    return if (code in fit.listing) SubLine("Lists $name ✓") else SubLine("Never listed $name", warn = true)
}

/** The theatre's formats, " · " separated, for the check row's sub-line; "Couldn't check formats" (tap to retry) when the lookup failed, nothing when it found none. */
private fun formatsLine(f: TheatreFormats?): String? = when (f) {
    is TheatreFormats.Ready -> f.formats.sorted().map(FormatLogos::displayName).distinctBy { it.lowercase() }.joinToString(" · ").ifEmpty { null }
    TheatreFormats.Unavailable -> "Couldn't check formats"
    TheatreFormats.Loading -> "Looking up formats…"
    null -> null
}

/** A format option: the logo and what the name adds to it. With words, the logo's letters are as tall as theirs and sit on their baseline; alone, it is centred at a fixed height. */
@Composable
internal fun FormatChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    val text = FormatLogos.chipText(label)
    val capHeight = capHeightOf(14.5.sp)
    MockChip(
        text, selected, onClick,
        leading = {
            val tint = chipTextColor(t, selected)
            if (text.isEmpty()) FormatMarkAtHeight(label, tint, markHeight(label)) else FormatMark(label, tint, capHeight, maxHeight = MockChipHeight - 3.dp)
        },
        modifier = modifier, accessibleName = FormatLogos.displayName(label),
    )
}

/** Height of a logo-only mark: the two-line Dolby marks need more than the one-line brands to stay legible. */
private fun markHeight(format: String): Dp = if (FormatLogos.forFormat(format)?.stacked == true) 23.dp else 16.dp

/** Every theatre of the city that is not chosen yet, filtered by the typed text; a lazy list, so the length of the city does not matter. */
@Composable
private fun TheatreDropdown(state: CreateState, onPick: (Theatre) -> Unit) {
    val t = LocalSeatCueTokens.current
    val chosen = state.draft.theatres.map { it.code }.toSet()
    val options = remember(state.theatres, state.theatreQuery, chosen) { state.filteredTheatres.filter { it.code !in chosen } }
    val maxList = rememberDropdownMaxHeight(reserve = 0.dp)
    val muted = Contrast.ensure(t.muted, t.card)
    Column(Modifier.padding(bottom = 15.dp)) {
        HairlineCard {
            LazyColumn(Modifier.heightIn(max = maxList).testTag("theatre-dropdown")) {
                if (state.theatresFromSearch) item(key = "fallback") {
                    Text("BookMyShow's cinema list couldn't be read, so these come from search. Type a theatre's name to find it.", Modifier.padding(horizontal = 15.dp, vertical = 10.dp), color = t.warning, fontSize = 13.sp)
                }
                if (state.theatresLoading) item(key = "loading") { Text("Loading theatres…", Modifier.padding(horizontal = 15.dp, vertical = 12.dp), color = muted, fontSize = 14.sp) }
                else if (options.isEmpty()) item(key = "none") { Text("No theatres match", Modifier.padding(horizontal = 15.dp, vertical = 12.dp), color = muted, fontSize = 14.sp) }
                items(options, key = { it.code }) { th -> TheatreOption(th, state.logoFor(th.code, th.name)) { onPick(th) } }
            }
        }
    }
}

@Composable
private fun TheatreOption(th: Theatre, logo: TheatreMark, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(
        Modifier.fillMaxWidth().testTag("theatre-option").clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TheatreLogo(logo, th.name)
        Column(Modifier.weight(1f)) {
            Text(th.name, color = t.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (th.address.isNotBlank()) Text(th.address, color = Contrast.ensure(t.muted, t.card), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TheatresFailed(onRetry: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.padding(horizontal = SidePad)) {
        Text("Couldn't load theatres", color = t.warning, fontSize = 16.sp)
        Text(
            "Retry", Modifier.testTag("theatres-retry").heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onRetry).wrapContentHeight(Alignment.CenterVertically).padding(end = 24.dp),
            color = Contrast.ensure(t.accent, t.bg), fontSize = 16.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, bottom = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
    ) { content() }
}

@Composable
private fun CustomWindow(w: TimeWindow, onChange: (TimeWindow) -> Unit) {
    Column(Modifier.padding(start = SidePad, end = SidePad, bottom = 15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        StepperRow("From", w.from ?: LocalTime.of(18, 0)) { onChange(TimeWindow(it, w.to)) }
        StepperRow("To", w.to ?: LocalTime.of(21, 0)) { onChange(TimeWindow(w.from, it)) }
    }
}

@Composable
private fun StepperRow(label: String, time: LocalTime, onChange: (LocalTime) -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(label, color = Contrast.ensure(t.muted, t.bg), fontSize = 16.sp, modifier = Modifier.padding(end = 4.dp))
        MockChip("−", false, { onChange(time.minusMinutes(30)) }, accessibleName = "$label 30 minutes earlier", action = true)
        Text(time.format(CLOCK), color = t.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        MockChip("+", false, { onChange(time.plusMinutes(30)) }, accessibleName = "$label 30 minutes later", action = true)
    }
}
