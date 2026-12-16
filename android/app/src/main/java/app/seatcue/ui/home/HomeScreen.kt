package app.seatcue.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.appGraph
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.ui.components.GlassSurface
import app.seatcue.ui.components.LocalHazeState
import app.seatcue.ui.components.PosterTile
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.RollingNumber
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.motion.SnapScaleRow
import app.seatcue.ui.motion.parallax
import app.seatcue.ui.motion.sharedPoster
import app.seatcue.ui.motion.sharedTitle
import app.seatcue.ui.motion.springDropIn
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The floating button's height, and the room the list leaves for it (button + its 16 dp margin + a 16 dp gap). */
private val FabHeight = 56.dp
private val FabClearance = FabHeight + 16.dp + 16.dp
private const val TICK_MS = 15_000L

/** "My Alerts": the app's front door. Holds the ViewModel; [HomeContent] is the stateless screen. */
@Composable
fun HomeScreen(onOpenAlert: (Long) -> Unit, onCreate: () -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val state by vm.state.collectAsState()
    val posters by vm.posters.collectAsState()
    val city by context.appGraph.prefs.defaultCity.collectAsState(null)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        // Back from a system settings screen (battery, notifications...) the checklist may have changed.
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.onResume() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val now by rememberNow()
    HomeContent(state, posters, now, city?.name, onOpenAlert, onCreate, vm::setPaused, vm::delete, vm::undoDelete, onOpenSetup, onOpenSettings)
}

