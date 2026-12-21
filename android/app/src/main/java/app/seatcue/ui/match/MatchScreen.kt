package app.seatcue.ui.match

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.alert.openBooking
import app.seatcue.core.bms.PosterArt
import app.seatcue.core.model.Show
import app.seatcue.ui.components.BannerArt
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.components.ShowTicket
import app.seatcue.ui.components.THEATRE_ZONE
import app.seatcue.ui.components.msUntilNextMinute
import app.seatcue.ui.components.ticketFormat
import app.seatcue.ui.kit.BottomFadeBox
import app.seatcue.ui.kit.MockGlow
import app.seatcue.ui.kit.PrimaryCta
import app.seatcue.ui.kit.OutlinedKitButton
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.kit.topFadeEdge
import app.seatcue.ui.kit.opticalCentred
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val DAY_TIME = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)

/** The match detail: holds the ViewModel; [MatchContent] is the stateless screen. */
@Composable
fun MatchScreen(alertId: Long, onKeepWatching: () -> Unit) {
    val context = LocalContext.current
    val vm: MatchViewModel = viewModel(key = "match-$alertId", factory = MatchViewModel.factory(context, alertId))
    val state by vm.state.collectAsState()
    val poster by vm.poster.collectAsState()
    val now by rememberNow(state.line.takenAt)
    MatchContent(
        alertId, state, poster, now, onSelect = vm::select, onRetry = vm::retry, onKeepWatching = onKeepWatching, onBack = onKeepWatching,
        onBook = { url -> openBooking(context, url) },
    )
}

/** Wall-clock time, refreshed only when the "taken … ago" text changes (see [msUntilAgoChanges]) or a minute passes while the screen is visible. */
@Composable
private fun rememberNow(takenAt: Long?): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now = remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, takenAt) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now.value = System.currentTimeMillis()
            // Also wake at each whole minute: the ticket's "in N" tag changes there.
            while (true) {
                delay(minOf(takenAt?.let { msUntilAgoChanges(it, now.value) } ?: Long.MAX_VALUE, msUntilNextMinute(now.value)))
                now.value = System.currentTimeMillis()
            }
        }
    }
    return now
}

/** Time until `relativeAgo(then, now)` reads differently: "just now" holds to 5 s, then the seconds change every second to a minute, then minutes, hours, days. */
internal fun msUntilAgoChanges(then: Long, now: Long): Long {
    val age = (now - then).coerceAtLeast(0)
    if (age < 5_000) return 5_000 - age
    val step = when {
        age < 60_000 -> 1_000L
        age < 3_600_000 -> 60_000L
        age < 86_400_000 -> 3_600_000L
        else -> 86_400_000L
    }
    return step - age % step
}

/** Mock "Screen 7 - Match detail": back link, hero, details, amber freshness card, a read-only seat map; the two actions stay pinned below. */
@Composable
fun MatchContent(
    alertId: Long, state: MatchState, poster: PosterArt?, now: Long,
    onSelect: (String) -> Unit, onBook: (String) -> Unit, onKeepWatching: () -> Unit, onBack: () -> Unit = {}, onRetry: () -> Unit = {},
) {
    val t = LocalSeatCueTokens.current
    Box(Modifier.fillMaxSize()) {
        MockGlow()
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                "‹ My Alerts", color = Contrast.ensure(t.muted, t.bg), fontSize = 16.8.sp, maxLines = 1,
                modifier = Modifier.padding(start = 9.2.dp, top = 6.dp).testTag("back").clickable(role = Role.Button, onClick = onBack).padding(horizontal = 12.dp, vertical = 12.dp),
            )
            val show = state.show
            val scroll = rememberScrollState()
            // The scroll sits between the back link and the buttons: its top and bottom edges fade instead of cutting the hero or the seat map.
            BottomFadeBox(24.dp, Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().topFadeEdge(16.dp) { scroll.value > 0 }.verticalScroll(scroll).testTag("match-scroll")) {
                    Hero(state.title, poster)
                    if (show != null) ShowTicket(
                        show.startsAt.atZone(THEATRE_ZONE).toInstant(), show.venueName, show.screen, show.ticketFormat(), { Instant.ofEpochMilli(now) },
                        Modifier.padding(horizontal = SidePad), stubScale = 1.2f,
                    ) else Text(
                        "No open seats to show", Modifier.padding(horizontal = SidePad).testTag("match-details"), color = Contrast.ensure(t.muted, t.bg), fontSize = 14.5.sp,
                    )
                    if (state.shows.size > 1) Box(Modifier.padding(start = SidePad, top = 9.dp, end = SidePad)) { Switcher(state.shows, show, onSelect) }
                    if (show != null) Freshness(state.line, now, onRetry)
                    when {
                        // Read-only and without marks: only free, booked and matched seats show.
                        state.layout != null -> SeatMap(state.layout, emptySet(), state.matched, reveal = false, legend = false, modifier = Modifier.padding(top = 3.dp).testTag("seat-map"))
                        // No layout after a failed re-check: the seats we know about, as chips, rather than an empty space.
                        state.line.failed && state.seatIds.isNotEmpty() -> SeatChips(state.seatIds)
                        show != null && state.line.head.startsWith("Re-checking") -> SkeletonCard(Modifier.padding(horizontal = SidePad).testTag("map-skeleton"))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            Column(Modifier.padding(start = SidePad, end = SidePad, top = 10.dp, bottom = 21.dp).navigationBarsPadding()) {
                // Book is the heavy action (56 dp, filled); Keep watching is the light one (48 dp, outlined), above it.
                OutlinedKitButton("Keep watching other shows", SymbolIcons.Visibility, onKeepWatching, Modifier.fillMaxWidth().testTag("keep-watching"))
                if (state.bookingUrl != null) {
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.testTag("book")) { PrimaryCta("Book on BookMyShow", true, { onBook(state.bookingUrl) }, SymbolIcons.ConfirmationNumber, 56.dp) }
                }
            }
        }
    }
}

