package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.relativeTimeLabel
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
import kotlin.time.Clock

internal const val REFERENCE_SHEET_TAG = "thread-reference-sheet"
internal const val REFERENCE_LABEL_TAG = "thread-reference-label"
internal const val REFERENCE_OPEN_TOPIC_TAG = "thread-reference-open-topic"
internal const val REFERENCE_COPY_TAG = "thread-reference-copy"
internal const val REFERENCE_RETRY_TAG = "thread-reference-retry"

/**
 * The `>>No.N` reference sheet.
 *
 * A reference can name a post on another topic or a page the reader never loaded. The old
 * reader refused both with 引用不可用 even though the endpoint had already delivered the
 * post. This sheet is the real content: the source's own `No.<id>`, author hash, time, body
 * and images, plus the two actions the reference client offers — open the original topic and
 * copy `>>No.<id>`.
 *
 * The sheet never invents a floor or a page: opening the topic is the host's route job, and
 * the copy action uses the id the chip asked for, which is the token a composer accepts.
 */
@Composable
internal fun ThreadReferenceSheet(
    state: ThreadReferenceState,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
    /** Opens the referenced topic through the host's route; null hides the action. */
    onOpenTopic: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val reference = state.reference
    val fallbackLabel = state.requestedId?.let { "No.$it" }.orEmpty()

    ThreadSheetScaffold(
        title = "引用",
        subtitle = reference?.label ?: fallbackLabel,
        onDismiss = onDismiss,
        actions = {
            if (reference != null && onOpenTopic != null) {
                ThreadButton(
                    onClick = onOpenTopic,
                    text = "打开原帖",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(REFERENCE_OPEN_TOPIC_TAG),
                )
            }
            if (reference != null) {
                ThreadButton(
                    onClick = onCopy,
                    text = "复制引用号",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag(REFERENCE_COPY_TAG),
                )
            }
            ThreadButton(
                onClick = onDismiss,
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.s3)
                .testTag(REFERENCE_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            when {
                state.loading && reference == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text(
                        text = "正在读取引用…",
                        style = typography.meta,
                        color = colors.inkSecondary,
                    )
                }

                state.error != null && reference == null -> {
                    Text(
                        text = "引用不可用：${state.error}",
                        style = typography.meta,
                        color = colors.danger,
                    )
                    ThreadButton(
                        onClick = onRetry,
                        text = "重新读取",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(REFERENCE_RETRY_TAG),
                    )
                }

                reference != null -> {
                    Text(
                        text = reference.label,
                        style = typography.label,
                        color = colors.accent,
                        modifier = Modifier.testTag(REFERENCE_LABEL_TAG),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Text(
                            text = reference.authorName,
                            style = typography.uiBody,
                            color = colors.ink,
                        )
                        // A hash-identity source already prints the hash as the author;
                        // repeating it as ID:hash would be the same string twice.
                        if (reference.authorHash.isNotBlank() &&
                            reference.authorHash != reference.authorName
                        ) {
                            Text(
                                text = "ID:${reference.authorHash}",
                                style = typography.meta,
                                color = colors.inkMuted,
                            )
                        }
                        if (reference.isAdmin) {
                            Text(
                                text = "管理员",
                                style = typography.micro,
                                color = colors.accent,
                            )
                        }
                    }
                    reference.timeMs?.let { timeMs ->
                        Text(
                            text = relativeTimeLabel(
                                Clock.System.now().toEpochMilliseconds(),
                                timeMs,
                            ),
                            style = typography.meta,
                            color = colors.inkMuted,
                        )
                    }
                    if (reference.body.isNotBlank()) {
                        ThreadRichBody(source = reference.body, color = colors.ink)
                    } else {
                        Text(
                            text = "（无正文）",
                            style = typography.meta,
                            color = colors.inkMuted,
                        )
                    }
                    PostMediaGrid(reference.images)
                    if (state.error != null) {
                        // A refresh that failed but left the previous content on screen: say
                        // so instead of presenting stale content as the current answer.
                        Text(
                            text = "刷新失败：${state.error}",
                            style = typography.micro,
                            color = colors.danger,
                        )
                    }
                }
            }
        }
    }
}
