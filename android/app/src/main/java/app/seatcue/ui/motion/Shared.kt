package app.seatcue.ui.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

/** Shared-element keys: the same alert's poster, title and seat chips in a source and a destination screen share these. */
object SharedKeys {
    fun poster(alertId: Long): Any = "poster-$alertId"
    fun title(alertId: Long): Any = "title-$alertId"
    fun seats(alertId: Long): Any = "seats-$alertId"
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
private val LocalAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Wrap the navigation host (or any source/destination pair) in this so `sharedPoster` and friends can find their scope. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SeatCueSharedLayout(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalSharedScope provides this) { content() }
    }
}

/** Call inside each AnimatedContent / NavHost destination so shared modifiers know which visibility scope they belong to. */
@Composable
fun ProvideSharedVisibilityScope(scope: AnimatedVisibilityScope, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAnimatedScope provides scope, content = content)
}

/** Poster tile to match hero: the same pixels morph (sharedElement). */
@Composable fun Modifier.sharedPoster(alertId: Long): Modifier = shared(SharedKeys.poster(alertId), bounds = false)

/** Title text changes size between screens, so it morphs as sharedBounds (crossfading content). */
@Composable fun Modifier.sharedTitle(alertId: Long): Modifier = shared(SharedKeys.title(alertId), bounds = true)

/** Seat chips fly to their new place. */
@Composable fun Modifier.sharedSeats(alertId: Long): Modifier = shared(SharedKeys.seats(alertId), bounds = true)

private val Glide = BoundsTransform { _, _ -> tween(MotionSpec.TRANSITION, easing = FastOutSlowInEasing) }
private val Cut = BoundsTransform { _, _ -> snap() }

/** Without a [SeatCueSharedLayout] + visibility scope this is a no-op, so screens stay usable in previews and tests. Reduced motion: bounds snap. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.shared(key: Any, bounds: Boolean): Modifier {
    val scope = LocalSharedScope.current ?: return this
    val visibility = LocalAnimatedScope.current ?: return this
    val transform = if (rememberMotionEnabled()) Glide else Cut
    return with(scope) {
        val state = rememberSharedContentState(key)
        if (bounds) this@shared.sharedBounds(state, visibility, boundsTransform = transform)
        else this@shared.sharedElement(state, visibility, boundsTransform = transform)
    }
}
