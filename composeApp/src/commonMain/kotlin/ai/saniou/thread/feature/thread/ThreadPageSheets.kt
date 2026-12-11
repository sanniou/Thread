package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.paging.JumpTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/** Jump, delete and report sheets. They own only their form state; the reducer owns the flow. */
@Composable
internal fun ThreadJumpDialog(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    // A page-jump source (NMB) pages replies; it has no floor, so the dialog must ask for a
    // page and talk about pages. Printing 「第 1–N 楼」 there was both wrong and unusable.
    val pageTarget = state.jumpCapability?.target == JumpTarget.PAGE
    ThreadSheetScaffold(
        title = if (pageTarget) "跳转页码" else "跳转楼层",
        subtitle = if (pageTarget) {
            val current = state.pageIndex ?: 1
            state.totalPages?.let { "第 $current / $it 页" } ?: "当前第 $current 页"
        } else {
            state.totalFloors?.let { "第 1–$it 楼" } ?: "输入目标楼层"
        },
        onDismiss = { onEvent(ThreadEvent.DismissJumpDialog) },
        actions = {
            ThreadButton(
                onClick = { onEvent(ThreadEvent.DismissJumpDialog) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ThreadEvent.SubmitJump) },
                text = "跳转",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        if (pageTarget) {
            val navigating = state.loadingPage != null
            Row(
                modifier = Modifier.padding(bottom = ThreadTheme.spacing.s3),
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
            ) {
                ThreadButton(
                    onClick = {
                        onEvent(ThreadEvent.DismissJumpDialog)
                        onEvent(ThreadEvent.LoadPreviousPage)
                    },
                    text = "上一页",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = state.hasPrevious && !navigating,
                )
                ThreadButton(
                    onClick = {
                        onEvent(ThreadEvent.DismissJumpDialog)
                        onEvent(ThreadEvent.LoadNextPage)
                    },
                    text = "下一页",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = state.hasNext && !navigating,
                )
            }
        }
        ThreadTextField(
            value = state.jumpInput,
            onValueChange = { onEvent(ThreadEvent.JumpInputChanged(it)) },
            label = if (pageTarget) "页码" else "楼层",
            placeholder = if (pageTarget) "1" else "#12",
            error = state.jumpError,
            singleLine = true,
            imeAction = ImeAction.Go,
            onImeAction = { onEvent(ThreadEvent.SubmitJump) },
            appearance = ThreadTextFieldAppearance.Boxed,
        )
    }
}

@Composable
internal fun ThreadDeleteDialog(
    post: ThreadPost?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSheetScaffold(
        title = "删除这条回复？",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = post?.let {
                "${it.authorName} · ${it.postLabel ?: "#${it.floor}"}"
            } ?: "该回复",
            style = ThreadTheme.typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(vertical = spacing.s3),
        )
    }
}

/**
 * C18 report sheet: the server's flag reasons plus an optional message.
 *
 * The thread reducer is untouched: `ThreadScreen` intercepts the post-menu
 * report event and opens this sheet instead of firing the report effect, so the
 * reader can choose a reason. A source that exposes no reasons still reports
 * through its own path (Tieba validates the target and opens the official form),
 * so [requiresReason] is false there and the submit button stays enabled.
 */
@Composable
internal fun ThreadReportDialog(
    post: ThreadPost?,
    reasons: List<ReportReason>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (reasonId: Int?, message: String) -> Unit,
    /** False when the source picks the reason itself (official report page). */
    requiresReason: Boolean = true,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var selectedId by remember(reasons) { mutableStateOf(reasons.firstOrNull()?.id) }
    var message by remember { mutableStateOf("") }
    val selectedReason = reasons.firstOrNull { it.id == selectedId }
    val messageRequired = selectedReason?.requiresMessage == true && message.isBlank()
    // A source with no reason list has nothing to select, so blocking submit there would
    // be a dead end: the server (or the official page) picks the reason instead.
    val missingReason = requiresReason && reasons.isNotEmpty() && selectedId == null

    ThreadSheetScaffold(
        title = "举报",
        subtitle = post?.let {
            it.authorName + " · " + (it.postLabel ?: "#${it.floor}")
        },
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !loading,
            )
            ThreadButton(
                onClick = { onSubmit(selectedId, message) },
                text = "提交举报",
                size = ThreadButtonSize.Compact,
                loading = loading,
                enabled = !messageRequired && !missingReason,
            )
        },
    ) {
        Text(
            text = "举报理由",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(top = spacing.s3, bottom = spacing.s1),
        )
        if (loading && reasons.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                modifier = Modifier.padding(vertical = spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在加载举报理由…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        } else if (reasons.isEmpty()) {
            Text(
                text = if (requiresReason) {
                    "该来源未提供举报理由，提交后将由服务器选择默认理由。"
                } else {
                    "该来源会在官方页面选择举报理由，提交后将打开该页面。"
                },
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(vertical = spacing.s2),
            )
        } else {
            reasons.forEach { reason ->
                ThreadChip(
                    label = reason.label,
                    onClick = { selectedId = reason.id },
                    selected = selectedId == reason.id,
                    enabled = !loading,
                    modifier = Modifier.padding(vertical = spacing.s1),
                )
            }
        }
        ThreadTextField(
            value = message,
            onValueChange = { message = it },
            label = if (selectedReason?.requiresMessage == true) "补充说明" else "补充说明（可选）",
            placeholder = "说明举报原因",
            helper = if (selectedReason?.requiresMessage == true) "该理由需要补充说明" else null,
            singleLine = false,
            enabled = !loading,
            maxLength = 500,
            appearance = ThreadTextFieldAppearance.Boxed,
            modifier = Modifier.padding(top = spacing.s3),
        )
        error?.let { text ->
            Text(
                text = text,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
    }
}

/**
 * 关注级别 sheet（`TopicTrackingConnector`）。
 *
 * 只列出服务器真的接受的级别；当前级别带勾，提交中禁用整列，失败时把服务器的原话留在
 * 面板里，而不是关掉面板再弹一个 toast——读者刚点的东西不该被一个临时网络错误吞掉。
 */
@Composable
internal fun ThreadWatchSheet(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val current = state.header?.watchLevel
    val pending = state.watchPending

    ThreadSheetScaffold(
        title = "关注级别",
        subtitle = state.header?.title,
        onDismiss = { onEvent(ThreadEvent.DismissWatchSheet) },
        actions = {
            ThreadButton(
                onClick = { onEvent(ThreadEvent.DismissWatchSheet) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        ThreadWatchLevel.entries.forEach { level ->
            ThreadChip(
                label = level.label,
                selected = current == level,
                onClick = { onEvent(ThreadEvent.SetWatchLevel(level)) },
                enabled = pending == null,
                modifier = Modifier
                    .padding(vertical = spacing.s1)
                    .testTag("thread-watch-level-${level.name.lowercase()}"),
            )
            Text(
                text = level.summary,
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(bottom = spacing.s2),
            )
        }
        if (pending != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                modifier = Modifier.padding(vertical = spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在保存…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}
