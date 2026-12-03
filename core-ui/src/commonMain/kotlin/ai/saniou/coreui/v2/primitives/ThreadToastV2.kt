package ai.saniou.coreui.v2.primitives

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** One toast: single line plus an optional action (Undo / Open / Retry). */
@Immutable
data class ThreadToastV2(
    val id: Int,
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val durationMs: Long = 4_000L,
)

/**
 * C19 toast queue: at most two toasts, 4s each. A third show drops the oldest.
 * Owned by the shell; pages call [show] instead of creating their own snackbar hosts.
 */
@Stable
class ThreadToastHostState(private val maxToasts: Int = 2) {
    private var nextId: Int = 0
    var toasts: List<ThreadToastV2> by mutableStateOf(emptyList())
        private set

    fun show(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = 4_000L,
    ): Int {
        val toast = ThreadToastV2(
            id = nextId++,
            message = message,
            actionLabel = actionLabel,
            onAction = onAction,
            durationMs = durationMs,
        )
        toasts = (toasts + toast).takeLast(maxToasts)
        return toast.id
    }

    fun dismiss(id: Int) {
        toasts = toasts.filterNot { it.id == id }
    }

    fun clear() {
        toasts = emptyList()
    }
}

@Composable
fun rememberThreadToastHostState(maxToasts: Int = 2): ThreadToastHostState =
    remember(maxToasts) { ThreadToastHostState(maxToasts) }

/**
 * C19 host. Phone: bottom-center above the 56dp bottom bar; wider: bottom-left.
 * Toasts never cover the composer send button because the host itself is offset.
 */
@Composable
fun ThreadToastHost(
    state: ThreadToastHostState,
    modifier: Modifier = Modifier,
) {
    val window = ThreadThemeV2.window
    val spacing = ThreadThemeV2.spacing
    val bottomPadding = if (window.isPhone) {
        window.panes.bottomBarHeight + spacing.s5
    } else {
        spacing.s7
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = if (window.isPhone) spacing.s5 else spacing.s7,
                end = if (window.isPhone) spacing.s5 else 0.dp,
                bottom = bottomPadding,
            ),
        contentAlignment = if (window.isPhone) Alignment.BottomCenter else Alignment.BottomStart,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
            horizontalAlignment = if (window.isPhone) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            state.toasts.forEach { toast ->
                key(toast.id) {
                    ThreadToastItem(
                        toast = toast,
                        onDismiss = { state.dismiss(toast.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ThreadToastItem(
    toast: ThreadToastV2,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val motion = ThreadThemeV2.motion
    val shape = RoundedCornerShape(ThreadThemeV2.radii.sm)
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = true

    LaunchedEffect(toast.id) {
        delay(toast.durationMs)
        onDismiss()
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(motion.tweenSpec<Float>(motion.fadeMs)),
        exit = fadeOut(motion.tweenSpec<Float>(motion.fadeMs)),
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .threadElevationV2(ai.saniou.coreui.v2.theme.ThreadElevationLevelV2.E2, shape)
                .clip(shape)
                .background(colors.surfaceOverlay)
                .border(1.dp, colors.hairline, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = toast.message,
                style = typography.uiBody,
                color = colors.ink,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
            )
            val actionLabel = toast.actionLabel
            val action = toast.onAction
            if (actionLabel != null && action != null) {
                Text(
                    text = actionLabel,
                    style = typography.label,
                    color = colors.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThreadThemeV2.radii.xs))
                        .clickable(onClick = {
                            action()
                            onDismiss()
                        })
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}
