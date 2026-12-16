package app.seatcue.ui.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.motion.RollingNumber
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.LocalSeatCueTokens

/** Step 4: the seat map when a show is fixed, and the controls that work with or without it. */
@Composable
fun SeatsStep(state: CreateState, vm: CreateViewModel) {
    val t = LocalSeatCueTokens.current
    val d = state.draft
    val layout = state.layout
    Column(Modifier.fillMaxWidth()) {
        if (d.fixedShow != null) when {
            state.layoutLoading -> SkeletonCard(Modifier.testTag("skeleton"))
            layout != null -> SeatMap(
                layout, wanted = d.pickedSeatIds, matched = emptySet(), onSeatTap = { vm.togglePicked(it.id) }, onRowTap = { vm.tapRow(it.name) },
                modifier = Modifier.testTag("seat-map"),
            )
            state.layoutFailed -> Notice("Couldn't load the seat map. The controls below still work.")
        }
        ToggleRow("Don't watch seats, just tell me when shows are listed", !d.watchSeats, { vm.setWatchSeats(!it) })
        if (d.watchSeats) {
            SectionLabel("Seats needed")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SelectChip("−", false, { vm.setCount(d.count - 1) }, enabled = d.count > 1)
                RollingNumber(d.count, androidx.compose.material3.MaterialTheme.typography.headlineMedium, color = t.text)
                SelectChip("+", false, { vm.setCount(d.count + 1) }, enabled = d.count < 6)
                SelectChip("Together", d.together, vm::toggleTogether)
            }
            if (d.pickedSeatIds.isNotEmpty()) Text("Picked: ${d.pickedSeatIds.sorted().joinToString(", ")}", color = t.accent, modifier = Modifier.padding(top = 8.dp))
            SectionLabel("Where")
            ChipFlow {
                SelectChip("Any seat", !d.centre && d.rows == null && d.category == null && d.pickedSeatIds.isEmpty(), vm::anySeat)
                SelectChip("Centre", d.centre, vm::toggleCentre)
                layout?.categoryNames?.values?.distinct()?.forEach { c -> SelectChip(c, d.category == c, { vm.setCategory(if (d.category == c) null else c) }) }
            }
            if (layout != null) {
                SectionLabel("Rows" + (d.rows?.let { ": ${it.from}–${it.to}" } ?: " (tap one, then another for a range)"))
                ChipFlow { layout.rows.forEach { r -> SelectChip(r.name, d.rows?.let { it.from == r.name || it.to == r.name } == true, { vm.tapRow(r.name) }) } }
            } else {
                FreeTextRows(d, vm)
                if (d.fixedShow == null) FreeTextCategory(d, vm)
            }
            ToggleRow("Include wheelchair-accessible seats", d.includeAccessible, vm::setIncludeAccessible)
        }
    }
}

@Composable
private fun FreeTextRows(d: Draft, vm: CreateViewModel) {
    var from by remember { mutableStateOf(d.rows?.from.orEmpty()) }
    var to by remember { mutableStateOf(d.rows?.to.orEmpty()) }
    SectionLabel("Rows (optional, as BookMyShow labels them)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(from, { from = it; vm.setRowRange(from, to) }, Modifier.width(110.dp).testTag("rows-from"), singleLine = true, label = { Text("From") })
        OutlinedTextField(to, { to = it; vm.setRowRange(from, to) }, Modifier.width(110.dp).testTag("rows-to"), singleLine = true, label = { Text("To") })
    }
}

@Composable
private fun FreeTextCategory(d: Draft, vm: CreateViewModel) {
    var text by remember { mutableStateOf(d.category.orEmpty()) }
    OutlinedTextField(
        text, { text = it; vm.setCategory(it) }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("category"), singleLine = true,
        label = { Text("Category, e.g. Recliner (optional)") },
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), color = t.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Switch(checked, onChange)
    }
}
