package app.seatcue.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.appGraph
import app.seatcue.core.bms.City
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.data.Prefs
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.city.CityPickerSheet
import app.seatcue.ui.kit.chipTextColor
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.motion.sharedPoster
import app.seatcue.ui.motion.sharedTitle
import app.seatcue.ui.motion.springDropIn
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TICK_MS = 15_000L
private val SidePad = 21.3.dp
private val CardMargin = 16.dp
private val StripGap = 12.dp

/** "My Alerts": the app's front door. Holds the ViewModel; [HomeContent] is the stateless screen. */
@Composable
fun HomeScreen(onOpenAlert: (Long) -> Unit, onCreate: () -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val state by vm.state.collectAsState()
    val posters by vm.posters.collectAsState()
    val cities by vm.cityList.collectAsState()
    val city by context.appGraph.prefs.defaultCity.collectAsState(Prefs.FALLBACK_CITY)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        // Back from a system settings screen (battery, notifications...) the checklist may have changed.
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.onResume() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val now by rememberNow()
    HomeContent(
        state, posters, now, city, { cities }, onOpenAlert, onCreate, vm::setPaused, vm::delete, vm::undoDelete, onOpenSetup, onOpenSettings,
        onLoadCities = vm::loadCities, onPickCity = vm::pickCity,
    )
}

/** Wall-clock time, refreshed every ~15 s while the screen is visible (so "2m ago" stays true). */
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
fun HomeContent(
    state: HomeState, posters: Map<String, String?>, now: Long, city: City?, cities: () -> CityListState,
    onOpen: (Long) -> Unit, onCreate: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    onUndoDelete: (Long) -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit, onLoadCities: () -> Unit, onPickCity: (City) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Only the sheet host reads this, so opening and closing the sheet does not recompose the whole Home.
    val picking = remember { mutableStateOf(false) }
    val deleteWithUndo: (Long) -> Unit = { id ->
        onDelete(id)
        scope.launch {
            // Dismissed by timeout (the ViewModel then deletes for good) or answered with Undo.
            if (snackbars.showSnackbar("Alert deleted", actionLabel = "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onUndoDelete(id)
        }
    }
    val empty = !state.loading && state.total == 0
    // Alerts present when the first data arrived are simply there; only ones created afterwards fall in.
    val baseline = remember(state.loading) { (listOfNotNull(state.spotlight) + state.others).map { it.id }.toSet() }
    fun isNew(a: AlertView) = !state.loading && a.id !in baseline

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
        Column(Modifier.fillMaxSize().statusBarsPadding().testTag("home-scroll").verticalScroll(rememberScrollState())) {
            Header(state, city, onOpenSettings, onOpenCities = { picking.value = true; onLoadCities() })
            if (state.atRisk) RiskBanner(state.riskReason, onOpenSetup)
            when {
                state.loading -> Column(Modifier.padding(horizontal = CardMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.testTag("skeleton"))
                }
                empty -> EmptyState()
                else -> {
                    val hero = state.spotlight!!
                    Hero(hero, posters, now, isNew(hero), onOpen, onSetPaused, deleteWithUndo)
                    if (state.others.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
                        // Exactly two tiles span the content width; more scroll sideways.
                        val tileWidth = (maxWidth - CardMargin * 2 - StripGap) / 2
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CardMargin).testTag("strip"),
                            horizontalArrangement = Arrangement.spacedBy(StripGap),
                        ) {
                            state.others.forEachIndexed { i, a -> StripTile(a, i, tileWidth, posters, isNew(a), onOpen, onSetPaused, deleteWithUndo) }
                        }
                    }
                }
            }
            // Room under the last tile for the floating pill (its height + its margin + a gap).
            Spacer(Modifier.navigationBarsPadding().height(CreatePillHeight + 21.3.dp + 16.dp))
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = CreatePillHeight + 21.3.dp + 8.dp))
        if (!state.loading) CreatePill(onCreate, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 21.3.dp))
    }
    CitySheetHost(picking, city, cities, onLoadCities, onPickCity)
}

