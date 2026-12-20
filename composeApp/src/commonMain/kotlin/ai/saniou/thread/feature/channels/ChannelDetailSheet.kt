package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private const val CHANNEL_DETAIL_SHEET_TAG = "thread-channel-detail-sheet"

@Composable
internal fun ChannelTopicRow(
    topic: ChannelTopic,
    state: ChannelState,
    onClick: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val feed = topic.feed
    // A title the payload left blank stays absent in the model; an NMB row shows its body
    // instead, and a blank body omits the title line rather than printing a placeholder.
    val heading = listHeading(feed.title, feed.excerpt, feed.usesPlaceholderSentinels)
    val body = if (heading?.fromBody == true) {
        ""
    } else {
        feed.excerpt.ifBlank {
            listOf(feed.channelName)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }
    }
    // The disc is not the name: every row names its author here, portrait or not.
    val meta = listOfNotNull(
        feed.authorName.takeIf { it.isNotBlank() },
        body.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    ThreadListRow(
        title = heading?.text.orEmpty(),
        meta = meta,
        onClick = onClick,
        modifier = Modifier.testTag("channel-topic-${feed.id}"),
        highlighted = topic.id == state.focusedTopicId,
        contextMenuItems = listOf(
            ThreadPopoverEntry.Item(label = "打开", onClick = onClick),
        ),
        avatarName = feed.authorName.ifBlank { null },
        avatarSource = state.selectedSource?.accent,
        showAvatar = feed.showAuthorAvatar,
        minHeight = if (ThreadTheme.window.isPhone) 72.dp else 76.dp,
        badges = {
            if (topic.pinned) {
                ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Accent)
            }
            feed.tags.take(2).forEach { tag -> ThreadTag(text = tag) }
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = feed.timeLabel,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
                Text(
                    text = "${compactCountLabel(feed.replyCount)} 回复",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        contentDescription = "主题：${heading?.text.orEmpty()}",
    )
}

/**
 * Forum detail (吧资料) sheet. It renders only connector payload: a missing count
 * is absent, empty member/thread lists drop their section, and a `null` detail
 * says so instead of showing invented rows.
 */
@Composable
internal fun ChannelDetailSheet(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val channelId = state.detailChannelId ?: return
    val channel = state.channel(channelId)
    val detail = state.detail
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "板块详情",
        subtitle = channel?.title ?: channelId,
        onDismiss = { onEvent(ChannelEvent.CloseChannelDetail) },
        dismissContentDescription = "关闭板块详情",
        modifier = Modifier.testTag(CHANNEL_DETAIL_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelEvent.CloseChannelDetail) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEvent.RetryChannelDetail) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = state.detailPhase == ChannelDetailPhase.Loading,
                enabled = state.detailPhase != ChannelDetailPhase.Loading,
            )
        },
    ) {
        when {
            state.detailPhase == ChannelDetailPhase.Loading -> Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                ThreadSpinner(size = 18.dp)
                Spacer(Modifier.width(spacing.s3))
                Text(
                    text = "正在读取板块详情…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }

            state.detailPhase == ChannelDetailPhase.Error -> ThreadErrorState(
                title = "读取板块详情失败",
                message = state.detailError,
                onRetry = { onEvent(ChannelEvent.RetryChannelDetail) },
                modifier = Modifier.fillMaxWidth(),
            )

            detail == null -> ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "暂无板块详情",
                body = "该来源没有返回这个板块的资料。",
                primaryAction = {
                    ThreadButton(
                        onClick = { onEvent(ChannelEvent.RetryChannelDetail) },
                        text = "重新读取",
                        size = ThreadButtonSize.Compact,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            else -> ChannelDetailBody(
                detail = detail,
                state = state,
                onEvent = onEvent,
            )
        }
    }
}
