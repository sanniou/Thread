package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.patterns.ThreadResizeHandle
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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

/**
 * Studio source column (spec §3.2/§3.3): a 220–300dp list of sources.
 *
 * Width is shell state, not page state: the drag handle emits
 * [WorkbenchAction.SetSourceColumnWidth] (and a double-click emits
 * [WorkbenchAction.ResetSourceColumnWidth]), so the width persists per width
 * class. The 1dp trailing rule is drawn by the handle, never by this column.
 */
@Composable
fun WorkbenchSourceColumn(
    width: Dp,
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(colors.canvas)
            .testTag("workbench-source-column"),
    ) {
        ThreadPaneHeader(
            title = strings.sources,
            count = chrome.sources.size.toString(),
            showDivider = true,
        )
        Column(modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            chrome.sources.forEach { source ->
                ThreadListRow(
                    title = source.name,
                    meta = if (source.unread > 0) {
                        strings.unreadCount(source.unread)
                    } else {
                        strings.allRead
                    },
                    onClick = { onAction(WorkbenchAction.SelectSource(source.id)) },
                    avatarName = source.name,
                    avatarSource = source.kind,
                    selected = source.id == state.sourceId,
                    unread = source.unread > 0,
                    minHeight = 56.dp,
                    trailing = {
                        if (source.unread > 0) {
                            ThreadBadge(
                                text = source.unread.toString(),
                                tone = ThreadBadgeTone.Accent,
                            )
                        }
                    },
                )
            }
            ThreadButton(
                onClick = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
                text = strings.addSource,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.padding(
                    horizontal = spacing.s5,
                    vertical = spacing.s3,
                ),
            )
        }
    }
}

/**
 * Drag handle between the source column and the list/reading split.
 *
 * The handle spans the full column height, moves in dp, and is clamped by
 * [bounds] so the nested split never overflows the row. It reuses the shared
 * [ThreadResizeHandle] affordances: 8dp hit area, 1dp line, `Alt+←/→` when
 * focused, double-click reset, and an adjustable progress semantic.
 */
@Composable
fun SourceColumnResizeHandle(
    width: Dp,
    bounds: ClosedRange<Dp>,
    testTag: String,
    contentDescription: String,
    onWidthChange: (Dp) -> Unit,
    onReset: () -> Unit,
) {
    val span = (bounds.endInclusive - bounds.start).value
    val progress = if (span <= 0f) 0f else (width.value - bounds.start.value) / span
    ThreadResizeHandle(
        progress = progress,
        onProgressChange = { fraction ->
            onWidthChange((bounds.start.value + fraction * span).dp)
        },
        onReset = onReset,
        testTag = testTag,
        contentDescription = contentDescription,
        modifier = Modifier.width(ThreadTheme.window.panes.splitterHit).fillMaxHeight(),
        progressPerDp = if (span <= 0f) 0f else 1f / span,
    )
}
