package ai.saniou.thread.feature.history

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val HISTORY_REMOVE_SHEET_TAG = "thread-history-remove-sheet"
internal const val HISTORY_CLEAR_SHEET_TAG = "thread-history-clear-sheet"

/**
 * Remove-one confirmation. The copy names exactly what happens: one local history
 * row is deleted; the topic/article itself is untouched.
 */
@Composable
internal fun HistoryRemoveSheet(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val pending = state.pendingRemovalId?.let(state::row) ?: return
    ThreadSheetScaffold(
        title = "移除这条历史？",
        subtitle = pending.title,
        onDismiss = { onEvent(HistoryEvent.CancelRemove) },
        dismissContentDescription = "取消移除",
        modifier = Modifier.testTag(HISTORY_REMOVE_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(HistoryEvent.CancelRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(HistoryEvent.ConfirmRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "这条阅读记录会从本机历史中删除，帖子或文章本身不会被删除。",
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s6,
                vertical = ThreadTheme.spacing.s4,
            ),
        )
    }
}

/**
 * 清空历史 confirmation. It states the real scope: every local history row, with
 * the row count, and that the content on the sources is untouched.
 */
@Composable
internal fun HistoryClearSheet(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    if (!state.clearConfirmOpen) return
    ThreadSheetScaffold(
        title = "清空历史？",
        subtitle = "${state.totalItems} 条记录",
        onDismiss = { onEvent(HistoryEvent.CancelClear) },
        dismissContentDescription = "取消清空",
        modifier = Modifier.testTag(HISTORY_CLEAR_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(HistoryEvent.CancelClear) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(HistoryEvent.ConfirmClear) },
                text = "清空",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "本机的全部阅读历史会被删除，阅读位置也会一并丢失；" +
                "来源服务器上的帖子与文章不受影响。",
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s6,
                vertical = ThreadTheme.spacing.s4,
            ),
        )
    }
}
