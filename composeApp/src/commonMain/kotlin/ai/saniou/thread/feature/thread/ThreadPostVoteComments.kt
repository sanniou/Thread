package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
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

internal const val QA_COMMENTS_TOGGLE_TAG = "qa-comments-toggle"
internal const val QA_COMMENTS_BLOCK_TAG = "qa-comments-block"

/**
 * Entry point of the comments under one Q&A answer.
 *
 * Offered only on an answer that carries the plugin's vote state; the panel loads the real
 * `GET /post_voting/comments` rows, so the entry is never a dead "0 comments" placeholder.
 */
@Composable
internal fun QaCommentsToggle(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (!state.dialect.supportsPostVoting || post.voting == null) return
    val loaded = state.qaComments.byPost[post.id]
    val label = if (loaded == null || loaded.comments.isEmpty()) {
        "评论"
    } else {
        "评论 ${compactPostCount(loaded.comments.size.toLong())}"
    }
    ThreadButton(
        onClick = { onEvent(ThreadEvent.ToggleQaComments(post.id)) },
        text = label,
        variant = ThreadButtonVariant.Quiet,
        size = ThreadButtonSize.Compact,
        modifier = Modifier.testTag(QA_COMMENTS_TOGGLE_TAG),
    )
}

/**
 * Inline comments panel of one answer.
 *
 * It keeps the already loaded rows when collapsed; only the first open and "加载更多" hit the
 * server. A non-empty batch is treated as "maybe more" because the endpoint gives no total, and
 * the next request's empty answer is the only end the plugin reports.
 */
@Composable
internal fun QaCommentsBlock(
    post: ThreadPost,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (state.qaComments.targetPostId != post.id) return
    val panel = state.qaComments
    val page = panel.commentsOf(post.id)
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s2)
            .testTag(QA_COMMENTS_BLOCK_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadDivider()
        when {
            page.loading && page.comments.isEmpty() -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text("正在加载评论…", style = typography.meta, color = colors.inkMuted)
            }

            page.error != null && page.comments.isEmpty() -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(page.error, style = typography.meta, color = colors.danger)
                ThreadButton(
                    onClick = { onEvent(ThreadEvent.LoadMoreQaComments(post.id)) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            page.comments.isEmpty() -> Text(
                "还没有评论",
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> page.comments.forEach { comment ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                            Text(
                                comment.name?.takeIf(String::isNotBlank) ?: comment.username,
                                style = typography.label,
                                color = colors.inkSecondary,
                            )
                            if (comment.timeLabel.isNotBlank()) {
                                Text(
                                    comment.timeLabel,
                                    style = typography.micro,
                                    color = colors.inkMuted,
                                )
                            }
                        }
                        Text(comment.body, style = typography.meta, color = colors.ink)
                    }
                    ThreadChip(
                        label = "♥ ${compactPostCount(comment.voteCount)}",
                        selected = comment.userVoted,
                        onClick = {
                            onEvent(ThreadEvent.VoteQaComment(post.id, comment.id, !comment.userVoted))
                        },
                    )
                }
            }
        }
        if (page.nextCursor != null) {
            ThreadButton(
                onClick = { onEvent(ThreadEvent.LoadMoreQaComments(post.id)) },
                text = "加载更多",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = page.loading,
            )
        }
        if (page.error != null && page.comments.isNotEmpty()) {
            Text(page.error, style = typography.micro, color = colors.danger)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTextField(
                value = panel.draftOf(post.id),
                onValueChange = { onEvent(ThreadEvent.QaCommentDraftChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "写评论…",
                singleLine = false,
                error = panel.error,
            )
            ThreadButton(
                onClick = { onEvent(ThreadEvent.SubmitQaComment(post.id)) },
                text = "发送",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = panel.draftOf(post.id).isNotBlank(),
                loading = panel.isSending(post.id),
            )
        }
    }
}
