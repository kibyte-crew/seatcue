package app.seatcue.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarData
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import app.seatcue.ui.motion.rememberMotionEnabled
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.R
import app.seatcue.appGraph
import app.seatcue.ui.kit.BottomFadeBox
import coil3.compose.AsyncImage
import app.seatcue.core.bms.City
import app.seatcue.core.bms.Movie
import app.seatcue.core.bms.PosterArt
import app.seatcue.ui.kit.icons.SymbolIcons
import app.seatcue.ui.create.MonogramTile
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.seatcue.core.model.AlertStatus
import app.seatcue.data.AlertView
import app.seatcue.data.Prefs
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.city.CityPickerSheet
import app.seatcue.ui.components.cardSurface
import app.seatcue.ui.kit.chipTextColor
import app.seatcue.ui.kit.opticalCentred
import app.seatcue.ui.kit.opticalPadding
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.SkeletonCard
import app.seatcue.ui.motion.springDropIn
import app.seatcue.ui.theme.Contrast
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import app.seatcue.ui.theme.SeatCueTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TICK_MS = 15_000L
private val SidePad = 21.3.dp
private val CardMargin = 16.dp
private val StripGap = 12.dp
private val TileGap = 10.dp

/** "My Alerts": the app's front door. Holds the ViewModel; [HomeContent] is the stateless screen. */
@Composable
fun HomeScreen(
    onOpenAlert: (Long) -> Unit, onOpenDetails: (Long) -> Unit, onCreate: () -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit,
    /** An alert Alert details asked to delete: Home deletes it with its own undo, then calls [onDeleteRequestHandled]. */
    deleteRequest: Long? = null, onDeleteRequestHandled: () -> Unit = {},
) {
    val context = LocalContext.current
    val vm: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val state by vm.state.collectAsState()
    val posters by vm.posters.collectAsState()
    val nowShowing by vm.nowShowing.collectAsState()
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
    val noAlerts = !state.loading && state.total == 0
    LaunchedEffect(noAlerts, city) { if (noAlerts && city != null) vm.loadNowShowing(city!!) }
    HomeContent(
        state, posters, now, city, { cities }, onOpenAlert, onCreate, vm::setPaused, vm::delete, vm::undoDelete, onOpenSetup, onOpenSettings,
        onLoadCities = vm::loadCities, onPickCity = vm::pickCity, onOpenDetails = onOpenDetails, deleteRequest = deleteRequest, onDeleteRequestHandled = onDeleteRequestHandled,
        nowShowing = nowShowing,
    )
}

