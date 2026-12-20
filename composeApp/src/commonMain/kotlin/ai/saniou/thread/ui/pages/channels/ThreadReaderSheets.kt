package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.thread.ReportReason
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadWatchLevel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * The reader's page-level dialogs on the design stack (`ThreadDialog`).
 *
 * Delete confirmation, the report reason picker and the watch-level sheet all have hosts
 * again (they were left without a surface when the old UI layer was removed). Each one is a
 * projection of reducer state; the reducer owns the flow, so a failed submit keeps the
 * reader's choice and message on screen instead of closing and showing only a toast.
 */

/** Tag of the delete confirmation dialog body. */
const val ReaderDeleteDialogTag: String = "thread-reader-delete-dialog"

/** Tag of the report dialog body. */
const val ReaderReportDialogTag: String = "thread-reader-report-dialog"

/** Tag of the watch-level dialog body. */
const val ReaderWatchDialogTag: String = "thread-reader-watch-dialog"

/** Tag of one watch-level row, keyed by the level's own wire name. */
fun readerWatchLevelTag(level: ThreadWatchLevel): String =
    "thread-reader-watch-level-${level.name.lowercase()}"

/**
 * 跳转楼层 / 跳转页码.
 *
 * A page-jump source (NMB) pages replies and has no floor, so the dialog asks for a page and
 * talks about pages. The reducer owns the input and its error; the dialog only dispatches.
 */
@Composable
internal fun ReaderJumpDialog(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val pageTarget = state.jumpCapability?.target == JumpTarget.PAGE
    ThreadDialog(
        visible = true,
        onDismiss = { onEvent(ThreadEvent.DismissJumpDialog) },
        title = if (pageTarget) "跳转页码" else "跳转楼层",
        dismissContentDescription = "关闭跳转",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = { onEvent(ThreadEvent.DismissJumpDialog) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "跳转",
                onClick = { onEvent(ThreadEvent.SubmitJump) },
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        val subtitle = if (pageTarget) {
            val current = state.pageIndex ?: 1
            state.totalPages?.let { "第 $current / $it 页" } ?: "当前第 $current 页"
        } else {
            state.totalFloors?.let { "第 1–$it 楼" } ?: "输入目标楼层"
        }
        BasicText(
            text = subtitle,
            style = typography.meta.copy(color = colors.inkMuted),
        )
        if (pageTarget) {
            val navigating = state.loadingPage != null
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                ThreadButton(
                    text = "上一页",
                    onClick = {
                        onEvent(ThreadEvent.DismissJumpDialog)
                        onEvent(ThreadEvent.LoadPreviousPage)
                    },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = state.hasPrevious && !navigating,
                )
                ThreadButton(
                    text = "下一页",
                    onClick = {
                        onEvent(ThreadEvent.DismissJumpDialog)
                        onEvent(ThreadEvent.LoadNextPage)
                    },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = state.hasNext && !navigating,
                )
            }
        }
        ThreadField(
            value = state.jumpInput,
            onValueChange = { onEvent(ThreadEvent.JumpInputChanged(it)) },
            label = if (pageTarget) "页码" else "楼层",
            placeholder = if (pageTarget) "1" else "#12",
            errorMessage = state.jumpError,
            type = ThreadFieldType.SingleLine,
            onSearch = { onEvent(ThreadEvent.SubmitJump) },
        )
    }
}

/** 删除这条回复: the reducer holds the target id, this confirms it. */
@Composable
internal fun ReaderDeleteDialog(
    post: ai.saniou.thread.feature.thread.ThreadPost?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "删除这条回复？",
        dismissContentDescription = "关闭删除确认",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "删除",
                onClick = onConfirm,
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        BasicText(
            text = post?.let {
                "${it.authorName} · ${it.postLabel ?: "#${it.floor}"}"
            } ?: "该回复",
            style = typography.body.copy(color = colors.inkSecondary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.s4)
                .testTag(ReaderDeleteDialogTag),
        )
    }
}

/**
 * 举报: the server's own flag reasons plus an optional message.
 *
 * [authorLine] names the target in the dialog subtitle (a floor, the OP, or a 楼中楼). A
 * source with no server reason list (Tieba opens the official page) still submits: the
 * connector picks the reason itself, so an empty list never blocks the button.
 */
@Composable
internal fun ReaderReportDialog(
    authorLine: String,
    reasons: List<ReportReason>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (reasonId: Int?, message: String) -> Unit,
    requiresReason: Boolean = true,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var selectedId by remember(reasons) { mutableStateOf(reasons.firstOrNull()?.id) }
    var message by remember { mutableStateOf("") }
    val selectedReason = reasons.firstOrNull { it.id == selectedId }
    val messageRequired = selectedReason?.requiresMessage == true && message.isBlank()
    val missingReason = requiresReason && reasons.isNotEmpty() && selectedId == null

    ThreadDialog(
        visible = true,
        onDismiss = { if (!loading) onDismiss() },
        title = "举报",
        dismissContentDescription = "关闭举报",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !loading,
            )
            ThreadButton(
                text = "提交举报",
                onClick = { onSubmit(selectedId, message) },
                size = ThreadButtonSize.Small,
                loading = loading,
                enabled = !messageRequired && !missingReason,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ReaderReportDialogTag),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = authorLine,
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "举报理由",
                style = typography.label.copy(color = colors.inkSecondary),
            )
            if (loading && reasons.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在加载举报理由…",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            } else if (reasons.isEmpty()) {
                BasicText(
                    text = if (requiresReason) {
                        "该来源未提供举报理由，提交后将由服务器选择默认理由。"
                    } else {
                        "该来源会在官方页面选择举报理由，提交后将打开该页面。"
                    },
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.s4),
                ) {
                    reasons.forEach { reason ->
                        ThreadChip(
                            label = reason.label,
                            onClick = { selectedId = reason.id },
                            selected = selectedId == reason.id,
                            enabled = !loading,
                        )
                    }
                }
            }
            ThreadField(
                value = message,
                onValueChange = { message = it },
                label = if (selectedReason?.requiresMessage == true) "补充说明" else "补充说明（可选）",
                placeholder = "说明举报原因",
                helper = if (selectedReason?.requiresMessage == true) "该理由需要补充说明" else null,
                type = ThreadFieldType.Multiline,
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { text ->
                BasicText(
                    text = text,
                    style = typography.meta.copy(color = colors.danger),
                )
            }
        }
    }
}

/**
 * 关注级别: only the levels the server really accepts; the current one carries the selected
 * state. A failure keeps the dialog open with the server's own words instead of a toast.
 */
@Composable
internal fun ReaderWatchDialog(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val current = state.header?.watchLevel
    val pending = state.watchPending
    ThreadDialog(
        visible = true,
        onDismiss = { onEvent(ThreadEvent.DismissWatchSheet) },
        title = "关注级别",
        dismissContentDescription = "关闭关注级别",
        actions = {
            ThreadButton(
                text = "关闭",
                onClick = { onEvent(ThreadEvent.DismissWatchSheet) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ReaderWatchDialogTag),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            state.header?.title?.takeIf { it.isNotBlank() }?.let { title ->
                BasicText(
                    text = title,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ThreadWatchLevel.entries.forEach { level ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadChip(
                        label = level.label,
                        selected = current == level,
                        onClick = { onEvent(ThreadEvent.SetWatchLevel(level)) },
                        enabled = pending == null,
                        modifier = Modifier.testTag(readerWatchLevelTag(level)),
                    )
                    BasicText(
                        text = level.summary,
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            }
            if (pending != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在保存…",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            }
        }
    }
}
