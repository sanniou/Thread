package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.primitives.threadFocusRing
import ai.saniou.coreui.components.primitives.threadKeyboardFocus
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The one vertical resize handle (spec §3.2): a transparent hit area whose 1dp
 * `lineStrong` line turns `accent` 2dp on hover/drag.
 *
 * Shared by [ThreadSplitPane] and the workbench source column so both expose the
 * same affordances: drag, keyboard `Alt+←/→` when focused, double-click reset,
 * and an adjustable progress semantic for assistive tech. The caller decides what
 * [progress] means (a split ratio, or a normalized pane width) and how much a
 * dragged dp is worth via [progressPerDp].
 *
 * @param progress current value in `0f..1f`; clamped for display and semantics.
 * @param progressPerDp progress change per dragged dp (e.g. `1f / paneWidth.value`).
 * @param keyboardStepDp how far `Alt+←/→` moves the handle.
 */
@Composable
fun ThreadResizeHandle(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    onReset: () -> Unit,
    testTag: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    resizable: Boolean = true,
    progressPerDp: Float = 1f / 400f,
    keyboardStepDp: Dp = 16.dp,
) {
    val colors = ThreadTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocus(focused)
    val active = (hovered || dragging) && resizable
    val safeProgress = progress.coerceIn(0f, 1f)
    val latestProgress by rememberUpdatedState(safeProgress)
    val latestStep by rememberUpdatedState(progressPerDp)
    // Drag is accumulated locally: the parent may round or clamp each update, so
    // reading `progress` back per event would drop movement (and stall on reset).
    var dragOrigin by remember { mutableFloatStateOf(0f) }
    var dragDelta by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .testTag(testTag)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = resizable)
            .then(
                if (resizable) {
                    Modifier
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    dragOrigin = latestProgress
                                    dragDelta = 0f
                                    dragging = true
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dragAmount ->
                                change.consume()
                                dragDelta += dragAmount.toDp().value * latestStep
                                val target = dragOrigin + dragDelta
                                val clamped = target.coerceIn(0f, 1f)
                                // Do not bank overshoot: after hitting a bound, reversing
                                // the pointer must move the handle immediately.
                                if (target != clamped) dragDelta = clamped - dragOrigin
                                onProgressChange(clamped)
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { onReset() })
                        }
                        .focusable(interactionSource = interactionSource)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || !event.isAltPressed) {
                                return@onKeyEvent false
                            }
                            val step = keyboardStepDp.value * latestStep
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    onProgressChange((latestProgress - step).coerceIn(0f, 1f))
                                    true
                                }

                                Key.DirectionRight -> {
                                    onProgressChange((latestProgress + step).coerceIn(0f, 1f))
                                    true
                                }

                                else -> false
                            }
                        }
                } else {
                    Modifier
                },
            )
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = safeProgress,
                    range = 0f..1f,
                    steps = 0,
                )
                setProgress { target ->
                    if (resizable) {
                        onProgressChange(target.coerceIn(0f, 1f))
                        true
                    } else {
                        false
                    }
                }
            }
            .threadFocusRing(
                visible = keyboardFocus,
                cornerRadius = 0.dp,
                color = colors.focusRing,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (active) 2.dp else 1.dp)
                .background(if (active) colors.accent else colors.lineStrong),
        )
    }
}