private val Placeholder = listOf(Color(0xFFC98B6B), Color(0xFF6E2A3A), Color(0xFF1A0C12))

/** Banner art (or the mock's placeholder gradient) 183 dp tall with the title bottom-left over a scrim into the background. */
@Composable
internal fun Hero(title: String, poster: PosterArt?) {
    val t = LocalSeatCueTokens.current
    Box(
        Modifier.padding(start = SidePad, top = 3.dp, end = SidePad, bottom = 15.dp).fillMaxWidth().height(183.dp)
            .clip(RoundedCornerShape(30.5.dp)).testTag("poster"),
    ) {
        BannerArt(poster?.landscapeUrl, poster?.posterUrl) {
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.linearGradient(0f to Placeholder[0], 0.55f to Placeholder[1], 1f to Placeholder[2], start = Offset(size.width * 0.63f, 0f), end = Offset(size.width * 0.37f, size.height)))
            })
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.95f to t.bg)))
        Text(
            title, Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = 13.7.dp).testTag("hero-title"),
            color = t.text, fontFamily = t.titleFamily, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Switcher(shows: List<Show>, current: Show?, onSelect: (String) -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.horizontalScroll(rememberScrollState()).testTag("switcher"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shows.forEach { s ->
            val on = s == current
            Box(Modifier.heightIn(min = 48.dp).clickable { onSelect(showKey(s)) }, contentAlignment = Alignment.Center) {
                Text(
                    "${s.venueName} · ${DAY_TIME.format(s.startsAt)}",
                    Modifier.clip(RoundedCornerShape(50)).background(if (on) t.accent else t.pillSecondaryBg).padding(horizontal = 12.dp, vertical = 8.dp),
                    color = if (on) t.onPrimary else t.pillSecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** "Re-checked just now: G10, G11 still free · H12 was taken 30s ago": the amber card, one wrapping text so two lines sit inside the border. */
@Composable
private fun Freshness(line: Freshness, now: Long, onRetry: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val colour = Contrast.ensure(t.warning, t.bg)
    Column(
        Modifier.padding(start = SidePad, top = 12.dp, end = SidePad, bottom = 12.dp).fillMaxWidth().testTag("freshness")
            .background(t.warning.copy(alpha = 0.08f), RoundedCornerShape(15.dp)).border(1.dp, t.warning.copy(alpha = 0.2f), RoundedCornerShape(15.dp))
            .padding(start = 13.7.dp, end = 13.7.dp, top = 12.dp, bottom = if (line.failed && !line.retrying) 0.dp else 12.dp),
    ) {
        Text(line.text(now), Modifier.opticalCentred(13.7.sp), color = colour, fontSize = 13.7.sp)
        if (line.retrying) Text("Re-checking…", Modifier.testTag("retrying").padding(top = 12.dp).opticalCentred(13.7.sp), color = colour, fontSize = 13.7.sp, fontWeight = FontWeight.Bold)
        else if (line.failed) Text(
            "Retry", Modifier.testTag("retry").heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onRetry).wrapContentHeight(Alignment.CenterVertically).padding(end = 12.dp).opticalCentred(13.7.sp),
            color = colour, fontSize = 13.7.sp, fontWeight = FontWeight.Bold,
        )
    }
}

/** The matched seats as chips: the stand-in for the map when no layout is known. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatChips(ids: List<String>) {
    val t = LocalSeatCueTokens.current
    FlowRow(
        Modifier.padding(horizontal = SidePad).testTag("seat-chips"), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        ids.forEach {
            Text(
                it, Modifier.clip(RoundedCornerShape(15.dp, 15.dp, 7.6.dp, 7.6.dp)).background(t.accent).padding(horizontal = 15.dp, vertical = 9.dp),
                color = Contrast.ensure(t.bg, t.accent), fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
            )
        }
    }
}
