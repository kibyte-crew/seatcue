package app.seatcue.ui.create

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import app.seatcue.core.bms.City
import app.seatcue.ui.city.CityListState
import app.seatcue.ui.city.CityPickerSheet
import app.seatcue.ui.kit.BottomFade
import app.seatcue.ui.kit.SidePad
import app.seatcue.ui.kit.StepCtaDock
import app.seatcue.ui.kit.StepCtaIcon
import app.seatcue.ui.kit.StepScaffold
import app.seatcue.ui.theme.Contrast
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.appGraph
import app.seatcue.data.Intervals
import app.seatcue.ui.components.LightSweep
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.MotionSpec
import app.seatcue.ui.motion.rememberMotionEnabled
import app.seatcue.ui.motion.rememberSlideMotion
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val STEP_TITLES = mapOf(
    Step.MOVIE to "Pick a movie", Step.THEATRES to "Theatres & dates", Step.SHOW to "Which show?", Step.SEATS to "Seats", Step.REVIEW to "Review",
)

/**
 * Holds the ViewModel; [CreateContent] is the screen. [onDone] runs after the save's light sweep, [onExit] when Back leaves the first step.
 * [from] is the id of an ended alert to start again from ("Watch again"): its choices are pre-filled, without the dates.
 */
@Composable
fun CreateScreen(onDone: () -> Unit, onExit: () -> Unit, from: Long? = null) {
    val context = LocalContext.current
    val vm: CreateViewModel = viewModel(factory = CreateViewModel.factory(context))
    val graph = context.appGraph
    val intervals by graph.intervals.collectAsState()
    val ntfy by graph.prefs.ntfy.collectAsState(null)
    LaunchedEffect(from) {
        if (from != null) graph.repository.observeAlerts().first().firstOrNull { it.id == from }?.let { vm.prefill(it.spec) }
    }
    CreateContent(vm, intervals, ntfy?.topic, onDone, onExit)
}

@Composable
fun CreateContent(
    vm: CreateViewModel, intervals: Intervals, ntfyTopic: String?, onDone: () -> Unit, onExit: () -> Unit,
    today: LocalDate = LocalDate.now(ZoneId.of("Asia/Kolkata")),
) {
    val t = LocalSeatCueTokens.current
    val appearance = LocalAppearance.current
    val state by vm.state.collectAsState()
    val motion = rememberMotionEnabled()
    val slide = rememberSlideMotion()
    val picking = remember { mutableStateOf(false) }
    // Leaving from the first step with something chosen asks first ("Watch again" opens pre-filled, so it asks too); with nothing chosen it just leaves.
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val back = { if (!vm.back()) { if (vm.state.value.draft.hasChoices) confirmLeave = true else onExit() } }
    BackHandler { back() }
    // The save plays a light sweep over the screen, then hands over to Home (where the new card springs in).
    LaunchedEffect(state.saved) { if (state.saved) { if (motion) delay(900); onDone() } }

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            state.step, Modifier.fillMaxSize(),
            transitionSpec = {
                // Plain horizontal slide, the pages opaque so nothing shows through while they pass.
                if (!slide) EnterTransition.None togetherWith ExitTransition.None
                else {
                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                    slideInHorizontally(tween(MotionSpec.TRANSITION)) { it * dir } togetherWith slideOutHorizontally(tween(MotionSpec.TRANSITION)) { -it * dir }
                }
            },
            label = "create-step",
        ) { step ->
            Box(Modifier.fillMaxSize().background(t.bg)) {
                AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
                val review = step == Step.REVIEW
                StepScaffold(
                    step = if (review) null else step.ordinal + 1, title = STEP_TITLES.getValue(step),
                    subtitle = if (review) "Read it back once" else if (step == Step.SEATS) "Step 4 of 4 · tap seats or drag a block" else "Step ${step.ordinal + 1} of 4",
                    backLabel = if (step == Step.MOVIE) "✕" else "‹ Back", onBack = { back() },
                    crumbs = when (step) { Step.MOVIE -> emptyList(); Step.THEATRES -> movieCrumbs(state.draft); Step.SHOW -> showCrumbs(state.draft); Step.REVIEW -> emptyList(); Step.SEATS -> seatsCrumbs(state.draft) },
                    showCta = false,
                    topEnd = if (step == Step.MOVIE) ({ CityChip(state.draft.city?.name) { picking.value = true; vm.loadCities() } }) else null,
                ) {
                    Column(Modifier.testTag("step-${step.name.lowercase()}")) {
                        when (step) {
                            Step.MOVIE -> MovieStep(state, vm)
                            Step.THEATRES -> TheatresStep(state, vm, today)
                            Step.SHOW -> ShowStep(state, vm)
                            Step.SEATS -> SeatsStep(state, vm)
                            Step.REVIEW -> ReviewStep(state, intervals, ntfyTopic)
                        }
                    }
                }
            }
        }
        // Behind the hint and the orb, as tall as the dock measures (it includes the navigation bar; a wrapped hint at large text grows it) plus a 24 dp ramp: scrolled content melts into the background instead of running under them.
        val density = LocalDensity.current
        var dockHeight by remember { mutableStateOf(56.dp + SidePad + SidePad) }
        BottomFade(dockHeight + 24.dp, Modifier.align(Alignment.BottomCenter))
        // One orb above the sliding pages (not one per page), so its ring can animate from step to step.
        val review = state.step == Step.REVIEW
        StepCtaDock(
            progress = minOf(state.step.ordinal + 1, 4) / 4f,
            enabled = if (review) !state.saving && !state.saved && state.draft.toSpec() != null else vm.canAdvance,
            busy = review && state.saving, icon = if (review) StepCtaIcon.Check else StepCtaIcon.Arrow,
            label = if (review) (if (state.saving) "Saving…" else "Start watching") else "Next",
            tag = if (review) "start-watching" else "next", hint = state.missingHint(),
            onClick = { if (review) vm.save() else vm.next() },
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { dockHeight = with(density) { it.height.toDp() } },
        )
        CitySheetHost(picking, state.draft.city, { state.cities }, vm::retryCities) { picking.value = false; vm.changeCity(it) }
        LightSweep(state.saved, Modifier.fillMaxSize())
        if (confirmLeave) DiscardDialog(onKeepEditing = { confirmLeave = false }, onDiscard = { confirmLeave = false; onExit() })
    }
}

/** "Hyderabad ▾": bright text with a filled caret (as the mock), no pill, 48 dp hit area. */
@Composable
private fun CityChip(name: String?, onClick: () -> Unit) {
    val t = LocalSeatCueTokens.current
    val color = Contrast.ensure(t.text, t.bg)
    Row(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).testTag("city-chip").padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(name ?: "Choose city", color = color, fontSize = 18.sp, maxLines = 1)
        Canvas(Modifier.size(width = 13.dp, height = 8.dp)) {
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }, color)
        }
    }
}

/** The city sheet, composed shortly after the screen first appears and kept (hidden) afterwards, so opening it is only a slide. */
@Composable
private fun CitySheetHost(picking: MutableState<Boolean>, current: City?, cities: () -> CityListState, onRetry: () -> Unit, onPick: (City) -> Unit) {
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; warm = true }
    if (warm || picking.value) CityPickerSheet(
        current = current, state = cities(), onRetry = onRetry, onPick = onPick, onDismiss = { picking.value = false }, visible = picking.value,
    )
}
