package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val FEED_BLOCK_SHEET_TAG = "v2-feed-block-sheet"
internal const val FEED_DISMISS_SHEET_TAG = "v2-feed-dismiss-sheet"
internal const val FEED_COLUMN_SHEET_TAG = "v2-feed-column-sheet"

/**
 * Hidden-by-filter manager: the block rules the reader owns, editable in place.
 *
 * It is the same rule table the rows are filtered with, so adding a keyword re-reads the page
 * and the count in the filter bar drops with the rows that are no longer hidden.
 */
@Composable
internal fun FeedBlockSheetV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    ThreadSheetScaffold(
        title = "屏蔽规则",
        subtitle = if (state.hiddenByFilter > 0) "当前隐藏 ${state.hiddenByFilter} 条" else null,
        onDismiss = { onEvent(FeedEventV2.CloseSheet) },
        dismissContentDescription = "关闭屏蔽规则",
        modifier = Modifier.testTag(FEED_BLOCK_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(FeedEventV2.CloseSheet) },
                text = "完成",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = input,
                onValueChange = { input = it },
                label = "添加关键词",
                placeholder = "多个词用空格分隔",
                singleLine = true,
                modifier = Modifier.weight(1f),
                onImeAction = {
                    if (input.isNotBlank()) {
                        onEvent(FeedEventV2.AddBlockKeyword(input))
                        input = ""
                    }
                },
            )
            ThreadButton(
                onClick = {
                    if (input.isNotBlank()) {
                        onEvent(FeedEventV2.AddBlockKeyword(input))
                        input = ""
                    }
                },
                text = "添加",
                size = ThreadButtonSize.Compact,
                enabled = input.isNotBlank(),
            )
        }
        Spacer(Modifier.height(spacing.s4))
        if (state.blockRules.isEmpty()) {
            ThreadEmptyState(
                reason = ThreadEmptyReasonV2.NoContent,
                title = "还没有屏蔽规则",
                body = "关键词或用户规则会同时作用于信息流和帖子。",
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                state.blockRules.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                    ) {
                        Text(
                            text = rule.label,
                            style = typography.uiBody,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        ThreadButton(
                            onClick = { onEvent(FeedEventV2.RemoveBlockRule(rule.id)) },
                            text = "删除",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                        )
                    }
                }
            }
        }
    }
}

/** Bulk dismiss confirmation; the server selects the set, so the sheet names the scope. */
@Composable
internal fun FeedDismissSheetV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val sheet = state.sheet as? FeedSheetV2.Dismiss ?: return
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val scope = listOfNotNull(
        state.selectedSource?.name,
        state.categoryId?.let { id -> state.categoryOptions.firstOrNull { it.id == id }?.name ?: id },
    ).joinToString(" · ")
    ThreadSheetScaffold(
        title = if (sheet.unreadOnly) "清除未读" else "清除新话题",
        subtitle = scope.ifBlank { null },
        onDismiss = { onEvent(FeedEventV2.CloseSheet) },
        dismissContentDescription = "关闭清除确认",
        modifier = Modifier.testTag(FEED_DISMISS_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(FeedEventV2.CloseSheet) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(FeedEventV2.ConfirmDismiss) },
                text = "清除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                loading = state.dismissing,
                enabled = !state.dismissing,
            )
        },
    ) {
        Text(
            text = if (sheet.unreadOnly) {
                "服务端会把它认为未读的话题标为已读，已读状态同步到所有客户端。"
            } else {
                "服务端会清除“新话题”标记；帖子本身不会被删除。"
            },
            style = typography.uiBody,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s3))
        Text(
            text = "此操作不可在本机撤销。",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

/**
 * Column width for the 分栏 grid; the reference's 300–800 dp range in 10 dp steps.
 *
 * The preview count is computed from the window width with the same function the grid uses, so
 * the sheet never promises a column count the list will not produce.
 */
@Composable
internal fun FeedColumnWidthSheetV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val width = state.preferences.columnWidthDp
    val columns = feedColumnsV2(ThreadThemeV2.window.width.value.toInt(), width)
    ThreadSheetScaffold(
        title = "分栏宽度",
        subtitle = "$width dp · 当前 $columns 栏",
        onDismiss = onDismiss,
        dismissContentDescription = "关闭分栏宽度",
        modifier = Modifier.testTag(FEED_COLUMN_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "完成",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = {
                    onEvent(
                        FeedEventV2.SetColumnWidth(width - FeedPreferencesV2.COLUMN_WIDTH_STEP_DP),
                    )
                },
                text = "−",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = width > FeedPreferencesV2.MIN_COLUMN_WIDTH_DP,
            )
            Text(
                text = "$width dp",
                style = typography.sectionTitle,
                color = colors.ink,
                modifier = Modifier.width(96.dp),
            )
            ThreadButton(
                onClick = {
                    onEvent(
                        FeedEventV2.SetColumnWidth(width + FeedPreferencesV2.COLUMN_WIDTH_STEP_DP),
                    )
                },
                text = "＋",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = width < FeedPreferencesV2.MAX_COLUMN_WIDTH_DP,
            )
            Spacer(Modifier.weight(1f))
            ThreadFilterChip(
                label = if (state.preferences.multiColumn) "分栏已开" else "分栏已关",
                selected = state.preferences.multiColumn,
                onClick = { onEvent(FeedEventV2.ToggleMultiColumn) },
            )
        }
        Spacer(Modifier.height(spacing.s3))
        Text(
            text = "列数 = 窗口宽度 ÷ 栏宽 + 1，与参考客户端一致；窗口窄时仍为单栏。",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}
