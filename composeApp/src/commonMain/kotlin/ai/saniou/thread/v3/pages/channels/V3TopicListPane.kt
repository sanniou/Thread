package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3EmptyKind
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3Row
import ai.saniou.coreui.v3.primitives.V3RowVariant
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.primitives.V3Toolbar
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.channels.ChannelTopicsPhaseV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Middle column: the selected channel's real topic page.
 *
 * Paging is the v2 store's own (`LoadMore` / `Retry`), so this pane only renders the
 * four states the store exposes: first page loading, first page failed, empty, loaded.
 * A topic row's reply count is printed only when the payload carried one.
 */
@Composable
fun V3TopicListPane(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    selectedTopicId: String?,
    onSelectTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val channel = state.selectedChannel
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(V3ChannelsTestTags.TopicList),
    ) {
        V3Toolbar(
            title = channel?.title ?: "主题",
            subtitle = state.totalItems?.let { "$it 主题" },
            onBack = onBack,
            backContentDescription = "返回板块目录",
            actions = {
                V3IconButton(
                    contentDescription = "刷新主题列表",
                    onClick = { onEvent(ChannelEventV2.RefreshTopics) },
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                    enabled = channel != null,
                ) {
                    BasicText(
                        text = "↻",
                        style = ThreadV3Theme.typography.bodyStrong.copy(color = colors.inkSecondary),
                    )
                }
            },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                channel == null -> V3Empty(
                    title = "选择一个板块",
                    message = "左侧目录里选一个板块，它的主题会加载到这里。",
                    modifier = Modifier.align(Alignment.Center),
                )

                state.isTopicsLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { V3SkeletonRow() }
                }

                state.topicsError != null && state.topics.isEmpty() -> V3Empty(
                    title = "主题读取失败",
                    message = state.topicsError,
                    kind = V3EmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ChannelEventV2.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.topics.isEmpty() -> V3Empty(
                    title = "这个板块还没有主题",
                    message = "来源返回了空列表。刷新会重新请求第一页。",
                    actionLabel = "刷新",
                    onAction = { onEvent(ChannelEventV2.RefreshTopics) },
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items = state.topics, key = { topic -> topic.id }) { topic ->
                        TopicRow(
                            topic = topic,
                            selected = topic.topicId == selectedTopicId,
                            onClick = { onSelectTopic(topic.topicId) },
                        )
                    }
                    item(key = "topic-list-footer") {
                        TopicListFooter(state = state, onEvent = onEvent)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicRow(topic: ChannelTopicV2, selected: Boolean, onClick: () -> Unit) {
    val colors = ThreadV3Theme.colors
    val feed = topic.feed
    val meta = listOfNotNull(
        feed.authorName.takeIf { it.isNotBlank() },
        feed.timeLabel.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    V3Row(
        title = feed.title,
        meta = meta.takeIf { it.isNotBlank() },
        variant = V3RowVariant.Thread,
        unread = feed.unread,
        selected = selected,
        onClick = onClick,
        trailing = when {
            feed.replyCountKnown -> {
                {
                    BasicText(
                        text = "${feed.replyCount} 回复",
                        style = ThreadV3Theme.typography.meta.copy(
                            color = colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
            }

            feed.hotLabel != null -> {
                {
                    BasicText(
                        text = feed.hotLabel.orEmpty(),
                        style = ThreadV3Theme.typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                }
            }

            else -> null
        },
    )
}

@Composable
private fun TopicListFooter(state: ChannelStateV2, onEvent: (ChannelEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        when {
            state.topicsPhase == ChannelTopicsPhaseV2.LoadingMore -> V3SkeletonRow()

            state.loadMoreError != null -> {
                BasicText(
                    text = state.loadMoreError,
                    style = ThreadV3Theme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.s16),
                )
                V3Button(
                    text = "重试",
                    onClick = { onEvent(ChannelEventV2.LoadMore) },
                    variant = V3ButtonVariant.Secondary,
                    size = V3ButtonSize.Small,
                )
            }

            state.hasMore -> V3Button(
                text = "加载更多",
                onClick = { onEvent(ChannelEventV2.LoadMore) },
                variant = V3ButtonVariant.Ghost,
                size = V3ButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadV3Theme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