/** Wall-clock time, refreshed every ~15 s while the screen is visible (so "2m ago" stays true). */
@Composable
internal fun rememberNow(): State<Long> {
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
    state: HomeState, posters: Map<String, PosterArt?>, now: Long, city: City?, cities: () -> CityListState,
    onOpen: (Long) -> Unit, onCreate: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    onUndoDelete: (Long) -> Unit, onOpenSetup: () -> Unit, onOpenSettings: () -> Unit, onLoadCities: () -> Unit, onPickCity: (City) -> Unit,
    /** Where an alert without a current match opens ([onOpen] is the match screen). */
    onOpenDetails: (Long) -> Unit,
    deleteRequest: Long? = null, onDeleteRequestHandled: () -> Unit = {},
    /** Now-showing movies for the first-run collage; empty (not loaded, offline) draws monogram tiles. */
    nowShowing: List<Movie> = emptyList(),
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
    LaunchedEffect(deleteRequest) { if (deleteRequest != null) { deleteWithUndo(deleteRequest); onDeleteRequestHandled() } }
    // A tap opens the match when the alert has one, else its details.
    val open: (Long) -> Unit = { id ->
        if ((listOfNotNull(state.spotlight) + state.others).firstOrNull { it.id == id }?.effectiveStatus() == AlertStatus.MATCH_FOUND) onOpen(id) else onOpenDetails(id)
    }
    val empty = !state.loading && state.total == 0
    // The empty state has its own Create button, so the pill stays away there.
    val pillShown = !state.loading && state.calm == null && !empty
    // Alerts present when the first data arrived are simply there; only ones created afterwards fall in.
    val baseline = remember(state.loading) { (listOfNotNull(state.spotlight) + state.others).map { it.id }.toSet() }
    fun isNew(a: AlertView) = !state.loading && a.id !in baseline

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
        // Behind the pill (not the undo bar, which stays above it): the last tile fades out instead of being cut by the pill, and the page background shows where it went.
        BottomFadeBox(
            CreatePillHeight + 21.3.dp + 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(), Modifier.fillMaxSize(), enabled = pillShown,
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().testTag("home-scroll").verticalScroll(rememberScrollState())) {
                Header(state, city, onOpenSettings, onOpenCities = { picking.value = true; onLoadCities() })
                if (state.atRisk) RiskPill(state.riskIssues.ifEmpty { listOf("Setup needed") }, onOpenSetup)
                when {
                    state.loading -> Column(Modifier.padding(horizontal = CardMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SkeletonCard(Modifier.testTag("skeleton")); SkeletonCard(Modifier.testTag("skeleton"))
                    }
                    empty -> EmptyState(nowShowing, onCreate)
                    else -> {
                        state.spotlight?.let { Hero(it, posters, now, isNew(it), open, onSetPaused, deleteWithUndo) }
                        state.calm?.let { CalmCard(it.body, onCreate) }
                        state.gridLabel?.let { SectionLabel(it) }
                        if (state.others.isNotEmpty()) Column(
                            Modifier.fillMaxWidth().padding(horizontal = CardMargin).testTag("grid"), verticalArrangement = Arrangement.spacedBy(StripGap),
                        ) {
                            // Three tiles per row, each a third of the content width; a short last row leaves its right cells empty.
                            state.others.chunked(3).forEachIndexed { row, group ->
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                                    group.forEachIndexed { col, a -> Box(Modifier.weight(1f).fillMaxHeight()) { StripTile(a, row * 3 + col, posters, isNew(a), open, onSetPaused, deleteWithUndo) } }
                                    repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
                // Room under the last tile for the floating pill (its height + its margin + a gap); none when the pill is hidden.
                Spacer(Modifier.navigationBarsPadding().height(if (pillShown) CreatePillHeight + 21.3.dp + 16.dp else 16.dp))
            }
        }
        SnackbarHost(
            snackbars, Modifier.align(Alignment.BottomStart).navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = if (pillShown) CreatePillHeight + 21.3.dp + 8.dp else 16.dp),
        ) { UndoBar(it) }
        if (pillShown) CreatePill(onCreate, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 21.3.dp))
        CitySheetHost(picking, city, cities, onLoadCities, onPickCity)
    }
}

/**
 * The city sheet, composed shortly after Home first appears and kept (hidden) afterwards, so opening it is only a slide.
 * Reads the city list here, not in Home, so list updates only recompose the sheet.
 */
@Composable
private fun CitySheetHost(picking: MutableState<Boolean>, current: City?, cities: () -> CityListState, onRetry: () -> Unit, onPick: (City) -> Unit) {
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; warm = true }
    if (warm || picking.value) CityPickerSheet(
        current = current, state = cities(), onRetry = onRetry, onPick = { picking.value = false; onPick(it) },
        onDismiss = { picking.value = false }, visible = picking.value,
    )
}

