package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Avatar
import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3ChipVariant
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3EmptyKind
import ai.saniou.coreui.v3.primitives.V3Hairline
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.primitives.v3Hovered
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelForumEventV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.channels.ChannelTopicsPhaseV2
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Middle column: the selected channel's real topic page.
 *
 * The header is the channel itself — name at `title`, the source badge, the two counters the
 * catalog really carries (`topicCount` / `postCount`) and the board description. The sort row
 * appears only when the wired connector can honour it (`supportsChannelSort`); a source that
 * serves one fixed order gets no row at all instead of chips that do nothing.
 *
 * Paging stays the v2 store's own (`LoadMore` / `Retry`), so this pane only renders the four
 * states the store exposes. A topic row prints a reply count only when the payload carried one.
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
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(V3ChannelsTestTags.TopicList),
    ) {
        ChannelHeader(state = state, onEvent = onEvent, onBack = onBack)
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.selectedChannel == null -> V3Empty(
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

/**
 * Channel header. Its first row is exactly [ThreadV3Layout.toolbarHeight] tall so the hairline
 * lands on the same y as the directory and reader toolbars; the meta block sits under it.
 */
@Composable
private fun ChannelHeader(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val channel = state.selectedChannel
    val source = state.selectedSource
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadV3Layout.toolbarHeight)
                .padding(start = if (onBack == null) spacing.s16 else 0.dp, end = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (onBack != null) {
                V3IconButton(
                    contentDescription = "返回板块目录",
                    onClick = onBack,
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Medium,
                ) {
                    BasicText(
                        text = "←",
                        style = typography.heading.copy(color = colors.ink),
                    )
                }
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = channel?.title ?: "主题",
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (source != null && source.name.isNotBlank()) {
                    V3Chip(label = source.name, variant = V3ChipVariant.Tag)
                }
            }
            V3IconButton(
                contentDescription = "刷新主题列表",
                onClick = { onEvent(ChannelEventV2.RefreshTopics) },
                variant = V3IconButtonVariant.Plain,
                size = V3IconButtonSize.Small,
                enabled = channel != null,
            ) {
                BasicText(
                    text = "↻",
                    style = typography.bodyStrong.copy(color = colors.inkSecondary),
                )
            }
        }
        V3Hairline()
        if (channel != null) {
            ChannelMetaBlock(
                channel = channel,
                loadedTopics = state.totalItems,
                sort = state.forums.sort,
                sortable = source?.supportsChannelSort == true,
                onSelectSort = { sort -> onEvent(ChannelForumEventV2.SetSort(sort)) },
            )
        }
    }
}

@Composable
private fun ChannelMetaBlock(
    channel: ChannelItemV2,
    loadedTopics: Long?,
    sort: ChannelTopicSort,
    sortable: Boolean,
    onSelectSort: (ChannelTopicSort) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val topics = channel.topicCount ?: loadedTopics
    val meta = listOfNotNull(
        topics?.let { "$it 主题" },
        channel.postCount?.let { "$it 回复" },
    ).joinToString(" · ")
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.s16, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        if (meta.isNotBlank()) {
            BasicText(
                text = meta,
                style = typography.meta.copy(
                    color = colors.inkMuted,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (channel.description.isNotBlank()) {
            BasicText(
                text = channel.description,
                style = typography.body.copy(color = colors.inkSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (sortable) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = "排序",
                    style = typography.label.copy(color = colors.inkMuted),
                )
                ChannelTopicSort.entries.forEach { option ->
                    V3Chip(
                        label = option.label,
                        variant = V3ChipVariant.Filter,
                        selected = option == sort,
                        onClick = { onSelectSort(option) },
                    )
                }
            }
        }
    }
}

/**
 * One topic row of contract §4: 28dp initials avatar, `bodyStrong` title, a real meta line and
 * a selection state made of `accentSoft` plus a 2dp accent bar — never a full pill. Hover is an
 * 80ms background fade, and the unread dot is painted only when the feed item carries it.
 */
@Composable
private fun TopicRow(topic: ChannelTopicV2, selected: Boolean, onClick: () -> Unit) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val density = ThreadV3Theme.density
    val motion = ThreadV3Theme.motion
    val feed = topic.feed
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.v3Hovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "v3-topic-row-background",
    )
    val accent = colors.accent
    val meta = listOfNotNull(
        feed.authorName.takeIf { it.isNotBlank() },
        feed.timeLabel.takeIf { it.isNotBlank() },
        feed.replyCount.takeIf { feed.replyCountKnown }?.let { "$it 回复" },
        feed.hotLabel?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.rowHeight)
            .background(background)
            .drawBehind {
                if (selected) {
                    drawRect(color = accent, size = Size(spacing.s2.toPx(), size.height))
                }
            }
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = spacing.s16, end = spacing.s12)
            .semantics { if (selected) this.selected = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        V3Avatar(name = feed.authorName, size = ThreadV3Layout.avatarSmall)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = feed.title,
                style = typography.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                BasicText(
                    text = meta,
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (feed.unread) {
            Box(
                modifier = Modifier
                    .size(ThreadV3Layout.unreadDot)
                    .clip(CircleShape)
                    .background(colors.unread),
            )
        }
    }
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
