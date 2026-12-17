package app.seatcue.ui.match

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.core.model.AlertStatus
import app.seatcue.core.model.Show
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.components.PosterTile
import app.seatcue.ui.components.SeatMap
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.RollingNumber
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.motion.sharedPoster
import app.seatcue.ui.motion.sharedSeats
import app.seatcue.ui.motion.sharedTitle
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_TIME = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.ENGLISH)
private const val TICK_MS = 1_000L

/** The match detail: holds the ViewModel; [MatchContent] is the stateless screen. */
@Composable
fun MatchScreen(alertId: Long, onKeepWatching: () -> Unit) {
    val context = LocalContext.current
    val vm: MatchViewModel = viewModel(key = "match-$alertId", factory = MatchViewModel.factory(context, alertId))
    val state by vm.state.collectAsState()
    val poster by vm.poster.collectAsState()
    val now by rememberNow()
    MatchContent(
        alertId, state, poster, now, onSelect = vm::select, onKeepWatching = onKeepWatching,
        onBook = { url ->
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { /* no browser: nothing to open */ }
        },
    )
}

/** Wall-clock time, refreshed every second while the screen is visible (the "taken 30s ago" seconds roll). */
@Composable
private fun rememberNow(): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now = remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { now.value = System.currentTimeMillis(); delay(TICK_MS) }
        }
    }
    return now
}

@Composable
fun MatchContent(
    alertId: Long, state: MatchState, poster: String?, now: Long,
    onSelect: (String) -> Unit, onBook: (String) -> Unit, onKeepWatching: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val hazeState = remember { HazeState() }
    CompositionLocalProvider(LocalHazeState provides hazeState) {
        Box(Modifier.fillMaxSize()) {
            AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
            Column(
                Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("match-scroll"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                val show = state.show
                PosterTile(
                    state.title, poster, AlertStatus.MATCH_FOUND, show?.let { "${it.venueName}\n${DAY_TIME.format(it.startsAt)}" } ?: "No open seats to show",
                    Modifier.sharedPoster(alertId).testTag("poster"), hero = true, titleModifier = Modifier.sharedTitle(alertId),
                )
                if (state.shows.size > 1) Switcher(state.shows, show, onSelect)
                if (state.seatIds.isNotEmpty()) SeatChips(alertId, state.seatIds)
                when {
                    state.layout != null -> SeatMap(state.layout, state.wanted, state.matched, reveal = true, rippleFrom = state.matched, legend = false, modifier = Modifier.testTag("seat-map"))
                    show != null && state.line.head.startsWith("Re-checking") -> SkeletonCard(Modifier.testTag("map-skeleton"))
                }
                if (show != null) FreshnessText(state.line, now)
                Actions(state.bookingUrl, onBook, onKeepWatching)
                Spacer(Modifier.navigationBarsPadding().height(16.dp))
            }
        }
    }
}

@Composable
private fun Switcher(shows: List<Show>, current: Show?, onSelect: (String) -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.horizontalScroll(rememberScrollState()).testTag("switcher"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shows.forEach { s ->
            val on = s == current
            Text(
                "${s.venueName} · ${DAY_TIME.format(s.startsAt)}",
                Modifier.clip(RoundedCornerShape(50)).background(if (on) t.accent else t.pillSecondaryBg).clickable { onSelect(showKey(s)) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = if (on) t.onPrimary else t.pillSecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** The matched seats, in reading order: rows as the layout has them, numbers ascending. The row flies in from the alarm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatChips(alertId: Long, ids: List<String>) {
    val t = LocalSeatCueTokens.current
    FlowRow(Modifier.sharedSeats(alertId).testTag("seat-chips"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ids.forEach {
            Text(
                it, Modifier.clip(RoundedCornerShape(10.dp, 10.dp, 5.dp, 5.dp)).background(t.accent).padding(horizontal = 10.dp, vertical = 6.dp),
                color = t.onPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

/** "Re-checked just now: G10, G11 still free · H12 was taken 30s ago", the seconds rolling while under a minute. */
@Composable
private fun FreshnessText(line: Freshness, now: Long) {
    val t = LocalSeatCueTokens.current
    val style = MaterialTheme.typography.bodyMedium
    val at = line.takenAt
    val secs = at?.let { ((now - it) / 1000).toInt() }
    Row(Modifier.fillMaxWidth().testTag("freshness")) {
        if (line.takenSeats.isEmpty() || secs == null || secs !in 5 until 60) Text(line.text(now), color = t.muted, style = style)
        else {
            Text("${line.head} · ${line.takenPart()} ", color = t.muted, style = style)
            RollingNumber(secs, style, color = t.muted)
            Text("s ago", color = t.muted, style = style)
        }
    }
}

/** Each action in its own row below the poster: nothing sits on the title or artwork. */
@Composable
private fun Actions(url: String?, onBook: (String) -> Unit, onKeepWatching: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (url != null) Box(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50)).background(t.primaryBrush).clickable { onBook(url) }.testTag("book"),
            contentAlignment = Alignment.Center,
        ) { Text("Book on BookMyShow", color = t.onPrimary, fontWeight = FontWeight.Bold) }
        Box(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(50)).background(t.pillSecondaryBg).clickable(onClick = onKeepWatching).testTag("keep-watching"),
            contentAlignment = Alignment.Center,
        ) { Text("Keep watching other shows", color = t.pillSecondaryText, fontWeight = FontWeight.SemiBold) }
    }
}