/** Shows the city sheet while [picking] is set; reads the city list here, not in Home, so list updates only recompose the sheet. */
@Composable
private fun CitySheetHost(picking: MutableState<Boolean>, current: City?, cities: () -> CityListState, onRetry: () -> Unit, onPick: (City) -> Unit) {
    if (picking.value) CityPickerSheet(
        current = current, state = cities(), onRetry = onRetry, onPick = { picking.value = false; onPick(it) }, onDismiss = { picking.value = false },
    )
}

/** "My Alerts" with the settings gear and the city chip on its right; the subtitle under it. */
@Composable
private fun Header(state: HomeState, city: City?, onOpenSettings: () -> Unit, onOpenCities: () -> Unit) {
    val t = LocalSeatCueTokens.current
    Column(Modifier.fillMaxWidth().padding(start = SidePad, end = 12.dp, top = 8.dp, bottom = 13.3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "My Alerts", Modifier.weight(1f), color = t.text, fontFamily = t.titleFamily, fontSize = 29.3.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp, maxLines = 1,
            )
            GearButton(onOpenSettings)
            CityChip(city?.name, onOpenCities)
        }
        if (state.total > 0) Text(
            state.subtitle, Modifier.padding(top = 2.7.dp, end = 9.dp), fontSize = 13.3.sp, maxLines = 1,
            color = if (state.failing > 0 || state.stopped > 0) t.failure else Contrast.ensure(t.muted, t.bg),
        )
    }
}

@Composable
private fun CityChip(name: String?, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val bg = t.pillSecondaryBg.compositeOver(t.bg)
    Box(Modifier.padding(start = 4.dp).height(36.dp).clip(CircleShape).background(bg).clickable(role = Role.Button, onClick = onClick).testTag("city-chip").padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text("${name ?: "Choose city"} ▾", color = Contrast.ensure(t.pillSecondaryText, bg), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// Material "settings" (filled gear), 24 x 24 viewport.
private val GearPath = androidx.compose.ui.graphics.vector.PathParser().parsePathString(
    "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z",
).toPath()

/** Settings entry: the Material gear. */
@Composable
private fun GearButton(onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val color = Contrast.ensure(t.muted, t.bg)
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).testTag("settings-gear")
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            scale(size.width / 24f, pivot = Offset.Zero) { drawPath(GearPath, color) }
        }
    }
}

// Material "warning" triangle, 24 x 24 viewport.
private val WarningPath = androidx.compose.ui.graphics.vector.PathParser().parsePathString("M1,21h22L12,2L1,21zM13,18h-2v-2h2v2zM13,14h-2v-4h2v4z").toPath()

