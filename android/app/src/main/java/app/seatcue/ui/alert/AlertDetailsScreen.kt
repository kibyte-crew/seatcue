package app.seatcue.ui.alert

import app.seatcue.ui.kit.opticalCentred
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.core.bms.PosterArt
import app.seatcue.data.AlertView
import app.seatcue.ui.components.AlertTicket
import app.seatcue.ui.components.ShowTicket
import app.seatcue.ui.components.THEATRE_ZONE
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.components.rememberMinuteClock
import app.seatcue.ui.components.ticketFormat
import app.seatcue.ui.home.rememberNow
import app.seatcue.ui.kit.BottomFadeBox
import app.seatcue.ui.kit.HairlineCard
import app.seatcue.ui.kit.MockGlow
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.kit.chipTextColor
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.kit.topFadeEdge
import app.seatcue.ui.match.Hero
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens
import java.time.Instant

/**
 * Alert details: what opens when an alert without a match is tapped (design 5.4.3). Holds the ViewModel; [AlertDetailsContent] is the stateless screen.
 * [onDelete] leaves for Home, which deletes with its own undo.
 */
@Composable
fun AlertDetailsScreen(alertId: Long, onBack: () -> Unit, onOpenSetup: () -> Unit, onWatchAgain: (Long) -> Unit, onDelete: (Long) -> Unit) {
    val context = LocalContext.current
    val vm: AlertDetailsViewModel = viewModel(key = "alert-$alertId", factory = AlertDetailsViewModel.factory(context, alertId))
    val state by vm.state.collectAsState()
    val art by vm.poster.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        // Back from the Setup screen the phone-setting checklist may have changed.
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refreshSetup() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val now by rememberNow()
    AlertDetailsContent(state, art, now, onBack = onBack, onSetPaused = { _, paused -> vm.setPaused(paused) }, onDelete = onDelete, onWatchAgain = onWatchAgain, onFix = onOpenSetup)
}

@Composable
fun AlertDetailsContent(
    state: AlertDetailsState, art: PosterArt?, now: Long,
    onBack: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit, onWatchAgain: (Long) -> Unit, onFix: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val alert = state.alert
    // An alert that is gone (deleted elsewhere) has nothing to show.
    LaunchedEffect(alert == null && !state.loading) { if (alert == null && !state.loading) onBack() }
    Box(Modifier.fillMaxSize()) {
        MockGlow()
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                "‹ My Alerts", color = Contrast.ensure(t.muted, t.bg), fontSize = 16.8.sp, maxLines = 1,
                modifier = Modifier.padding(start = 9.2.dp, top = 6.dp).testTag("back").clickable(role = Role.Button, onClick = onBack).padding(horizontal = 12.dp, vertical = 12.dp),
            )
            if (alert == null) {
                if (state.loading) SkeletonCard(Modifier.padding(horizontal = SidePad).testTag("skeleton"))
                return@Column
            }
            val kind = alert.detailsKind()
            val scroll = rememberScrollState()
            BottomFadeBox(24.dp, Modifier.weight(1f)) {
                Column(Modifier.fillMaxSize().topFadeEdge(16.dp) { scroll.value > 0 }.verticalScroll(scroll).testTag("alert-scroll")) {
                    Hero(alert.spec.movieTitle, art)
                    Pill(alert)
                    Spacer(Modifier.height(10.dp))
                    if (kind == DetailsKind.FAILING || kind == DetailsKind.STOPPED) {
                        AmberCard(failingText(alert, now, state.settingIssues), fix = kind == DetailsKind.FAILING && state.settingIssues.isNotEmpty(), onFix)
                        Spacer(Modifier.height(10.dp))
                    }
                    Summary(alert, state, now, muted = kind == DetailsKind.ENDED)
                    Body(alert, kind, state, now) { onSetPaused(alert.id, false) }
                    Spacer(Modifier.height(24.dp))
                }
            }
            Actions(alert, kind, onSetPaused, onDelete, onWatchAgain)
        }
    }
}

/** The summary ticket: what the alert watches, or (a fixed-show alert) the show's own ticket. */
@Composable
private fun Summary(a: AlertView, state: AlertDetailsState, now: Long, muted: Boolean) {
    val mod = Modifier.padding(horizontal = SidePad)
    val fixed = a.spec.fixedShow
    if (fixed != null) ShowTicket(
        fixed.startsAt.atZone(THEATRE_ZONE).toInstant(), fixed.venueName, fixed.screen, fixed.ticketFormat(), { Instant.ofEpochMilli(now) },
        mod.alpha(if (muted) 0.55f else 1f),
    ) else AlertTicket(a.spec, state.theatreNames, mod, muted)
}

