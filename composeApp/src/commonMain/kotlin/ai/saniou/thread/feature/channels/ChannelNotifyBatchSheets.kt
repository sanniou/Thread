package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadProgressBar
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHANNEL_NOTIFY_SHEET_TAG = "thread-channel-notify-sheet"
internal const val CHANNEL_BATCH_SIGN_SHEET_TAG = "thread-channel-batch-sign-sheet"

/**
 * Per-forum subscription level. The current level is the one the connector read from the
 * server; while a write is in flight its row shows a spinner, and the level is only updated
 * after the post-write re-read.
 */
@Composable
internal fun ChannelNotifySheet(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val sheet = state.forums.notify ?: return
    val channel = state.channel(sheet.channelId)
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing

    ThreadSheetScaffold(
        title = "订阅级别",
        subtitle = channel?.title,
        onDismiss = { onEvent(ChannelForumEvent.CloseNotifyLevel) },
        dismissContentDescription = "关闭订阅级别",
        modifier = Modifier.testTag(CHANNEL_NOTIFY_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelForumEvent.RetryNotifyLevel) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = sheet.phase == ChannelSheetPhase.Loading,
                enabled = sheet.phase != ChannelSheetPhase.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ChannelForumEvent.CloseNotifyLevel) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when (sheet.phase) {
            ChannelSheetPhase.Loading -> NotifyLoadingRow()
            ChannelSheetPhase.Error -> ThreadErrorState(
                title = "读取订阅级别失败",
                message = sheet.error,
                onRetry = { onEvent(ChannelForumEvent.RetryNotifyLevel) },
                modifier = Modifier.fillMaxWidth(),
            )
            ChannelSheetPhase.Idle, ChannelSheetPhase.Ready -> {
                val level = sheet.level
                if (level == null) {
                    Text(
                        text = "来源没有返回订阅级别。",
                        style = ThreadTheme.typography.meta,
                        color = colors.inkMuted,
                    )
                } else {
                    level.options.forEach { option ->
                        ThreadListRow(
                            title = option.label,
                            meta = if (option.id == level.currentId) {
                                "当前 · ${option.description}"
                            } else {
                                option.description
                            },
                            onClick = {
                                onEvent(ChannelForumEvent.SelectNotifyLevel(option.id))
                            },
                            selected = option.id == level.currentId,
                            enabled = sheet.pendingLevelId == null,
                            modifier = Modifier.testTag("channel-notify-level-${option.id}"),
                            trailing = {
                                if (sheet.pendingLevelId == option.id) ThreadSpinner(size = 14.dp)
                            },
                        )
                    }
                }
                sheet.error?.let { error ->
                    Spacer(Modifier.height(spacing.s3))
                    Text(
                        text = error,
                        style = ThreadTheme.typography.meta,
                        color = colors.danger,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotifyLoadingRow() {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 18.dp)
        Spacer(Modifier.width(spacing.s3))
        Text(
            text = "正在读取订阅级别…",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
    }
}

/**
 * One-key sign over every followed forum.
 *
 * The sheet shows the job's own progress (a finished forum per reported step) and the final
 * counts; slow mode is a real delay between sequential requests, not a cosmetic switch.
 */
@Composable
internal fun ChannelBatchSignSheet(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val sheet = state.forums.batchSign ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "一键签到",
        subtitle = "签到全部关注的板块",
        onDismiss = { onEvent(ChannelForumEvent.CloseBatchSign) },
        dismissContentDescription = "关闭一键签到",
        modifier = Modifier.testTag(CHANNEL_BATCH_SIGN_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelForumEvent.CloseBatchSign) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when (sheet.phase) {
            ChannelBatchSignPhase.Idle -> {
                Text(
                    text = "逐个签到关注的吧。失败的吧会如实计数，不会显示为成功。",
                    style = typography.uiBody,
                    color = colors.inkSecondary,
                )
                Spacer(Modifier.height(spacing.s4))
                ThreadChip(
                    label = "慢速模式",
                    selected = sheet.slowMode,
                    onClick = { onEvent(ChannelForumEvent.ToggleBatchSlowMode) },
                )
                Spacer(Modifier.height(spacing.s4))
                ThreadButton(
                    onClick = { onEvent(ChannelForumEvent.StartBatchSign) },
                    text = "开始签到",
                )
            }

            ChannelBatchSignPhase.Running -> {
                val progress = sheet.progress
                Text(
                    text = progress?.let { "正在签到 ${it.done}/${it.total} · ${it.channelName}" }
                        ?: "正在签到…",
                    style = typography.uiBody,
                    color = colors.ink,
                )
                Spacer(Modifier.height(spacing.s3))
                ThreadProgressBar(
                    fraction = progress?.let { p ->
                        if (p.total <= 0) null else p.done.toFloat() / p.total
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ChannelBatchSignPhase.Done -> {
                val result = sheet.result
                Text(
                    text = if (result == null || result.total == 0) {
                        "没有可签到的关注吧。"
                    } else {
                        "签到完成 · 共 ${result.total} 个 · 成功 ${result.signed} · 失败 ${result.failed}"
                    },
                    style = typography.uiBody,
                    color = colors.ink,
                )
            }

            ChannelBatchSignPhase.Error -> {
                ThreadErrorState(
                    title = "一键签到失败",
                    message = sheet.error,
                    onRetry = { onEvent(ChannelForumEvent.StartBatchSign) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