/** Amber card above the spotlight: warning badge, title, the specific reason, and a "Fix" pill; the whole card opens Setup. */
@Composable
private fun RiskBanner(reason: String?, onOpenSetup: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(18.dp)
    // Dark themes use the theme's amber; light ones a livelier amber (the theme's own is a dull brown on white) so the card still stands out.
    val base = if (t.isDark) t.warning else Color(0xFFF5C38B)
    val surface = base.copy(alpha = if (t.isDark) 0.12f else 0.32f).compositeOver(t.bg)
    val badge = base.copy(alpha = if (t.isDark) 0.22f else 0.55f).compositeOver(t.bg)
    val amber = Contrast.ensure(if (t.isDark) base else Color(0xFF7A4A00), badge)   // icon, readable on the badge
    val onAmber = Contrast.ensure(Color(0xFF2A1A00), base)
    Row(
        Modifier.padding(horizontal = CardMargin).padding(bottom = 16.dp).fillMaxWidth().testTag("risk-banner")
            .background(surface, shape).border(1.dp, base.copy(alpha = if (t.isDark) 0.35f else 0.9f), shape).clip(shape)
            .clickable(role = Role.Button, onClick = onOpenSetup).padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).background(badge, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) { scale(size.width / 24f, pivot = Offset.Zero) { drawPath(WarningPath, amber) } }
        }
        Column(Modifier.weight(1f)) {
            Text("Background watching may be unreliable", color = t.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                reason ?: "A phone setting can stop SeatCue from catching seats.", Modifier.padding(top = 2.dp),
                color = Contrast.ensure(t.muted, surface), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "Fix", Modifier.background(base, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
            color = onAmber, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
    }
}

@Composable
private fun EmptyState() {
    val t = LocalSeatCueTokens.current
    Column(Modifier.fillMaxWidth().padding(horizontal = SidePad).padding(top = 64.dp)) {
        Text("Create your first alert", color = t.text, fontFamily = t.titleFamily, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
        Text(
            "Pick a movie and your seats. We watch BookMyShow and ring when they open.", Modifier.padding(top = 8.dp),
            color = Contrast.ensure(t.muted, t.bg), fontSize = 16.sp,
        )
    }
}

private val CreatePillHeight = 50.dp

/** The mock's "+ Create alert": gradient pill, bottom centre, soft glow. */
@Composable
private fun CreatePill(onCreate: () -> Unit, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    Box(
        modifier.testTag("create-pill").shadow(10.dp, CircleShape, ambientColor = t.accent.copy(alpha = 0.5f), spotColor = t.accent.copy(alpha = 0.5f))
            .height(CreatePillHeight).clip(CircleShape).background(t.primaryBrush).clickable(role = Role.Button, onClick = onCreate).padding(horizontal = 26.7.dp),
        contentAlignment = Alignment.Center,
    ) { Text("+ Create alert", color = chipTextColor(t, true), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

private val Placeholders = listOf(
    listOf(Color(0xFFC98B6B), Color(0xFF6E2A3A), Color(0xFF1A0C12)),
    listOf(Color(0xFF8FB5C9), Color(0xFF2F4A66), Color(0xFF0D1520)),
    listOf(Color(0xFFA9C4A0), Color(0xFF3A5A48), Color(0xFF0E1813)),
    listOf(Color(0xFFD6B3FF), Color(0xFF5B3F9B), Color(0xFF150D28)),
)

/** Poster art filling its parent, or the mock's placeholder gradient [fallback] when there is no poster (or it fails to load). */
@Composable
private fun Art(url: String?, fallback: Int, modifier: Modifier = Modifier) {
    var failed by remember(url) { mutableStateOf(false) }
    if (url == null || failed) {
        val c = Placeholders[fallback.mod(Placeholders.size)]
        Box(modifier.fillMaxSize().drawBehind {
            drawRect(Brush.linearGradient(0f to c[0], 0.55f to c[1], 1f to c[2], start = Offset(size.width * 0.63f, 0f), end = Offset(size.width * 0.37f, size.height)))
        })
    } else AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize(), onError = { failed = true })
}

/** Transparent at 30% of the height, the page background at 95% by 90%: the text sits on this, never on the bare art. */
private fun Modifier.scrim(bg: Color) = drawBehind {
    drawRect(Brush.verticalGradient(0.3f to Color.Transparent, 0.9f to bg.copy(alpha = 0.95f), 1f to bg.copy(alpha = 0.95f)))
}

/** Status pill: the primary gradient for a match, the failure tint for failing, the secondary pill colours otherwise. */
@Composable
private fun HomePill(text: String, status: AlertStatus) {
    val t = LocalSeatCueTokens.current
    val shape = CircleShape
    val (bg, fg) = when (status) {
        AlertStatus.MATCH_FOUND -> Modifier.background(t.primaryBrush, shape) to chipTextColor(t, true)
        AlertStatus.FAILING, AlertStatus.STOPPED -> t.failure.copy(alpha = 0.16f).compositeOver(t.bg).let { Modifier.background(it, shape) to Contrast.ensure(t.failure, it) }
        else -> t.pillSecondaryBg.compositeOver(t.bg).let { Modifier.background(it, shape) to Contrast.ensure(t.pillSecondaryText, it) }
    }
    Text(text, bg.padding(horizontal = 9.3.dp, vertical = 4.dp), color = fg, fontSize = 11.3.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, maxLines = 1)
}

/** Tap opens the alert, long-press offers Pause / Resume / Delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlertTile(
    a: AlertView, tag: String, isNew: Boolean, onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    modifier: Modifier, content: @Composable BoxScope.() -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier.then(if (isNew) Modifier.springDropIn(a.id) else Modifier).testTag(tag)) {
        Box(Modifier.matchParentSize().combinedClickable(onClick = { onOpen(a.id) }, onLongClick = { menu = true })) { content() }
        DropdownMenu(menu, { menu = false }) {
            if (a.effectiveStatus() != AlertStatus.ENDED) DropdownMenuItem(
                text = { Text(if (a.paused) "Resume" else "Pause") }, onClick = { menu = false; onSetPaused(a.id, !a.paused) },
            )
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete(a.id) })
        }
    }
}

/** The spotlight: 315 dp tall, 32 dp corners, glow in the accent colour; pill, title, details line and seat crumbs over the scrim. */
@Composable
private fun Hero(
    a: AlertView, posters: Map<String, String?>, now: Long, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(32.dp)
    val muted = t.text.copy(alpha = 0.72f)
    AlertTile(
        a, "hero-${a.id}", isNew, onOpen, onSetPaused, onDelete,
        Modifier.padding(start = CardMargin, end = CardMargin, bottom = 16.dp).fillMaxWidth().height(315.dp)
            .shadow(22.dp, shape, ambientColor = t.accent.copy(alpha = 0.45f), spotColor = t.accent.copy(alpha = 0.45f)).clip(shape).background(t.bg),
    ) {
        Art(a.spec.eventCode?.let { posters[it] }, 0, Modifier.sharedPoster(a.id))
        Box(Modifier.fillMaxSize().scrim(t.bg))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 18.7.dp, end = 18.7.dp, bottom = 16.dp)) {
            HomePill(a.heroPill(now), a.effectiveStatus())
            Text(
                a.spec.movieTitle, Modifier.padding(top = 8.dp).sharedTitle(a.id), color = t.text, fontFamily = t.titleFamily, fontSize = 29.3.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(a.heroLine(), Modifier.padding(top = 2.dp), color = Contrast.ensure(muted.compositeOver(t.bg), t.bg), fontSize = 12.7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val seats = a.heroSeats()
            if (seats.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { seats.forEach { SeatCrumb(it) } }
        }
    }
}

@Composable
private fun SeatCrumb(id: String) {
    val t = LocalSeatCueTokens.current
    val color = Contrast.ensure(t.accent, t.bg)
    Text(
        id, Modifier.border(2.dp, color, RoundedCornerShape(topStart = 6.7.dp, topEnd = 6.7.dp, bottomStart = 2.7.dp, bottomEnd = 2.7.dp))
            .padding(horizontal = 6.7.dp, vertical = 2.7.dp),
        color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    )
}

/** A strip tile: half the content width x 157 dp, 21 dp corners, pill and one-line title over the scrim. */
@Composable
private fun StripTile(
    a: AlertView, index: Int, width: androidx.compose.ui.unit.Dp, posters: Map<String, String?>, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(21.dp)
    AlertTile(a, "tile-${a.id}", isNew, onOpen, onSetPaused, onDelete, Modifier.width(width).height(157.dp).clip(shape).background(t.bg)) {
        Art(a.spec.eventCode?.let { posters[it] }, index + 1)
        Box(Modifier.fillMaxSize().scrim(t.bg))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.7.dp, end = 10.7.dp, bottom = 9.3.dp)) {
            HomePill(a.pillLabel(short = true), a.effectiveStatus())
            Text(a.spec.movieTitle, Modifier.padding(top = 4.dp), color = t.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
