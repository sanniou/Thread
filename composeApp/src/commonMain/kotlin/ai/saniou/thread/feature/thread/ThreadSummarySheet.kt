package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val SUMMARY_SHEET_TAG = "thread-ai-summary"

/**
 * `discourse-ai` topic summary sheet.
 *
 * The text is the plugin's own `summarized_text`, rendered through the shared body grammar so a
 * Markdown answer keeps its structure. The footer names the model and the staleness the server
 * reported; neither number is derived locally.
 */
@Composable
internal fun ThreadSummarySheet(
    state: ThreadSummaryState,
    onDismiss: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val summary = state.summary
    ThreadSheetScaffold(
        title = "AI 摘要",
        subtitle = "由站点安装的 discourse-ai 生成",
        onDismiss = onDismiss,
        actions = {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    summary?.let { value ->
                        Text(
                            text = listOfNotNull(
                                value.algorithm?.let { "模型 $it" },
                                value.newPostsSinceSummary.takeIf { it > 0 }
                                    ?.let { "摘要后有 $it 条新回复" },
                                "已过期".takeIf { value.outdated },
                            ).joinToString(" · "),
                            style = typography.micro,
                            color = colors.inkMuted,
                        )
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f))
                    if (summary?.canRegenerate == true) {
                        ThreadButton(
                            onClick = onRegenerate,
                            text = "重新生成",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                            enabled = !state.loading,
                            loading = state.loading,
                        )
                    }
                    ThreadButton(
                        onClick = onDismiss,
                        text = "关闭",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.s3)
                .testTag(SUMMARY_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when {
                state.loading && summary == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text(
                        text = "正在生成摘要，首次生成可能需要一两分钟…",
                        style = typography.meta,
                        color = colors.inkSecondary,
                    )
                }

                state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
                    Text(
                        text = state.error,
                        style = typography.meta,
                        color = colors.danger,
                    )
                    ThreadButton(
                        onClick = onRegenerate,
                        text = "重试",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }

                summary != null && summary.text.isNotBlank() -> ThreadRichBody(
                    source = summary.text,
                    style = typography.postBody,
                    color = colors.ink,
                )

                summary != null -> Text(
                    text = "服务器返回了空摘要。",
                    style = typography.meta,
                    color = colors.inkSecondary,
                )

                else -> Text(
                    text = "暂无摘要。",
                    style = typography.meta,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}