/** What sits under the summary, per state. */
@Composable
private fun Body(a: AlertView, kind: DetailsKind, state: AlertDetailsState, now: Long, onResume: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val ws = a.state
    when (kind) {
        DetailsKind.WATCHING -> {
            val shows = ws?.watchedShows?.map { it.show }?.filter { it.startsAt.atZone(THEATRE_ZONE).toInstant().toEpochMilli() > now }?.sortedBy { it.startsAt }.orEmpty()
            val checked = ws?.seatsCheckedAt()?.let { "checked ${agoLabel(it, now)}" }
            val watchedN = ws?.watchedShows?.size ?: 0
            StatusCard {
                StatusRow(SymbolIcons.Sensors, "Checking", checkingText(a, state.theatreNames, now), "row-Checking")
                StatusRow(
                    SymbolIcons.Update, "Every ${seatEveryLabel(state.intervals.seatMs)}",
                    ws?.nextDueAtMs?.takeIf { it > 0 }?.let { "Next check " + nextInLabel(it, now).removePrefix("next ") }, "row-Every",
                )
                StatusRow(SymbolIcons.FactCheck, "Shows watched", "$watchedN ${if (watchedN == 1) "show" else "shows"}", "row-Shows watched")
                StatusRow(
                    SymbolIcons.Schedule, "Last check", ws?.seatsCheckedAt()?.let { agoLabel(it, now) } ?: "Not checked yet", "row-Last check",
                )
            }
            if (a.spec.fixedShow == null && shows.isNotEmpty()) {
                Text(
                    "WATCHING SEATS IN", Modifier.padding(start = SidePad, end = SidePad, top = 16.dp, bottom = 7.dp).testTag("watching-heading"),
                    color = Contrast.ensure(t.muted, t.bg), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                )
                val clock = rememberMinuteClock()
                Column(Modifier.padding(horizontal = SidePad).testTag("watching-list"), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    shows.forEach { s ->
                        ShowTicket(s.startsAt.atZone(THEATRE_ZONE).toInstant(), s.venueName, s.screen, s.ticketFormat(), clock, compact = true, note = checked)
                    }
                }
            }
        }
        DetailsKind.WAITING -> StatusCard {
            StatusRow(SymbolIcons.Sensors, "Checking", checkingText(a, state.theatreNames, now), "row-Checking")
            StatusRow(
                SymbolIcons.Update, "Every ${everyLabel(state.intervals.stage1Ms)}",
                ws?.nextDueAtMs?.takeIf { it > 0 }?.let { "Next check " + nextInLabel(it, now).removePrefix("next ") }, "row-Every",
            )
            StatusRow(
                SymbolIcons.Schedule, ws?.lastCheckedAt?.let { "Last check ${agoLabel(it, now)}" } ?: "Last check", if (ws?.lastCheckedAt != null) "No shows yet" else "Not checked yet",
                "row-Last check",
            )
        }
        DetailsKind.FAILING -> Column(Modifier.padding(top = 10.dp)) { KvRow("Retrying", retryEvery(a, state.intervals)) }
        DetailsKind.STOPPED -> {}
        DetailsKind.PAUSED -> PausedBanner(onResume)
        DetailsKind.ENDED -> StatusCard {
            StatusRow(SymbolIcons.EventBusy, endedLine(a), null, "state-line")
            StatusRow(SymbolIcons.FactCheck, "Checked", everListedLine(a), "row-Checked")
            ws?.lastCheckedAt?.let { StatusRow(SymbolIcons.Schedule, "Last check", endedDate(it), "row-Last check") }
        }
    }
}

private fun endedDate(at: Long): String =
    java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(THEATRE_ZONE))

/** The glass "Status" card: a small caps label over icon rows (see [StatusRow]), under the ticket. */
@Composable
private fun StatusCard(rows: @Composable ColumnScope.() -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.padding(top = 16.dp).testTag("status-card")) {
        HairlineCard {
            Text(
                "STATUS", Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp),
                color = Contrast.ensure(t.muted, t.bg), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
            )
            rows()
            Spacer(Modifier.height(6.dp))
        }
    }
}

/** An icon, a bold [title] and an optional muted [detail]; [tag] tags the title and, with "-detail", the detail. */
@Composable
private fun StatusRow(icon: ImageVector, title: String, detail: String?, tag: String) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, contentDescription = null, tint = Contrast.ensure(t.muted, t.bg), modifier = Modifier.size(20.dp).testTag("$tag-icon"))
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.testTag(tag), color = t.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (detail != null) Text(detail, Modifier.padding(top = 2.dp).testTag("$tag-detail"), color = Contrast.ensure(t.muted, t.bg), fontSize = 13.sp)
        }
    }
}

