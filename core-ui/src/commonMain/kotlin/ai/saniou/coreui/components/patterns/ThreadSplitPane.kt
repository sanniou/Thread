package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
    minFirst: Dp = ThreadTheme.window.panes.listMin,
    minSecond: Dp = ThreadTheme.window.panes.readingMin,
    resizable: Boolean = true,
    firstPaneTestTag: String? = null,
    secondPaneTestTag: String? = null,
    splitterTestTag: String = "thread-splitter",
    resizeContentDescription: String = "Resize panes",
    onRatioChange: ((Float) -> Unit)? = null,
) {
    val panes = ThreadTheme.window.panes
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
    ThreadResizeHandle(
        progress = ratio,
        onProgressChange = { onRatioChange(it.coerceIn(bounds)) },
        onReset = onReset,
        testTag = testTag,
        contentDescription = resizeContentDescription,
        modifier = Modifier.width(splitterWidth).fillMaxHeight(),
        resizable = resizable,
        progressPerDp = 1f / totalWidth.value.coerceAtLeast(1f),
    )
}
