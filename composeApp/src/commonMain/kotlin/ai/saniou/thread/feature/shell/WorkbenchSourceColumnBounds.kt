package ai.saniou.thread.feature.shell

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Width bounds for the studio source column (spec §3.2): 220–300dp, and never so
 * wide that the nested list/reading split loses its minimums. [minSplitWidth] is
 * what that split needs *including* its own splitter, and [handleWidth] is this
 * column's handle, so the bound leaves room for both.
 *
 * The column itself is never wider than the row it lives in, so a window
 * narrower than the minimums keeps the column at [min] and lets
 * [ThreadResizeHandle] stop moving (the split then clamps itself).
 */
fun workbenchSourceColumnBounds(
    availableWidth: Dp,
    min: Dp,
    max: Dp,
    minSplitWidth: Dp,
    handleWidth: Dp,
): ClosedRange<Dp> {
    val lower = min.coerceIn(0.dp, availableWidth.coerceAtLeast(0.dp))
    val upper = (availableWidth - minSplitWidth - handleWidth)
        .coerceIn(lower, max.coerceAtLeast(lower))
    return lower..upper
}
