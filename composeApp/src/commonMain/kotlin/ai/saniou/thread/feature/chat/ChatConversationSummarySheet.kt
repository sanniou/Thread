package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadChipRow
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val AI_SUMMARY_BUTTON_TAG = "chat-ai-summary-button"
internal const val AI_SUMMARY_SHEET_TAG = "chat-ai-summary-sheet"
internal const val AI_SUMMARY_BODY_TAG = "chat-ai-summary-body"
internal const val AI_SUMMARY_GENERATE_TAG = "chat-ai-summary-generate"
internal const val AI_SUMMARY_COPY_TAG = "chat-ai-summary-copy"

/** The visible label of the entry point; also its content description. */
internal const val AI_SUMMARY_LABEL = "AI 总结"

/**
 * C42 sheet: summarise the last N hours of this channel through the `discourse-ai` plugin.
 *
 * Everything here is a real server answer. The sheet has exactly four states — idle (no run yet
 * for this window), running (spinner, generate disabled; the server rate-limits to 6 runs per
 * 5 minutes, so nothing auto-retries), ready (selectable summary + copy) and error (the server's
 * own message + retry). Changing the window clears the text, because a one-day summary under a
 * one-hour label would be a lie the reader cannot detect.
 */
@Composable
internal fun ChatAiSummarySheet(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val running = state.summaryRunning

    ThreadSheetScaffold(
        title = AI_SUMMARY_LABEL,
        subtitle = "由站点的 discourse-ai 插件生成，可能需要几十秒；同一站点每 5 分钟最多 6 次。",
        onDismiss = { onEvent(ChatConversationEvent.ToggleSummary) },
        dismissContentDescription = "关闭 AI 总结",
        modifier = Modifier.testTag(AI_SUMMARY_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChatConversationEvent.ToggleSummary) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            Text(
                text = "时间范围",
                style = typography.label,
                color = colors.inkSecondary,
            )
            // 168 小时 is a long label; wrap onto two rows instead of clipping a narrow sheet.
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                CHAT_SUMMARY_SINCE_HOURS.chunked(4).forEach { row ->
                    ThreadChipRow {
                        row.forEach { hours ->
                            ThreadChip(
                                label = "$hours 小时",
                                selected = hours == state.summarySinceHours,
                                enabled = !running,
                                onClick = {
                                    onEvent(
                                        ChatConversationEvent.SummarySinceChanged(hours),
                                    )
                                },
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.GenerateSummary) },
                    text = if (state.hasSummary) "重新生成" else "生成总结",
                    enabled = state.canGenerateSummary,
                    loading = running,
                    modifier = Modifier.testTag(AI_SUMMARY_GENERATE_TAG),
                )
                if (state.hasSummary && !running) {
                    ThreadButton(
                        onClick = { onEvent(ChatConversationEvent.CopySummary) },
                        text = "复制",
                        variant = ThreadButtonVariant.Secondary,
                        modifier = Modifier.testTag(AI_SUMMARY_COPY_TAG),
                    )
                }
            }
            when {
                running -> SummaryRunningBlock()
                state.summaryError != null -> ThreadErrorState(
                    title = "生成总结失败",
                    message = state.summaryError,
                    onRetry = { onEvent(ChatConversationEvent.GenerateSummary) },
                )

                state.hasSummary -> SummaryBodyBlock(state.summaryText.orEmpty())
                else -> Text(
                    text = "选择时间范围后生成总结。总结只覆盖该时间范围内的消息，不会改动频道内容。",
                    style = typography.uiBody,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun SummaryRunningBlock() {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSpinner()
        Text(
            text = "正在生成总结，请稍候…",
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
        )
    }
}

@Composable
private fun SummaryBodyBlock(summary: String) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .background(colors.surfaceSunken, RoundedCornerShape(ThreadTheme.radii.md))
            .padding(spacing.s4),
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = summary,
                    style = ThreadTheme.typography.uiBody,
                    color = colors.ink,
                    modifier = Modifier.testTag(AI_SUMMARY_BODY_TAG),
                )
            }
        }
    }
}