/** "My Alerts" with the settings gear and the city chip on its right; the subtitle under it. */
@Composable
private fun Header(state: HomeState, city: City?, onOpenSettings: () -> Unit, onOpenCities: () -> Unit) {
    val t = LocalSeatCueTokens.current
    // The row is 48 dp high (the city chip's touch target) where it used to be 44, so the top padding and the subtitle's gap give back 2 dp each: the title and subtitle stay where the mock has them.
    Column(Modifier.fillMaxWidth().padding(start = SidePad, end = 12.dp, top = 6.dp, bottom = 13.3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // At large text "My Alerts" wraps onto a second line, and ends in an ellipsis if even that is too wide, instead of being cut off.
            Text(
                "My Alerts", Modifier.weight(1f), color = t.text, fontFamily = t.titleFamily, fontSize = 29.3.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            GearButton(onOpenSettings)
            CityChip(city?.name, onOpenCities)
        }
        if (state.total > 0) {
            val muted = Contrast.ensure(t.muted, t.bg)
            // Problems are coloured: failing/stopped in the failure colour, setup issues in amber; the rest stays muted.
            val text = buildAnnotatedString {
                state.subtitle.split(" · ").forEachIndexed { i, part ->
                    if (i > 0) withStyle(SpanStyle(color = muted)) { append(" · ") }
                    val color = when {
                        part.endsWith("failing") || part.endsWith("stopped") -> t.failure
                        part.endsWith("issue") || part.endsWith("issues") -> Contrast.ensure(Amber, t.bg)
                        else -> muted
                    }
                    withStyle(SpanStyle(color = color)) { append(part) }
                }
            }
            Text(text, Modifier.padding(top = 0.7.dp, end = 9.dp).semantics { contentDescription = state.subtitle }, fontSize = 13.3.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val CityChipMaxWidth = 164.dp

@Composable
private fun CityChip(name: String?, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val ink = Contrast.ensure(t.text, t.bg.compositeOver(t.card))
    // The pin and chevron are sized in sp like the name (so they grow with the phone's font size) and are clearly larger than its capitals.
    val pinSize = with(LocalDensity.current) { 22.sp.toDp() }
    val chevronSize = with(LocalDensity.current) { 20.sp.toDp() }
    // The touch target is 48 dp high; the pill inside is at least 36 dp (it grows with the text) and at most CityChipMaxWidth wide, a longer name ends in an ellipsis.
    Box(
        Modifier.padding(start = 4.dp).widthIn(max = CityChipMaxWidth).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).testTag("city-chip"),
        contentAlignment = Alignment.Center,
    ) {
        // The same glass as every card, so the pill belongs to the page instead of being a flat grey slab.
        Row(
            Modifier.heightIn(min = 36.dp).cardSurface(CircleShape).padding(start = 10.dp, end = 8.dp).testTag("city-pill"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SymbolIcons.LocationOnFilled, contentDescription = null, tint = ink, modifier = Modifier.size(pinSize).testTag("city-pin"))
            Text(
                name ?: "Choose city", Modifier.weight(1f, fill = false).padding(start = 6.dp).opticalCentred(14.sp), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(SymbolIcons.ExpandMore, contentDescription = null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(chevronSize))
        }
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

private val Amber = Color(0xFFFFB547)

// Material "arrow_forward", 24 x 24 viewport.
private val ArrowPath = androidx.compose.ui.graphics.vector.PathParser().parsePathString(
    "M16.175,13H5q-0.425,0 -0.712,-0.288T4,12t0.288,-0.712T5,11h11.175l-4.9,-4.9q-0.3,-0.3 -0.288,-0.7t0.313,-0.7q0.3,-0.275 0.7,-0.288t0.7,0.288l6.6,6.6q0.15,0.15 0.213,0.325t0.062,0.375t-0.062,0.375t-0.213,0.325l-6.6,6.6q-0.275,0.275 -0.687,0.275T11.3,19.3q-0.3,-0.3 -0.3,-0.712t0.3,-0.713z",
).toPath()

/** The "island pill": a compact black capsule with an amber dot, the issue in short words and "Fix"; the whole pill opens Setup. */
@Composable
private fun RiskPill(issues: List<String>, onOpenSetup: () -> Unit) {
    val label = if (issues.size == 1) issues[0] else "${issues.size} setup issues"
    // The touch target is 48 dp tall; the capsule inside it is ~36 dp.
    Box(
        Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("risk-banner").heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Fix setup issue", onClick = onOpenSetup),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.shadow(10.dp, CircleShape, ambientColor = Amber.copy(alpha = 0.12f), spotColor = Amber.copy(alpha = 0.12f))
                .background(Color.Black, CircleShape).border(1.dp, Amber.copy(alpha = 0.25f), CircleShape).clip(CircleShape)
                .heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.padding(horizontal = 4.dp).size(8.dp).drawBehind { drawCircle(Amber.copy(alpha = 0.2f), radius = size.width / 2 + 4.dp.toPx()) }.background(Amber, CircleShape))
            Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).opticalCentred(12.5.sp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Fix", Modifier.opticalCentred(12.5.sp), color = Amber, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Canvas(Modifier.size(14.dp)) { scale(size.width / 24f, pivot = Offset.Zero) { drawPath(ArrowPath, Amber) } }
            }
        }
    }
}

/** The "Alert deleted" bar: the card colour made opaque over the background, a hairline, the text colour for the message and the accent for Undo. */
@Composable
internal fun UndoBar(data: SnackbarData) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(24.dp)
    val accent = Contrast.ensure(t.accent, t.card.compositeOver(t.bg))
    Row(
        Modifier.fillMaxWidth().testTag("undo-bar").clip(shape).background(t.card.compositeOver(t.bg)).border(1.dp, t.hairline, shape)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(data.visuals.message, Modifier.weight(1f).opticalPadding(top = 15.dp, bottom = 15.dp, fontSize = 14.sp), color = t.text, fontSize = 14.sp)
        data.visuals.actionLabel?.let { label ->
            Row(
                Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { data.performAction() }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_undo), null, Modifier.size(18.dp), tint = accent)
                Text(label, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** The soft line colour on the spotlight and calm cards: the text colour at 72 % over the page, read at 4.5:1 on it and on glass over it, and at 3:1 on glass over a backdrop shape. */
internal fun SeatCueTokens.cardMuted(): Color = Contrast.ensureTwoTier(text.copy(alpha = 0.72f).compositeOver(bg), listOf(bg) + glass.page, glass.shapes)

/** Shown instead of the spotlight when every alert is paused or ended: says so, and offers Create. */
@Composable
private fun CalmCard(body: String, onCreate: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(32.dp)
    val muted = t.cardMuted()
    Column(
        Modifier.padding(start = CardMargin, end = CardMargin, bottom = 16.dp).fillMaxWidth().testTag("calm-card")
            .cardSurface(shape, opaque = true).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_eye_off), null, Modifier.size(32.dp), tint = muted)
        Text("Nothing is being watched", Modifier.padding(top = 10.dp).semantics { heading() }, color = t.text, fontFamily = t.titleFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(body, Modifier.padding(top = 6.dp), color = muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        Box(
            Modifier.padding(top = 14.dp).heightIn(min = 48.dp).clip(CircleShape).background(t.primaryBrush)
                .clickable(role = Role.Button, onClick = onCreate).padding(horizontal = 26.7.dp),
            contentAlignment = Alignment.Center,
        ) { Text("+ Create alert", color = chipTextColor(t, true), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}

/** The small heading above the grid ("Ended", "Your alerts"). */
@Composable
private fun SectionLabel(text: String) {
    val t = LocalSeatCueTokens.current
    Text(
        text, Modifier.padding(start = SidePad, end = SidePad, bottom = 8.dp).semantics { heading() }, color = Contrast.ensure(t.muted, t.bg),
        fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
    )
}

/** First run: a fanned collage of now-showing posters, the pitch, a Create button and a three-step strip. */
@Composable
private fun EmptyState(nowShowing: List<Movie>, onCreate: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val muted = t.cardMuted()
    Column(Modifier.fillMaxWidth().testTag("empty-state"), horizontalAlignment = Alignment.CenterHorizontally) {
        PosterCollage(nowShowing, Modifier.padding(top = 20.dp))
        Text(
            "Never miss the seats you want", Modifier.padding(top = 24.dp, start = SidePad, end = SidePad).semantics { heading() },
            color = t.text, fontFamily = t.titleFamily, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp, textAlign = TextAlign.Center,
        )
        Text(
            "SeatCue watches BookMyShow and rings when seats open.", Modifier.padding(top = 8.dp, start = 32.dp, end = 32.dp),
            color = Contrast.ensure(t.muted, t.bg), fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        Row(
            Modifier.padding(top = 24.dp).testTag("empty-create").heightIn(min = 48.dp).clip(CircleShape).background(t.primaryBrush)
                .clickable(role = Role.Button, onClick = onCreate).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(SymbolIcons.Add, null, Modifier.size(20.dp), tint = chipTextColor(t, true))
            Text("Create your first alert", color = chipTextColor(t, true), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Column(
            Modifier.padding(top = 28.dp, start = CardMargin, end = CardMargin).fillMaxWidth().testTag("how-it-works")
                .cardSurface(RoundedCornerShape(24.dp), opaque = true).padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Text("HOW IT WORKS", Modifier.padding(start = 6.dp, bottom = 12.dp), color = muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Row(verticalAlignment = Alignment.Top) {
                HowStep(SymbolIcons.Search, "Pick a movie", Modifier.weight(1f))
                HowArrow(muted)
                HowStep(SymbolIcons.EventSeat, "Choose seats", Modifier.weight(1f))
                HowArrow(muted)
                HowStep(SymbolIcons.Alarm, "We ring you", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HowStep(icon: ImageVector, label: String, modifier: Modifier) {
    val t = LocalSeatCueTokens.current
    Column(modifier.testTag("how-step"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(t.text.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = t.text)
        }
        Text(label, Modifier.padding(top = 6.dp), color = t.text, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HowArrow(color: Color) {
    Text("\u203A", Modifier.padding(top = 6.dp).clearAndSetSemantics { }, color = color, fontSize = 22.sp)
}

private val CollageTitles = listOf("Now Showing", "Coming Soon", "Opening Day")

/**
 * Three fanned 2:3 tiles: the first now-showing movie in front, two more tilted behind. Movies with a poster come first; a tile without
 * a poster (or whose poster fails) is the monogram tile from Create, and with no movies at all the three are neutral monograms.
 */
@Composable
private fun PosterCollage(nowShowing: List<Movie>, modifier: Modifier) {
    val picks = (nowShowing.sortedByDescending { it.posterUrl != null }.take(3).map { it.title to it.posterUrl } + CollageTitles.map { it to null }).take(3)
    // Back-left, back-right, front: the front tile is the first pick.
    val slots = listOf(Triple(picks[1], -12f, (-82).dp), Triple(picks[2], 12f, 82.dp), Triple(picks[0], 0f, 0.dp))
    Box(modifier.fillMaxWidth().height(176.dp).testTag("poster-collage"), contentAlignment = Alignment.Center) {
        slots.forEachIndexed { i, (pick, angle, dx) ->
            val front = i == 2
            val w = if (front) 104.dp else 88.dp
            Box(
                Modifier.offset(x = dx, y = if (front) 0.dp else 8.dp).size(w, w * 1.5f).graphicsLayer { rotationZ = angle }
                    .shadow(8.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).testTag("collage-tile"),
            ) {
                var failed by remember(pick.second) { mutableStateOf(false) }
                MonogramTile(pick.first, Modifier.fillMaxSize(), textSize = if (front) 22 else 18)
                if (pick.second != null && !failed) AsyncImage(
                    pick.second, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().testTag("collage-poster"),
                    onError = { failed = true },
                )
            }
        }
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

/**
 * Art for a 2:3 poster slot: the portrait poster, else the banner cropped to 2:3 (cover), else the mock's placeholder gradient
 * [fallback]. A branch whose image fails to load hands over to the next one. The tags name the branch for tests.
 */
@Composable
private fun PortraitArt(art: PosterArt?, fallback: Int) {
    var portraitFailed by remember(art?.posterUrl) { mutableStateOf(false) }
    var bannerFailed by remember(art?.landscapeUrl) { mutableStateOf(false) }
    when {
        art?.posterUrl != null && !portraitFailed -> AsyncImage(
            model = art.posterUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().testTag("art-portrait"), onError = { portraitFailed = true },
        )
        art?.landscapeUrl != null && !bannerFailed -> AsyncImage(
            model = art.landscapeUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().testTag("art-banner-crop"), onError = { bannerFailed = true },
        )
        else -> {
            val c = Placeholders[fallback.mod(Placeholders.size)]
            Box(Modifier.fillMaxSize().testTag("art-gradient").drawBehind {
                drawRect(Brush.linearGradient(0f to c[0], 0.55f to c[1], 1f to c[2], start = Offset(size.width * 0.63f, 0f), end = Offset(size.width * 0.37f, size.height)))
            })
        }
    }
}

/** Status pill ([compact] for poster tiles: 10 sp, 8 dp corners): the primary gradient for a match, the failure tint for failing, the secondary pill colours otherwise. */
@Composable
private fun HomePill(text: String, status: AlertStatus, compact: Boolean = false) {
    val t = LocalSeatCueTokens.current
    val shape = if (compact) RoundedCornerShape(8.dp) else CircleShape
    val (bg, fg) = when (status) {
        AlertStatus.MATCH_FOUND -> Modifier.background(t.primaryBrush, shape) to chipTextColor(t, true)
        AlertStatus.FAILING, AlertStatus.STOPPED -> t.failure.copy(alpha = 0.16f).compositeOver(t.bg).let { Modifier.background(it, shape) to Contrast.ensure(t.failure, it) }
        else -> t.pillSecondaryBg.compositeOver(t.bg).let { Modifier.background(it, shape) to Contrast.ensure(t.pillSecondaryText, it) }
    }
    val fontSize = if (compact) 9.sp else 11.3.sp
    // The Box carries the padding so the pill (tag "home-pill") and its text ("home-pill-text") are separate boxes: 5.5 / 6.5 dp of visible space above the capitals and below the baseline.
    Box(bg.padding(horizontal = if (compact) 6.dp else 9.3.dp, vertical = if (compact) 5.5.dp else 6.5.dp).testTag("home-pill")) {
        Text(
            text, Modifier.testTag("home-pill-text").opticalCentred(fontSize), color = fg, fontSize = fontSize, fontWeight = FontWeight.Bold, letterSpacing = if (compact) 0.4.sp else 0.5.sp, maxLines = 1,
        )
    }
}

/** Tap opens the alert, long-press offers Pause / Resume / Delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlertTile(
    a: AlertView, tag: String, isNew: Boolean, onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
    modifier: Modifier, rippleShape: Shape = RectangleShape, content: @Composable BoxScope.() -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    // Where the finger last went down, in the tile's own coordinates: the menu opens right below it.
    var touch by remember { mutableStateOf(IntOffset.Zero) }
    Box(modifier.then(if (isNew) Modifier.springDropIn(a.id) else Modifier).testTag(tag)) {
        Box(
            Modifier.fillMaxWidth().clip(rippleShape)
                .pointerInput(Unit) { awaitEachGesture { touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position.round() } }
                .combinedClickable(onClick = { onOpen(a.id) }, onLongClick = { menu = true }),
        ) { content() }
        if (menu) AlertMenu(a, touch, { menu = false }, onSetPaused, onDelete)
    }
}

/**
 * The long-press menu: a glass card popup of 48 dp rows (20 dp icon + label), the destructive Delete last, after a divider; an outside tap dismisses it.
 * It opens just below the press point [touch] (the tile's coordinates), above it near the bottom of the screen ([alertMenuPosition]), and eases in
 * (scale and fade, 140 ms) unless motion is off.
 */
@Composable
private fun AlertMenu(a: AlertView, touch: IntOffset, onDismiss: () -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(16.dp)
    val motion = rememberMotionEnabled()
    val density = LocalDensity.current
    val bottomReserved = WindowInsets.navigationBars.getBottom(density)
    val provider = remember(touch, density, bottomReserved) {
        with(density) { AlertMenuPositionProvider(touch, gap = 8.dp.roundToPx(), margin = 12.dp.roundToPx(), leftOverhang = 16.dp.roundToPx(), bottomReserved = bottomReserved) }
    }
    val enter = remember { Animatable(if (motion) 0f else 1f) }
    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        LaunchedEffect(Unit) { if (enter.value < 1f) enter.animateTo(1f, tween(140)) }
        Column(Modifier.testTag("alert-menu").graphicsLayer {
            val p = enter.value
            alpha = p; scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p; transformOrigin = TransformOrigin(0.15f, 0.5f)
        }.width(IntrinsicSize.Max).widthIn(min = 180.dp).cardSurface(shape, opaque = true).padding(vertical = 4.dp)) {
            if (a.effectiveStatus() != AlertStatus.ENDED) {
                AlertMenuRow(if (a.paused) SymbolIcons.PlayArrow else SymbolIcons.Pause, if (a.paused) "Resume" else "Pause", t.text) { onDismiss(); onSetPaused(a.id, !a.paused) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            }
            AlertMenuRow(SymbolIcons.Delete, "Delete", Contrast.ensure(t.failure, t.card.compositeOver(t.bg))) { onDismiss(); onDelete(a.id) }
        }
    }
}

@Composable
private fun AlertMenuRow(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(label, color = color, fontSize = 15.sp, maxLines = 1)
    }
}

/**
 * A soft [color] glow around [shape], painted only OUTSIDE it. (An elevation `shadow()` shows through a translucent glass card as a dark box
 * behind its content, because the platform only skips the shadow inside an opaque outline.)
 */
internal fun Modifier.outerGlow(shape: Shape, color: Color, radius: Dp): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val androidPath = path.asAndroidPath()
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        this.color = color.toArgb()
        maskFilter = android.graphics.BlurMaskFilter(radius.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    onDrawBehind {
        clipPath(path, ClipOp.Difference) {
            drawIntoCanvas { canvas -> canvas.nativeCanvas.drawPath(androidPath, paint) }
        }
    }
}

/** The spotlight: a card with the 2:3 poster on the left (a third of the width) and, bottom-aligned beside it, the pill, title, date line and venue line; seat crumbs under the details. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(
    a: AlertView, posters: Map<String, PosterArt?>, now: Long, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    val shape = RoundedCornerShape(32.dp)
    val muted = t.cardMuted()
    // "Thu 17 Dec · 6:00 PM · ALLU Kokapet · 2D": date and time on one line, the venue (and format) on the next. A status detail has no " · " and stays one line.
    val parts = a.heroLine().split(" · ")
    val whenLine = if (parts.size >= 3) parts.take(2).joinToString(" · ") else a.heroLine()
    val whereLine = if (parts.size >= 3) parts.drop(2).joinToString(" · ") else null
    AlertTile(
        a, "hero-${a.id}", isNew, onOpen, onSetPaused, onDelete,
        Modifier.padding(start = CardMargin, end = CardMargin, bottom = 16.dp).fillMaxWidth()
            .outerGlow(shape, t.accent.copy(alpha = 0.3f), 22.dp)
            .cardSurface(shape, opaque = true),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f).aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp)).testTag("hero-art-${a.id}")) {
                    PortraitArt(a.spec.eventCode?.let { posters[it] }, 0)
                }
                Column(Modifier.weight(2f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                    HomePill(a.heroPill(now), a.effectiveStatus())
                    Text(
                        a.spec.movieTitle, Modifier.padding(top = 8.dp).testTag("hero-title-${a.id}"), color = t.text, fontFamily = t.titleFamily,
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(whenLine, Modifier.padding(top = 3.dp), color = muted, fontSize = 12.7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (whereLine != null) Text(whereLine, color = muted, fontSize = 12.7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val seats = a.heroSeats()
                    if (seats.isNotEmpty()) {
                        // More than ten: the first ten and a muted "+N" pill, so the column never grows without bound.
                        val shown = seats.take(MAX_SEAT_PILLS)
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            shown.forEach { SeatCrumb(it) }
                            if (shown.size < seats.size) (seats.size - shown.size).let { n -> SeatCrumb("+$n", if (n == 1) "1 more seat" else "$n more seats", muted = true) }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_SEAT_PILLS = 10

/**
 * One picked seat: a 24 dp pill as wide as its label plus 10 dp each side, the 12 sp label centred on one line, accent tinted with a 1 dp accent border.
 * The overflow pill ([muted]) has a hairline border and no tint.
 */
@Composable
private fun SeatCrumb(id: String, description: String? = null, muted: Boolean = false) {
    val t = LocalSeatCueTokens.current
    val color = if (muted) t.cardMuted() else Contrast.ensure(t.accent, t.bg)
    Box(
        Modifier.testTag("seat-crumb").then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .height(24.dp).then(if (muted) Modifier else Modifier.background(color.copy(alpha = 0.14f), CircleShape))
            .border(1.dp, if (muted) t.hairline else color.copy(alpha = 0.6f), CircleShape).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            id, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp, maxLines = 1, softWrap = false,
            style = TextStyle(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)),
        )
    }
}

/** A grid tile: the whole 2:3 poster (14 dp corners) with the pill on its top-left, then the title (up to two lines) below it. Tiles in a row share a height. */
@Composable
private fun StripTile(
    a: AlertView, index: Int, posters: Map<String, PosterArt?>, isNew: Boolean,
    onOpen: (Long) -> Unit, onSetPaused: (Long, Boolean) -> Unit, onDelete: (Long) -> Unit,
) {
    val t = LocalSeatCueTokens.current
    AlertTile(a, "tile-${a.id}", isNew, onOpen, onSetPaused, onDelete, Modifier.fillMaxSize(), RoundedCornerShape(14.dp)) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).testTag("tile-art-${a.id}")) {
                PortraitArt(a.spec.eventCode?.let { posters[it] }, index + 1)
                Box(Modifier.align(Alignment.TopStart).padding(6.dp).testTag("tile-pill-${a.id}")) { HomePill(a.pillLabel(short = true), a.effectiveStatus(), compact = true) }
            }
            Text(
                a.spec.movieTitle, Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp).testTag("tile-title-${a.id}"),
                color = t.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
