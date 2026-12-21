package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPageError
import ai.saniou.thread.feature.thread.ThreadSuggestedTopic
import ai.saniou.thread.feature.thread.ThreadWindowError
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

internal const val SUGGESTED_TOPICS_TAG = "thread-suggested-topics"

/** 加载更早的楼层: the server-window edge control above the title. */
@Composable
internal fun ReaderPreviousRow(onLoad: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = ThreadTheme.spacing.s8),
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadButton(
            text = "加载更早的楼层",
            onClick = onLoad,
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
    }
}

/** A failed page inserted where the gap is, with the reducer's own retry. */
@Composable
internal fun ReaderPageErrorRow(failure: ThreadPageError, onRetry: () -> Unit) {
    ReaderBanner(
        message = "第 ${failure.page} 页加载失败：${failure.message}",
        actionLabel = "重试",
        onAction = onRetry,
        modifier = Modifier.padding(vertical = ThreadTheme.spacing.s4),
    )
}

/** A failed earlier/later window edge, retried at the edge it failed on. */
@Composable
internal fun ReaderWindowErrorRow(error: ThreadWindowError, onRetry: (Boolean) -> Unit) {
    ReaderBanner(
        message = if (error.earlier) {
            "更早的楼层加载失败：${error.message}"
        } else {
            "更新的楼层加载失败：${error.message}"
        },
        actionLabel = "重试",
        onAction = { onRetry(error.earlier) },
        modifier = Modifier.padding(vertical = ThreadTheme.spacing.s4),
    )
}

/** Empty-reply invitation inside the stream (not the empty-topic surface). */
@Composable
internal fun ReaderEmptyReplies(canReply: Boolean, onStartReply: () -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = "还没有回复",
            style = typography.heading.copy(color = colors.ink),
        )
        BasicText(
            text = "来抢沙发。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
        if (canReply) {
            ThreadButton(
                text = "回复",
                onClick = onStartReply,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/**
 * 相关话题 footer（`suggested_topics`）。
 *
 * Renders nothing when the server offered none: a source that cannot suggest topics should
 * not show an empty heading. Each row carries the real topic id the source returned.
 */
@Composable
internal fun ReaderSuggestedTopics(
    topics: List<ThreadSuggestedTopic>,
    onOpenTopic: (String) -> Unit,
) {
    if (topics.isEmpty()) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4)
            .testTag(SUGGESTED_TOPICS_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        BasicText(
            text = "相关话题",
            style = typography.label.copy(color = colors.inkSecondary),
            modifier = Modifier.padding(vertical = spacing.s4),
        )
        topics.forEach { topic ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenTopic(topic.topicId) }
                    .padding(vertical = spacing.s6)
                    .testTag("thread-suggested-${topic.topicId}"),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = topic.title,
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (topic.channelName.isNotBlank()) add(topic.channelName)
                    if (topic.replyCount > 0) add("${topic.replyCount} 回复")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    BasicText(
                        text = meta,
                        style = typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
