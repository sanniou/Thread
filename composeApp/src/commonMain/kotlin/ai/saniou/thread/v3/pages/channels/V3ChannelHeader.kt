package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3ChipVariant
import ai.saniou.coreui.v3.primitives.V3Icon
import ai.saniou.coreui.v3.primitives.V3IconName
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3PaneHeader
import ai.saniou.coreui.v3.primitives.V3TabItem
import ai.saniou.coreui.v3.primitives.V3Tabs
import ai.saniou.coreui.v3.primitives.V3RemoteImage
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelForumEventV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * Middle-pane channel header of the m28171 board: a 12dp `accentSoft` panel that opens the
 * topic list. Its first band is exactly [ThreadV3Layout.toolbarHeight] tall, so the channel
 * name sits on the same line as the directory and reader pane headers; the counts and the
 * description follow underneath.
 *
 * Every number is a real catalog field (`topicCount` / `postCount`, or the loaded topic
 * total when the catalog omitted a count). There is no invented cover, gradient or daily
 * counter. The sort row is rendered only for a connector that honours a topic order.
 */
@Composable
internal fun ChannelHeader(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val radii = ThreadV3Theme.radius
    val channel = state.selectedChannel
    val source = state.selectedSource

    if (channel == null) {
        V3PaneHeader(
            title = "主题",
            onBack = onBack,
            backContentDescription = "返回板块目录",
            actions = { RefreshTopicsAction(onEvent) },
        )
        return
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ThreadV3Layout.channelHeaderHeight)
                .clip(
                    RoundedCornerShape(
                        bottomStart = radii.panel,
                        bottomEnd = radii.panel,
                    ),
                )
                .background(colors.accentSoft),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ThreadV3Layout.toolbarHeight)
                        .padding(
                            start = if (onBack == null) spacing.s16 else spacing.s4,
                            end = spacing.s8,
                        ),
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
                    BasicText(
                        text = channel.title,
                        style = typography.title.copy(color = colors.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (source != null && source.name.isNotBlank()) {
                        V3Chip(label = source.name, variant = V3ChipVariant.Tag)
                    }
                    RefreshTopicsAction(onEvent)
                }
                Column(
                    modifier = Modifier.padding(
                        start = spacing.s16,
                        end = spacing.s16,
                        bottom = spacing.s12,
                    ),
                ) {
                    val topics = channel.topicCount ?: state.totalItems
                    val meta = listOfNotNull(
                        topics?.let { "$it 主题" },
                        channel.postCount?.let { "$it 回复" },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        BasicText(
                            text = meta,
                            style = typography.meta.copy(
                                color = colors.inkSecondary,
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = spacing.s2),
                        )
                    }
                }
            }
            // Real banner from the catalog; a blank URL keeps the flat `accentSoft` band.
            if (!channel.bannerUrl.isNullOrBlank()) {
                V3RemoteImage(
                    url = channel.bannerUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ThreadV3Layout.channelBannerWidth)
                        .testTag(V3ChannelsTestTags.ChannelBanner),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        if (source?.supportsChannelSort == true) {
            SortRow(
                sort = state.forums.sort,
                classifies = state.forums.classifies,
                classifyId = state.forums.classifyId,
                onSelectSort = { sort -> onEvent(ChannelForumEventV2.SetSort(sort)) },
                onSelectClassify = { id -> onEvent(ChannelForumEventV2.SetClassify(id)) },
            )
        }
    }
}

@Composable
private fun RefreshTopicsAction(onEvent: (ChannelEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    V3IconButton(
        contentDescription = "刷新主题列表",
        onClick = { onEvent(ChannelEventV2.RefreshTopics) },
        variant = V3IconButtonVariant.Plain,
        size = V3IconButtonSize.Small,
    ) {
        V3Icon(name = V3IconName.Refresh)
    }
}

/**
 * The board's channel tab row: the source's own orderings as underline tabs, plus the
 * classify buckets the source's first page actually reported (精华/分类). A source that
 * declares no ordering and reports no classify renders nothing — the row is not decoration.
 */
@Composable
private fun SortRow(
    sort: ChannelTopicSort,
    classifies: List<ChannelClassify>,
    classifyId: String?,
    onSelectSort: (ChannelTopicSort) -> Unit,
    onSelectClassify: (String?) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        V3Tabs(
            items = ChannelTopicSort.entries.map { option ->
                V3TabItem(id = option.name, label = option.label)
            },
            selectedId = sort.name,
            onSelect = { id ->
                ChannelTopicSort.entries.firstOrNull { it.name == id }?.let(onSelectSort)
            },
            modifier = Modifier.padding(horizontal = spacing.s16),
            stretch = false,
        )
        if (classifies.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s16, vertical = spacing.s8),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                V3Chip(
                    label = "全部",
                    variant = V3ChipVariant.Filter,
                    selected = classifyId == null,
                    onClick = { onSelectClassify(null) },
                )
                classifies.forEach { classify ->
                    V3Chip(
                        label = classify.name,
                        variant = V3ChipVariant.Filter,
                        selected = classify.id == classifyId,
                        onClick = { onSelectClassify(classify.id) },
                    )
                }
            }
        } else {
            BasicText(
                text = "",
                style = typography.label.copy(color = colors.inkMuted),
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
    }
}