/** The paused banner: it is not checking, and Resume sits right here (the ink-filled primary button). */
@Composable
private fun PausedBanner(onResume: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val muted = Contrast.ensure(t.muted, t.bg)
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.padding(start = SidePad, end = SidePad, top = 16.dp).fillMaxWidth().testTag("paused-banner").cardSurface(shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(SymbolIcons.Pause, contentDescription = null, tint = muted, modifier = Modifier.size(24.dp).testTag("paused-banner-icon"))
            Column {
                Text("Paused — not checking", Modifier.testTag("paused-banner-title"), color = t.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Resume to start watching again", Modifier.padding(top = 2.dp), color = muted, fontSize = 13.sp)
            }
        }
        Row(
            Modifier.padding(top = 14.dp).testTag("banner-resume").fillMaxWidth().height(48.dp).clip(CircleShape).background(t.primaryBrush).clickable(role = Role.Button, onClick = onResume),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            val ink = chipTextColor(t, true)
            Icon(SymbolIcons.PlayArrow, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Resume", color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** A label on the left and its value on the right, under a hairline. */
@Composable
private fun KvRow(label: String, value: String) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().testTag("row-$label").padding(horizontal = SidePad, vertical = 11.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Contrast.ensure(t.muted, t.bg), fontSize = 14.sp)
        Text(value, Modifier.padding(start = 12.dp).testTag("row-$label-value"), color = t.text, fontSize = 14.sp, textAlign = TextAlign.End)
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = SidePad).height(1.dp).background(t.hairline))
}

/** The status pill: a dot and the label, in the colour of the state; one TalkBack description. */
@Composable
private fun Pill(a: AlertView) {
    val t = LocalSeatCueTokens.current
    val (bg, fg) = pillColours(t, a.detailsKind())
    Row(
        Modifier.padding(horizontal = SidePad).testTag("status-pill").clearAndSetSemantics { contentDescription = a.detailsPillSpoken() }
            .clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(fg))
        Text(a.detailsPill(), Modifier.testTag("pill-text").opticalCentred(11.5.sp), color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.9.sp, maxLines = 1)
    }
}

internal fun pillColours(t: SeatCueTokens, kind: DetailsKind): Pair<Color, Color> = when (kind) {
    DetailsKind.WATCHING -> t.accent.copy(alpha = 0.14f).compositeOver(t.bg).let { it to Contrast.ensure(t.accent, it) }
    DetailsKind.WAITING -> t.primaryStops.last().let { lilac -> lilac.copy(alpha = 0.14f).compositeOver(t.bg).let { it to Contrast.ensure(lilac, it) } }   // the gradient's second colour
    DetailsKind.FAILING, DetailsKind.STOPPED -> t.failure.copy(alpha = 0.16f).compositeOver(t.bg).let { it to Contrast.ensure(t.failure, it) }
    DetailsKind.PAUSED, DetailsKind.ENDED -> t.text.copy(alpha = 0.08f).compositeOver(t.bg).let { it to Contrast.ensure(t.muted, it) }
}

/** The amber card: the reason, and a Fix button when a phone setting may be the cause. */
@Composable
private fun AmberCard(text: String, fix: Boolean, onFix: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val colour = Contrast.ensure(t.warning, t.bg)
    val shape = RoundedCornerShape(15.dp)
    Column(
        Modifier.padding(horizontal = SidePad).fillMaxWidth().background(t.warning.copy(alpha = 0.08f), shape).border(1.dp, t.warning.copy(alpha = 0.25f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(text, Modifier.testTag("failing-card"), color = colour, fontSize = 14.sp, lineHeight = 20.sp)
        if (fix) Text(
            "Fix", Modifier.testTag("fix").heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open setup", onClick = onFix).wrapContentHeight(Alignment.CenterVertically).padding(end = 16.dp),
            color = colour, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        )
    }
}

/** Pause or Resume (Watch again once ended) and Delete, pinned below the content. */
@Composable
private fun Actions(a: AlertView, kind: DetailsKind, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit, onWatchAgain: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = SidePad, end = SidePad, top = 8.dp, bottom = 21.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            kind == DetailsKind.ENDED -> ActionButton("Watch again", "watch-again", Modifier.weight(1f), SymbolIcons.Refresh) { onWatchAgain(a.id) }
            kind == DetailsKind.PAUSED -> {}   // Resume lives in the banner
            else -> ActionButton("Pause", "pause", Modifier.weight(1f), SymbolIcons.Pause) { onSetPaused(a.id, true) }
        }
        ActionButton("Delete", "delete", Modifier.weight(if (kind == DetailsKind.PAUSED) 1f else 0.7f), SymbolIcons.Delete) { onDelete(a.id) }
    }
}

@Composable
private fun ActionButton(text: String, tag: String, modifier: Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val primary = tag == "watch-again"
    val destructive = tag == "delete"
    val ink = when { primary -> chipTextColor(t, true); destructive -> Contrast.ensure(t.failure, t.bg); else -> Contrast.ensure(t.accent, t.bg) }
    val base = modifier.testTag(tag).height(52.dp).clip(CircleShape)
    Row(
        (if (primary) base.background(t.primaryBrush) else base.border(1.5.dp, (if (destructive) t.failure else t.accent).copy(alpha = if (destructive) 0.35f else 0.3f), CircleShape))
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp).testTag("$tag-icon"))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, Modifier.testTag("$tag-label"), color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
    }
}
