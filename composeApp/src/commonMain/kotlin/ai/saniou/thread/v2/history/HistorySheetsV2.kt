package ai.saniou.thread.v2.history

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val HISTORY_REMOVE_SHEET_TAG = "v2-history-remove-sheet"
internal const val HISTORY_CLEAR_SHEET_TAG = "v2-history-clear-sheet"

/**
 * Remove-one confirmation. The copy names exactly what happens: one local history
 * row is deleted; the topic/article itself is untouched.
 */
@Composable
internal fun HistoryRemoveSheetV2(
    state: HistoryStateV2,
    onEvent: (HistoryEventV2) -> Unit,
) {
    val pending = state.pendingRemovalId?.let(state::row) ?: return
    ThreadSheetScaffold(
        title = "移除这条历史？",
        subtitle = pending.title,
        onDismiss = { onEvent(HistoryEventV2.CancelRemove) },
        dismissContentDescription = "取消移除",
        modifier = Modifier.testTag(HISTORY_REMOVE_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(HistoryEventV2.CancelRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(HistoryEventV2.ConfirmRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "这条阅读记录会从本机历史中删除，帖子或文章本身不会被删除。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
            ),
        )
    }
}

/**
 * 清空历史 confirmation. It states the real scope: every local history row, with
 * the row count, and that the content on the sources is untouched.
 */
@Composable
internal fun HistoryClearSheetV2(
    state: HistoryStateV2,
    onEvent: (HistoryEventV2) -> Unit,
) {
    if (!state.clearConfirmOpen) return
    ThreadSheetScaffold(
        title = "清空历史？",
        subtitle = "${state.totalItems} 条记录",
        onDismiss = { onEvent(HistoryEventV2.CancelClear) },
        dismissContentDescription = "取消清空",
        modifier = Modifier.testTag(HISTORY_CLEAR_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(HistoryEventV2.CancelClear) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(HistoryEventV2.ConfirmClear) },
                text = "清空",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "本机的全部阅读历史会被删除，阅读位置也会一并丢失；" +
                "来源服务器上的帖子与文章不受影响。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
            ),
        )
    }
}