/** Wall-clock time, refreshed every ~15 s while the screen is visible (so "checked 40s ago" stays true). */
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeContent(
    state: HomeState, posters: Map<String, String?>, now: Long, cityName: String?,
    onOpen: (Long) -> Unit, onCreate: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    onUndoDelete: (Long) -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val hazeState = remember { HazeState() }
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deleteWithUndo: (Long) -> Unit = { id ->
        onDelete(id)
        scope.launch {
            // Dismissed by timeout (the ViewModel then deletes for good) or answered with Undo.
            if (snackbars.showSnackbar("Alert deleted", actionLabel = "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onUndoDelete(id)
        }
    }
    val scroll = rememberScrollState()
    val empty = !state.loading && state.total == 0
    // Alerts present when the first data arrived are simply there; only ones created afterwards fall in.
    val baseline = remember(state.loading) { (listOfNotNull(state.spotlight) + state.others).map { it.id }.toSet() }
    fun isNew(a: AlertView) = !state.loading && a.id !in baseline

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        Box(Modifier.fillMaxSize()) {
            // The living background is also the Haze source the glass surfaces (the warning banner) blur.
            AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
            Column(Modifier.fillMaxSize().statusBarsPadding().testTag("home-scroll").verticalScroll(scroll)) {
                Header(state, cityName, onOpenSettings)
                if (state.atRisk) RiskBanner(onOpenSetup)
                when {
                    state.loading -> Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.testTag("skeleton"))
                    }
                    empty -> EmptyState(onCreate)
                    else -> {
                        val hero = state.spotlight!!
                        Tile(hero, posters, now, hero = true, isNew = isNew(hero), onOpen, onSetPaused, deleteWithUndo,
                            Modifier.padding(horizontal = 16.dp).parallax(scroll))
                        HeroFooter(hero, now)
                        if (state.others.isNotEmpty()) {
                            Text("Also watching", Modifier.padding(start = 16.dp, top = 20.dp, bottom = 10.dp), color = t.muted,
                                style = MaterialTheme.typography.labelLarge)
                            SnapScaleRow(state.others) { a ->
                                Tile(a, posters, now, hero = false, isNew = isNew(a), onOpen, onSetPaused, deleteWithUndo, Modifier.width(150.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.navigationBarsPadding().height(FabClearance))
            }
            SnackbarHost(snackbars, Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = FabHeight + 16.dp))
            if (!state.loading && !empty) CreateButton(onCreate, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
        }
    }
}

@Composable
private fun Header(state: HomeState, cityName: String?, onOpenSettings: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text("My Alerts", color = t.text, style = MaterialTheme.typography.headlineMedium)
            if (state.total > 0) {
                val style = MaterialTheme.typography.bodyMedium
                Row(Modifier.clearAndSetSemantics { contentDescription = state.subtitle }) {
                    // The counts roll when an alert is added, removed or starts failing.
                    CompositionLocalProvider(LocalTextStyle provides style) {
                        RollingNumber(state.total, style, color = t.muted)
                        Text(if (state.total == 1) " alert · " else " alerts · ", color = t.muted)
                        if (state.failing == 0 && state.stopped == 0) Text("all healthy", color = t.muted)
                        if (state.failing > 0) { RollingNumber(state.failing, style, color = t.failure); Text(" failing", color = t.failure) }
                        if (state.failing > 0 && state.stopped > 0) Text(" · ", color = t.muted)
                        if (state.stopped > 0) { RollingNumber(state.stopped, style, color = t.failure); Text(" stopped", color = t.failure) }
                    }
                }
            }
        }
        if (cityName != null) Text(
            "$cityName ▾", Modifier.clip(RoundedCornerShape(50)).background(t.pillSecondaryBg).clickable(onClick = onOpenSettings)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            color = t.pillSecondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun RiskBanner(onOpenSetup: () -> Unit) {
    val t = LocalSeatCueTokens.current
    GlassSurface(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).fillMaxWidth().testTag("risk-banner")) {
        Column(Modifier.clickable(onClick = onOpenSetup).padding(14.dp)) {
            Text("Background watching may be unreliable", color = t.warning, fontWeight = FontWeight.SemiBold)
            Text("A phone setting can stop SeatCue from catching seats. Tap to fix.", color = t.text, fontSize = 13.sp)
        }
    }
}

@Composable
private fun EmptyState(onCreate: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 48.dp).clip(RoundedCornerShape(t.cornerCard)).background(t.primaryBrush)
            .clickable(onClick = onCreate).padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Create your first alert", color = t.onPrimary, style = MaterialTheme.typography.headlineMedium)
        Text("Pick a movie and your seats. We watch BookMyShow and ring when they open.", color = t.onPrimary.copy(alpha = 0.85f))
    }
}

@Composable
private fun CreateButton(onCreate: () -> Unit, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    Box(
        modifier.testTag("fab").height(FabHeight).clip(CircleShape).background(t.primaryBrush).clickable(onClick = onCreate).padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) { Text("＋ Create alert", color = t.onPrimary, fontWeight = FontWeight.Bold) }
}

/** One alert's poster tile: tap opens it, long-press offers Pause / Resume / Delete. Registered as the shared-element source for the match screen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(
    a: AlertView, posters: Map<String, String?>, now: Long, hero: Boolean, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit, modifier: Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val status = a.effectiveStatus()
    val meta = if (hero) a.detail() else a.detail() + "\n" + a.ageLine().text(now)
    Box(modifier.then(if (isNew) Modifier.springDropIn(a.id) else Modifier).testTag(if (hero) "hero-${a.id}" else "tile-${a.id}")) {
        PosterTile(
            a.spec.movieTitle, a.spec.eventCode?.let { posters[it] }, status, meta, Modifier.sharedPoster(a.id).combinedClickable(
                onClick = { onOpen(a.id) }, onLongClick = { menu = true },
            ), hero = hero, titleModifier = Modifier.sharedTitle(a.id),
        )
        DropdownMenu(menu, { menu = false }) {
            if (status != AlertStatus.ENDED) DropdownMenuItem(
                text = { Text(if (a.paused) "Resume" else "Pause") }, onClick = { menu = false; onSetPaused(a.id, !a.paused) },
            )
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete(a.id) })
        }
    }
}

/** Under the hero (never over its artwork): when it was last checked, the seconds rolling while under a minute. */
@Composable
private fun HeroFooter(a: AlertView, now: Long) {
    val t = LocalSeatCueTokens.current
    val line = a.ageLine()
    val style = MaterialTheme.typography.bodySmall
    val at = line.at
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        if (at == null || (now - at) / 1000 !in 5 until 60) Text(line.text(now), color = t.muted, style = style)
        else {
            val secs = ((now - at) / 1000).toInt()
            Text("${line.prefix} ", color = t.muted, style = style)
            RollingNumber(secs, style, color = t.muted)
            Text("s ago", color = t.muted, style = style)
        }
    }
}
