package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3ChipVariant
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
import ai.saniou.thread.v2.channels.ChannelCatalogPhaseV2
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelStateV2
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
 * Left column of the Channels workspace: the real channel catalog.
 *
 * Rows come from `ChannelDependenciesV2.observeChannels` through `ChannelStoreV2`; the
 * trailing number is the catalog's own topic count and nothing else. The catalog carries
 * no per-channel unread count and no "updated today" flag, so neither is painted — a
 * fabricated counter is exactly what contract §0.1 forbids.
 */
@Composable
fun V3ChannelDirectoryPane(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadV3Theme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(V3ChannelsTestTags.Directory),
    ) {
        V3Toolbar(
            title = "板块",
            subtitle = state.selectedSource?.name,
            actions = {
                V3IconButton(
                    contentDescription = "刷新板块目录",
                    onClick = { onEvent(ChannelEventV2.Refresh) },
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText(
                        text = "↻",
                        style = ThreadV3Theme.typography.bodyStrong.copy(color = colors.inkSecondary),
                    )
                }
            },
        )
        SourceStrip(
            sources = state.sources,
            selected = state.selectedSource,
            onSelect = { sourceId -> onEvent(ChannelEventV2.SelectSource(sourceId)) },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isCatalogLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { V3SkeletonRow() }
                }

                state.catalogPhase == ChannelCatalogPhaseV2.Error -> V3Empty(
                    title = "板块目录读取失败",
                    message = state.catalogError ?: "来源没有返回目录，原因未知。",
                    kind = V3EmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ChannelEventV2.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.groups.isEmpty() -> V3Empty(
                    title = "没有板块",
                    message = "来源返回了空目录。刷新会重新向来源请求一次。",
                    actionLabel = "刷新",
                    onAction = { onEvent(ChannelEventV2.Refresh) },
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    state.groups.forEach { group ->
                        item(key = "group-${group.id}") {
                            GroupHeader(name = group.name, count = group.channelCount)
                        }
                        items(
                            items = group.channels.flattenWithDepth(),
                            key = { entry -> entry.channel.id },
                        ) { entry ->
                            ChannelRow(
                                channel = entry.channel,
                                depth = entry.depth,
                                selected = entry.channel.id == selectedChannelId,
                                onClick = { onSelectChannel(entry.channel.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceStrip(
    sources: List<ChannelSourceV2>,
    selected: ChannelSourceV2?,
    onSelect: (String) -> Unit,
) {
    val spacing = ThreadV3Theme.spacing
    if (sources.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        if (sources.size == 1) {
            V3Chip(label = selected?.name ?: sources.first().name, variant = V3ChipVariant.Tag)
        } else {
            sources.forEach { source ->
                V3Chip(
                    label = source.name,
                    variant = V3ChipVariant.Filter,
                    selected = source.id == selected?.id,
                    onClick = { onSelect(source.id) },
                )
            }
        }
    }
}

@Composable
private fun GroupHeader(name: String, count: Int) {
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.s16,
                end = spacing.s16,
                top = spacing.s12,
                bottom = spacing.s4,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = name,
            style = ThreadV3Theme.typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = count.toString(),
            style = ThreadV3Theme.typography.label.copy(
                color = colors.inkMuted,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
private fun ChannelRow(
    channel: ChannelItemV2,
    depth: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    V3Row(
        title = channel.title,
        meta = channel.description.takeIf { it.isNotBlank() },
        variant = V3RowVariant.Channel,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(start = spacing.s16 * depth),
        trailing = channel.topicCount?.let { count ->
            {
                BasicText(
                    text = "$count 主题",
                    style = ThreadV3Theme.typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        },
    )
}

private class ChannelEntry(val channel: ChannelItemV2, val depth: Int)

/** Flattens the real sub-channel tree so a nested category still renders one row each. */
private fun List<ChannelItemV2>.flattenWithDepth(depth: Int = 0): List<ChannelEntry> =
    flatMap { channel ->
        listOf(ChannelEntry(channel, depth)) + channel.children.flattenWithDepth(depth + 1)
    }
