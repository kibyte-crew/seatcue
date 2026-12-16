package app.seatcue.ui.create

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seatcue.appGraph
import app.seatcue.data.Intervals
import app.seatcue.ui.components.LightSweep
import app.seatcue.ui.motion.AuroraBackground
import app.seatcue.ui.motion.GradientProgress
import app.seatcue.ui.motion.MotionSpec
import app.seatcue.ui.motion.rememberMotionEnabled
import app.seatcue.ui.theme.LocalAppearance
import app.seatcue.ui.theme.LocalSeatCueTokens
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

private val STEP_TITLES = mapOf(
    Step.MOVIE to "Pick a movie", Step.THEATRES to "Theatres, format & dates", Step.SHOW to "Which show?", Step.SEATS to "Seats", Step.REVIEW to "Review",
)

/** Holds the ViewModel; [CreateContent] is the screen. [onDone] runs after the save's light sweep, [onExit] when Back leaves the first step. */
@Composable
fun CreateScreen(onDone: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val vm: CreateViewModel = viewModel(factory = CreateViewModel.factory(context))
    val graph = context.appGraph
    val intervals by graph.intervals.collectAsState()
    val ntfy by graph.prefs.ntfy.collectAsState(null)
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
    BackHandler { if (!vm.back()) onExit() }
    // The save plays a light sweep over the screen, then hands over to Home (where the new card springs in).
    LaunchedEffect(state.saved) { if (state.saved) { if (motion) delay(900); onDone() } }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(t.glow, emptyList(), appearance.posterAmbience, appearance.movingBackground)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(STEP_TITLES.getValue(state.step), color = t.text, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("step-title"))
                GradientProgress((state.step.ordinal + 1) / Step.entries.size.toFloat(), Modifier.padding(vertical = 10.dp))
                if (state.step != Step.MOVIE) SummaryStrip(summaryChips(state.draft))
            }
            AnimatedContent(
                state.step, Modifier.weight(1f),
                transitionSpec = {
                    if (!motion) EnterTransition.None togetherWith ExitTransition.None
                    else {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (slideInHorizontally(tween(MotionSpec.TRANSITION)) { it / 4 * dir } + fadeIn(tween(MotionSpec.TRANSITION))) togetherWith
                            (slideOutHorizontally(tween(MotionSpec.TRANSITION)) { -it / 4 * dir } + fadeOut(tween(MotionSpec.MICRO)))
                    }
                },
                label = "create-step",
            ) { step ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).testTag("step-${step.name.lowercase()}")) {
                    when (step) {
                        Step.MOVIE -> MovieStep(state, vm)
                        Step.THEATRES -> TheatresStep(state, vm, today)
                        Step.SHOW -> ShowStep(state, vm)
                        Step.SEATS -> SeatsStep(state, vm)
                        Step.REVIEW -> ReviewStep(state, intervals, ntfyTopic)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (state.step == Step.MOVIE) "Cancel" else "Back", Modifier.clickable { if (!vm.back()) onExit() }.padding(12.dp).testTag("back"),
                    color = t.muted, style = MaterialTheme.typography.labelLarge,
                )
                Box(Modifier.weight(1f))
                if (state.step == Step.REVIEW) PrimaryButton(if (state.saving) "Saving…" else "Start watching", vm::save, Modifier.testTag("start-watching"), enabled = !state.saving && !state.saved && state.draft.toSpec() != null)
                else PrimaryButton("Next", { vm.next() }, Modifier.testTag("next"), enabled = vm.canAdvance)
            }
        }
        LightSweep(state.saved, Modifier.fillMaxSize())
    }
}
