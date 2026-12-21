package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.thread.ThreadReferenceState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
 * The `>>No.N` reference dialog: the source's own `No.<id>`, author hash, time, body and
 * images, plus the two real actions — open the original topic and copy `>>No.<id>`.
 *
 * A reference can name a post on another topic or on a page the reader never loaded. The
 * endpoint already delivered the post, so the dialog shows that real content instead of
 * refusing with 引用不可用. It never invents a floor or a page.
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
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val reference = state.reference
    val fallbackLabel = state.requestedId?.let { "No.$it" }.orEmpty()

    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "引用",
        dismissContentDescription = "关闭引用",
        actions = {
            if (reference != null && onOpenTopic != null) {
                ThreadButton(
                    text = "打开原帖",
                    onClick = onOpenTopic,
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(REFERENCE_OPEN_TOPIC_TAG),
                )
            }
            if (reference != null) {
                ThreadButton(
                    text = "复制引用号",
                    onClick = onCopy,
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    modifier = Modifier.testTag(REFERENCE_COPY_TAG),
                )
            }
            ThreadButton(
                text = "关闭",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag(REFERENCE_SHEET_TAG),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (reference == null) {
                BasicText(
                    text = fallbackLabel,
                    style = typography.label.copy(color = colors.inkSecondary),
                    modifier = Modifier.testTag(REFERENCE_LABEL_TAG),
                )
            }
            when {
                state.loading && reference == null -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadSpinner(size = 16.dp)
                    BasicText(
                        text = "正在读取引用…",
                        style = typography.meta.copy(color = colors.inkSecondary),
                    )
                }

                state.error != null && reference == null -> {
                    BasicText(
                        text = "引用不可用：${state.error}",
                        style = typography.meta.copy(color = colors.danger),
                    )
                    ThreadButton(
                        text = "重新读取",
                        onClick = onRetry,
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag(REFERENCE_RETRY_TAG),
                    )
                }

                reference != null -> {
                    BasicText(
                        text = reference.label,
                        style = typography.label.copy(color = colors.accent),
                        modifier = Modifier.testTag(REFERENCE_LABEL_TAG),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    ) {
                        BasicText(
                            text = reference.authorName,
                            style = typography.body.copy(color = colors.ink),
                        )
                        // A hash-identity source already prints the hash as the author;
                        // repeating it as ID:hash would be the same string twice.
                        if (reference.authorHash.isNotBlank() &&
                            reference.authorHash != reference.authorName
                        ) {
                            BasicText(
                                text = "ID:${reference.authorHash}",
                                style = typography.meta.copy(color = colors.inkMuted),
                            )
                        }
                        if (reference.isAdmin) {
                            BasicText(
                                text = "管理员",
                                style = typography.label.copy(color = colors.accent),
                            )
                        }
                    }
                    reference.timeMs?.let { timeMs ->
                        BasicText(
                            text = relativeTimeLabel(
                                Clock.System.now().toEpochMilliseconds(),
                                timeMs,
                            ),
                            style = typography.meta.copy(color = colors.inkMuted),
                        )
                    }
                    if (reference.body.isNotBlank()) {
                        ThreadRichBody(source = reference.body)
                    } else {
                        BasicText(
                            text = "（无正文）",
                            style = typography.meta.copy(color = colors.inkMuted),
                        )
                    }
                    PostImages(images = reference.images)
                    if (state.error != null) {
                        // A refresh that failed but left the previous content on screen: say
                        // so instead of presenting stale content as the current answer.
                        BasicText(
                            text = "刷新失败：${state.error}",
                            style = typography.label.copy(color = colors.danger),
                            modifier = Modifier.padding(top = spacing.s4),
                        )
                    }
                }
            }
        }
    }
}
