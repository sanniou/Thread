package ai.saniou.coreui.components.patterns

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ai.saniou.coreui.components.theme.ThreadTheme

/** One projected pane: the list (home of the stack) or the detail on top of it. */
enum class ThreadFilmstripPane { List, Detail }

/**
 * Parallel-view "filmstrip" for the narrow projection (spec §4.4, reference
 * `pane_filmstrip.dart`): pushing a detail slides the band left, Back slides it
 * right, and the list keeps its scroll state because the pane is keyed, not
 * recreated inside the animation.
 *
 * Compose does not suffer Flutter's Element-reparenting problem, so this is a
 * plain [AnimatedContent] over the projected pane. Under reduced motion the
 * theme contract turns the slide into a short crossfade instead of removing the
 * transition, so a pane change is still announced visually.
 */
@Composable
fun ThreadFilmstrip(
    pane: ThreadFilmstripPane,
    modifier: Modifier = Modifier,
    content: @Composable (ThreadFilmstripPane) -> Unit,
) {
    val motion = ThreadTheme.motion
    val duration = motion.durationMs(motion.paneMs)
    AnimatedContent(
        targetState = pane,
        modifier = modifier,
        transitionSpec = {
            if (motion.reducedMotion) {
                fadeIn(motion.tweenSpec<Float>(duration)) togetherWith
                    fadeOut(motion.tweenSpec<Float>(duration))
            } else if (targetState == ThreadFilmstripPane.Detail) {
                // Push: the detail enters from the right edge, the list drifts left.
                slideInHorizontally(motion.tweenSpec<androidx.compose.ui.unit.IntOffset>(motion.paneMs)) { width -> width } togetherWith
                    slideOutHorizontally(motion.tweenSpec<androidx.compose.ui.unit.IntOffset>(motion.paneMs)) { width -> -width / 3 }
            } else {
                // Back: the stack has already popped, so the detail content no longer
                // exists to slide out. Popping is instant; only projection animates.
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        label = "thread-filmstrip",
    ) { target ->
        content(target)
    }
}
