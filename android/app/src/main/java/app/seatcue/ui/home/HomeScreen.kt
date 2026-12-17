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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.cos
import kotlin.math.sin

private const val TICK_MS = 15_000L
private val SidePad = 21.3.dp
private val CardMargin = 16.dp

/** "My Alerts": the app's front door. Holds the ViewModel; [HomeContent] is the stateless screen. */
@Composable
fun HomeScreen(onOpenAlert: (Long) -> Unit, onCreate: () -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val state by vm.state.collectAsState()
    val posters by vm.posters.collectAsState()
    val cities by vm.cityList.collectAsState()
    val city by context.appGraph.prefs.defaultCity.collectAsState(null)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        // Back from a system settings screen (battery, notifications...) the checklist may have changed.
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.onResume() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val now by rememberNow()
    HomeContent(
        state, posters, now, city, cities, onOpenAlert, onCreate, vm::setPaused, vm::delete, vm::undoDelete, onOpenSetup, onOpenSettings,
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
    state: HomeState, posters: Map<String, String?>, now: Long, city: City?, cities: CityListState,
    onOpen: (Long) -> Unit, onCreate: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    onUndoDelete: (Long) -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit, onLoadCities: () -> Unit, onPickCity: (City) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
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
            Header(state, city, onOpenSettings, onOpenCities = { picking = true; onLoadCities() })
            if (state.atRisk) RiskBanner(onOpenSetup)
            when {
                state.loading -> Column(Modifier.padding(horizontal = CardMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.testTag("skeleton"))
                }
                empty -> EmptyState()
                else -> {
                    val hero = state.spotlight!!
                    Hero(hero, posters, now, isNew(hero), onOpen, onSetPaused, deleteWithUndo)
                    if (state.others.isNotEmpty()) Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CardMargin).testTag("strip"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.others.forEachIndexed { i, a -> StripTile(a, i, posters, isNew(a), onOpen, onSetPaused, deleteWithUndo) }
                    }
                }
            }
            // Room under the last tile for the floating pill (its height + its margin + a gap).
            Spacer(Modifier.navigationBarsPadding().height(CreatePillHeight + 21.3.dp + 16.dp))
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = CreatePillHeight + 21.3.dp + 8.dp))
        if (!state.loading) CreatePill(onCreate, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 21.3.dp))
    }
    if (picking) CityPickerSheet(
        current = city, state = cities, onRetry = onLoadCities, onPick = { picking = false; onPickCity(it) }, onDismiss = { picking = false },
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

/** Settings entry: a drawn gear (a glyph would render as a coloured emoji on some phones). */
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
            val c = center; val r = size.minDimension / 2
            val w = 2.dp.toPx()
            drawCircle(color, radius = r * 0.55f, center = c, style = Stroke(w))
            drawCircle(color, radius = r * 0.2f, center = c, style = Stroke(w))
            repeat(8) { i ->
                val a = Math.toRadians(i * 45.0)
                val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
                drawLine(color, Offset(c.x + dx * r * 0.62f, c.y + dy * r * 0.62f), Offset(c.x + dx * r * 0.95f, c.y + dy * r * 0.95f), strokeWidth = w * 1.4f, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun RiskBanner(onOpenSetup: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(horizontal = CardMargin).padding(bottom = 16.dp).fillMaxWidth().testTag("risk-banner")
            .background(t.card, shape).border(1.dp, t.hairline, shape).clip(shape).clickable(onClick = onOpenSetup).padding(horizontal = 15.3.dp, vertical = 13.7.dp),
    ) {
        Text("Background watching may be unreliable", color = Contrast.ensure(t.warning, t.card.compositeOver(t.bg)), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("A phone setting can stop SeatCue from catching seats. Tap to fix.", Modifier.padding(top = 2.dp), color = t.text, fontSize = 14.sp)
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

/** A strip tile: 158 x 157 dp, 21 dp corners, pill and one-line title over the scrim. */
@Composable
private fun StripTile(
    a: AlertView, index: Int, posters: Map<String, String?>, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(21.dp)
    AlertTile(a, "tile-${a.id}", isNew, onOpen, onSetPaused, onDelete, Modifier.width(158.dp).height(157.dp).clip(shape).background(t.bg)) {
        Art(a.spec.eventCode?.let { posters[it] }, index + 1)
        Box(Modifier.fillMaxSize().scrim(t.bg))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.7.dp, end = 10.7.dp, bottom = 9.3.dp)) {
            HomePill(a.pillLabel(short = true), a.effectiveStatus())
            Text(a.spec.movieTitle, Modifier.padding(top = 4.dp), color = t.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
