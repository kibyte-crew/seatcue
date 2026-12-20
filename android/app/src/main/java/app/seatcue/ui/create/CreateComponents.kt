package app.seatcue.ui.create

import app.seatcue.ui.kit.opticalPadding
import app.seatcue.ui.kit.opticalCentred
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seatcue.ui.theme.LocalSeatCueTokens

@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    val t = LocalSeatCueTokens.current
    Text(text, modifier.opticalPadding(top = 9.dp, bottom = 9.dp, fontSize = 13.sp), color = t.warning, fontSize = 13.sp)
}

/** The gradient primary action. Disabled: dimmed and inert. */
@Composable
fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalSeatCueTokens.current
    Box(
        modifier.heightIn(min = 52.dp).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(50)).background(t.primaryBrush)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, Modifier.opticalCentred(16.sp), color = t.onPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

/** Step 2's crumbs: the movie and its languages only (design 5.7). */
internal fun movieCrumbs(d: Draft): List<String> = buildList {
    if (d.hasMovie) add(d.title)
    if (d.languages.isNotEmpty()) add(d.languages.sorted().joinToString("/"))
}

/** Step 3's crumbs (design 5.7): the movie, format, theatres count and dates with time. */
internal fun showCrumbs(d: Draft): List<String> = buildList {
    if (d.hasMovie) add(d.title)
    d.format?.let { add(app.seatcue.ui.components.FormatLogos.displayName(it)) }
    if (d.theatres.isNotEmpty()) add(if (d.theatres.size == 1) venueLabel(d.theatres[0].name) else "${d.theatres.size} theatres")
    listOfNotNull(
        datesPhrase(d.dates.map { it.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) }).ifEmpty { null }, windowPhrase(d.windows),
    ).takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" · ")) }
}

/**
 * Step 4's crumbs: everything chosen so far. A fixed show is named by its day and time (the dates and window no longer matter),
 * and by its own theatre.
 */
internal fun seatsCrumbs(d: Draft): List<String> = buildList {
    if (d.hasMovie) add(d.title)
    d.format?.let { add(app.seatcue.ui.components.FormatLogos.displayName(it)) }
    val show = d.fixedShow
    if (show != null) {
        add(venueLabel(show.venueName))
        add(show.startsAt.format(java.time.format.DateTimeFormatter.ofPattern("EEE d · h:mm a", java.util.Locale.ENGLISH)))
    } else {
        if (d.theatres.isNotEmpty()) add(if (d.theatres.size == 1) venueLabel(d.theatres[0].name) else "${d.theatres.size} theatres")
        listOfNotNull(
            datesPhrase(d.dates.map { it.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) }).ifEmpty { null }, windowPhrase(d.windows),
        ).takeIf { it.isNotEmpty() }?.let { add(it.joinToString(" · ")) }
    }
}
