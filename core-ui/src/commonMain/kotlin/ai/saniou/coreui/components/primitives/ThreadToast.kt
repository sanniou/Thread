package ai.saniou.coreui.components.primitives

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ai.saniou.coreui.components.theme.ThreadTheme

/** Test tag on one rendered toast (the swipeable row). */
const val ThreadToastTestTag: String = "thread-toast"

/** Horizontal travel that commits a swipe-to-dismiss. */
private val ThreadToastSwipeDistance = 96.dp

/** A horizontal fling faster than this dismisses even below the distance threshold. */
private val ThreadToastSwipeVelocity = 800.dp

/** One toast: single line plus an optional action (Undo / Open / Retry). */
@Immutable
data class ThreadToast(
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
class ThreadToastHostState(private val maxToasts: Int = 2) : ai.saniou.coreui.design.primitives.ThreadToastSink {
    private var nextId: Int = 0
    var toasts: List<ThreadToast> by mutableStateOf(emptyList())
        private set

    override fun show(message: String) {
        show(message, null, null, 4_000L)
    }

    override fun show(message: String, actionLabel: String?, onAction: (() -> Unit)?) {
        show(message, actionLabel, onAction, 4_000L)
    }

    fun show(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = 4_000L,
    ): Int {
        val toast = ThreadToast(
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
    val window = ThreadTheme.window
    val spacing = ThreadTheme.spacing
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
    toast: ThreadToast,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val motion = ThreadTheme.motion
    val shape = RoundedCornerShape(ThreadTheme.radii.sm)
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = true
    val density = LocalDensity.current
    val swipeDistancePx = with(density) { ThreadToastSwipeDistance.toPx() }
    val swipeVelocityPx = with(density) { ThreadToastSwipeVelocity.toPx() }
    val scope = rememberCoroutineScope()
    // Horizontal travel in px. A toast is a small surface, so it follows the finger
    // directly instead of using a fixed-width drag anchor.
    var dragX by remember(toast.id) { mutableFloatStateOf(0f) }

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
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .widthIn(max = 480.dp)
                .threadElevation(ai.saniou.coreui.components.theme.ThreadElevationLevel.E2, shape)
                .clip(shape)
                .background(colors.surfaceOverlay)
                .border(1.dp, colors.hairline, shape)
                .pointerInput(toast.id) {
                    // Claims only horizontal movement past touch slop, so a tap on the
                    // action still reaches its own clickable and a brush that never
                    // crosses the slop is not a swipe.
                    detectHorizontalSwipe(
                        onSwipe = { dragX = it },
                        onSwipeEnd = { velocity ->
                            if (abs(dragX) >= swipeDistancePx || abs(velocity) >= swipeVelocityPx) {
                                onDismiss()
                            } else {
                                val from = dragX
                                scope.launch {
                                    androidx.compose.animation.core.animate(from, 0f) { value, _ ->
                                        dragX = value
                                    }
                                }
                            }
                        },
                    )
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(ThreadToastTestTag)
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
                        .clip(RoundedCornerShape(ThreadTheme.radii.xs))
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

/**
 * Horizontal swipe detector for one toast.
 *
 * It claims a gesture only after horizontal touch slop, so a tap on the action button
 * still reaches that button and a pointer that merely brushes the toast never moves or
 * dismisses it. A gesture that turns out to be vertical is left entirely to whatever
 * owns the vertical axis (the host is a bottom overlay; the shell may sit under a
 * scrollable page).
 */
private suspend fun PointerInputScope.detectHorizontalSwipe(
    onSwipe: (Float) -> Unit,
    onSwipeEnd: (Float) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var dragging = false
        var accumulated = 0f
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            tracker.addPosition(change.uptimeMillis, change.position)
            val offset = change.position - down.position
            if (!dragging) {
                if (abs(offset.x) > viewConfiguration.touchSlop &&
                    abs(offset.x) > abs(offset.y)
                ) {
                    dragging = true
                } else if (abs(offset.y) > viewConfiguration.touchSlop) {
                    break
                }
            }
            if (dragging) {
                accumulated += change.positionChange().x
                change.consume()
                onSwipe(accumulated)
            }
        }
        if (dragging) {
            onSwipeEnd(tracker.calculateVelocity().x)
        }
    }
}
