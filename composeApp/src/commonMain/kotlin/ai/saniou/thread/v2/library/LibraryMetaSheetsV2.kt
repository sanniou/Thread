package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val LIBRARY_META_SHEET_TAG = "v2-library-meta-sheet"
internal const val LIBRARY_BULK_SHEET_TAG = "v2-library-bulk-sheet"
internal const val LIBRARY_SYNC_SHEET_TAG = "v2-library-sync-sheet"

/**
 * Bookmark name + reminder editor.
 *
 * Both fields are local metadata on the stored row: the name replaces the excerpt
 * headline in the list, and the reminder surfaces in the Library when it is due.
 * No notification is scheduled, and the copy says so — a reminder that silently
 * never fires would be worse than no reminder.
 */
@Composable
internal fun LibraryMetaSheetV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val item = state.metaItem ?: return
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    ThreadSheetScaffold(
        title = "收藏信息",
        subtitle = item.displayTitle,
        onDismiss = { onEvent(LibraryEventV2.CloseMeta) },
        dismissContentDescription = "关闭收藏信息",
        modifier = Modifier.testTag(LIBRARY_META_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.CloseMeta) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.metaSaving,
            )
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.SubmitMeta) },
                text = "保存",
                size = ThreadButtonSize.Compact,
                enabled = !state.metaSaving,
                loading = state.metaSaving,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ThreadTextField(
                value = state.metaNameDraft,
                onValueChange = { onEvent(LibraryEventV2.MetaNameChanged(it)) },
                label = "名称",
                placeholder = "给这条收藏起个名字（可留空）",
                singleLine = true,
                maxLength = 80,
            )
            Text(
                text = "提醒",
                style = typography.micro,
                color = colors.inkMuted,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                LibraryReminderChoiceV2.entries.forEach { choice ->
                    ThreadFilterChip(
                        label = choice.label,
                        selected = state.metaReminderDraft == choice,
                        onClick = { onEvent(LibraryEventV2.MetaReminderChanged(choice)) },
                    )
                }
            }
            Text(
                text = "提醒保存在本机：到期后收藏页会提示，不会推送系统通知。",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * Bulk delete confirmation.
 *
 * It names the real count and says what is deleted: local bookmark rows (and the
 * Tieba mirror's own collection for topic rows). The topic itself is untouched.
 */
@Composable
internal fun LibraryBulkRemoveSheetV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    if (!state.bulkConfirmOpen) return
    val count = state.selectedItems.size
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    ThreadSheetScaffold(
        title = "移除选中的 $count 条收藏？",
        onDismiss = { onEvent(LibraryEventV2.CancelBulkRemove) },
        dismissContentDescription = "取消批量移除",
        modifier = Modifier.testTag(LIBRARY_BULK_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.CancelBulkRemove) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.ConfirmBulkRemove) },
                text = "移除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "这 $count 条收藏会从本机删除；帖子与文章本身不会被删除。" +
                "移除后可以用列表底部的撤销恢复。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = spacing.s6,
                vertical = spacing.s4,
            ),
        )
    }
}

/**
 * Cloud subscription sync (NMB only).
 *
 * The cloud set is the NMB `feed` list; pushing uploads local-only subscriptions
 * and pulling only adds missing ones. The sheet names the subscription id it
 * writes to, because "synced" without saying where is not a useful claim.
 */
@Composable
internal fun LibrarySyncSheetV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    if (!state.syncSheetOpen) return
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    ThreadSheetScaffold(
        title = "云端订阅同步",
        subtitle = state.syncKey?.let { "订阅 ID：$it" } ?: "尚未设置订阅 ID",
        onDismiss = { onEvent(LibraryEventV2.CloseSync) },
        dismissContentDescription = "关闭订阅同步",
        modifier = Modifier.testTag(LIBRARY_SYNC_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.SyncPull) },
                text = "从云端补充",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !state.syncBusy,
                loading = state.syncBusy,
            )
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.SyncPush) },
                text = "推送本机",
                size = ThreadButtonSize.Compact,
                enabled = !state.syncBusy,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = "只有 NMB 有云端订阅列表。推送会把本机订阅上传到该订阅 ID；" +
                    "从云端补充只添加本机缺少的订阅，不会删除本机订阅。",
                style = typography.uiBody,
                color = colors.inkSecondary,
            )
            state.syncMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.uiBody,
                    color = colors.ink,
                )
            }
        }
    }
}
