package ai.saniou.coreui.v2.patterns

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * Allowed split ratios for a horizontal split pane. The list never shrinks below
 * [minFirst], the reading pane never below [minSecond]. When the window is too
 * narrow for both, the whole range is returned and the shell must collapse a pane.
 */
fun threadSplitRatioBounds(
    totalWidth: Dp,
    minFirst: Dp,
    minSecond: Dp,
    splitterWidth: Dp = 0.dp,
): ClosedFloatingPointRange<Float> {
    val total = totalWidth.value
    if (total <= 0f) return 0f..1f
    val lower = (minFirst.value / total).coerceIn(0f, 1f)
    val upper = (1f - (minSecond + splitterWidth).value / total).coerceIn(0f, 1f)
    return if (lower <= upper) lower..upper else 0f..1f
}

/** Clamps a ratio to the pane minimums (used by drag, keyboard and semantics). */
fun threadClampSplitRatio(
    ratio: Float,
    totalWidth: Dp,
    minFirst: Dp,
    minSecond: Dp,
    splitterWidth: Dp = 0.dp,
): Float = ratio.coerceIn(threadSplitRatioBounds(totalWidth, minFirst, minSecond, splitterWidth))

/**
 * P24 SplitPane: 1dp `lineStrong` splitter with an 8dp transparent hit area.
 *
 * Interaction: drag, keyboard `Alt+←/→` when focused, double-click resets to
 * [initialRatio], and the splitter exposes an adjustable progress semantic so
 * assistive tech can resize it. The line turns `accent` 2dp on hover/drag.
 */
@Composable
fun ThreadSplitPane(
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    initialRatio: Float = 0.5f,
    minFirst: Dp = ThreadThemeV2.window.panes.listMin,
    minSecond: Dp = ThreadThemeV2.window.panes.readingMin,
    resizable: Boolean = true,
    firstPaneTestTag: String? = null,
    secondPaneTestTag: String? = null,
    splitterTestTag: String = "thread-splitter",
    resizeContentDescription: String = "Resize panes",
    onRatioChange: ((Float) -> Unit)? = null,
) {
    val panes = ThreadThemeV2.window.panes
    var ratio by remember(initialRatio) { mutableFloatStateOf(initialRatio) }

    BoxWithConstraints(modifier = modifier) {
        val totalWidth = maxWidth
        val bounds = threadSplitRatioBounds(totalWidth, minFirst, minSecond, panes.splitterHit)
        val safeRatio = ratio.coerceIn(bounds)
        val firstWidth = (totalWidth.value * safeRatio).dp
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(firstWidth)
                    .fillMaxHeight()
                    .then(if (firstPaneTestTag != null) Modifier.testTag(firstPaneTestTag) else Modifier),
            ) {
                first()
            }
            ThreadSplitter(
                ratio = safeRatio,
                bounds = bounds,
                totalWidth = totalWidth,
                resizable = resizable,
                splitterWidth = panes.splitterHit,
                testTag = splitterTestTag,
                resizeContentDescription = resizeContentDescription,
                onRatioChange = {
                    ratio = it
                    onRatioChange?.invoke(it)
                },
                onReset = { ratio = initialRatio },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (secondPaneTestTag != null) Modifier.testTag(secondPaneTestTag) else Modifier),
            ) {
                second()
            }
        }
    }
}

@Composable
private fun ThreadSplitter(
    ratio: Float,
    bounds: ClosedFloatingPointRange<Float>,
    totalWidth: Dp,
    resizable: Boolean,
    splitterWidth: Dp,
    testTag: String,
    resizeContentDescription: String,
    onRatioChange: (Float) -> Unit,
    onReset: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val active = (hovered || dragging) && resizable

    Box(
        modifier = Modifier
            .width(splitterWidth)
            .fillMaxHeight()
            .testTag(testTag)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = resizable)
            .then(
                if (resizable) {
                    Modifier
                        .pointerInput(totalWidth, bounds) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = true },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dragAmount ->
                                change.consume()
                                val total = totalWidth.value.coerceAtLeast(1f)
                                onRatioChange(
                                    (ratio + dragAmount / total).coerceIn(bounds),
                                )
                            }
                        }
                        .pointerInput(bounds) {
                            detectTapGestures(onDoubleTap = { onReset() })
                        }
                        .focusable(interactionSource = interactionSource)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || !event.isAltPressed) {
                                return@onKeyEvent false
                            }
                            val step = 16f / totalWidth.value.coerceAtLeast(1f)
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    onRatioChange((ratio - step).coerceIn(bounds))
                                    true
                                }

                                Key.DirectionRight -> {
                                    onRatioChange((ratio + step).coerceIn(bounds))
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
                contentDescription = resizeContentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = ratio,
                    range = 0f..1f,
                    steps = 0,
                )
                setProgress { target ->
                    if (resizable) {
                        onRatioChange(target.coerceIn(bounds))
                        true
                    } else {
                        false
                    }
                }
            }
            .threadFocusRingV2(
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
