package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.channels.ChannelCatalogPhaseV2
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelGroupV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * Directory content of the 版块 modal: the source switcher, a category rail derived from the
 * real catalog groups, and one row per real channel.
 *
 * The category rail is not invented chrome: it is exactly `ChannelStateV2.groups` (the
 * connector's own `groupName` buckets), plus 全部. Follow state is the catalog's own
 * `isFollowed`, and 加入 dispatches the real `ToggleChannelFollow` event, which the store
 * forwards to the source's `ChannelFollowConnector`. A source without that connector gets
 * no button at all — the board's promise is not faked for a source that cannot keep it.
 */
@Composable
internal fun ThreadChannelDirectoryContent(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val groups = remember(state.groups) { state.groups.filter { it.channels.isNotEmpty() } }
    // Rail selection is presentation state; keyed on the source so a switch cannot carry a
    // category id that belongs to the previous catalog.
    var categoryId by remember(state.selectedSourceId) { mutableStateOf<String?>(null) }
    LaunchedEffect(groups) {
        if (categoryId != null && groups.none { it.id == categoryId }) categoryId = null
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (state.sources.size > 1) {
            SourceSwitcher(
                sources = state.sources,
                selected = state.selectedSource,
                onSelect = { sourceId -> onEvent(ChannelEventV2.SelectSource(sourceId)) },
            )
        }
        val notice = state.followError ?: state.bannerMessage
        if (!notice.isNullOrBlank()) {
            BasicText(
                text = notice,
                style = typography.meta.copy(
                    color = if (state.followError != null) colors.danger else colors.inkSecondary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = spacing.s2),
            )
        }
        when {
            state.isCatalogLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                repeat(5) { ThreadSkeletonRow() }
            }

            state.catalogPhase == ChannelCatalogPhaseV2.Error -> ThreadEmpty(
                title = "板块目录读取失败",
                message = state.catalogError ?: "来源没有返回目录，原因未知。",
                kind = ThreadEmptyKind.Error,
                actionLabel = "重试",
                onAction = { onEvent(ChannelEventV2.Retry) },
            )

            groups.isEmpty() -> ThreadEmpty(
                title = "没有板块",
                message = "来源返回了空目录。刷新会重新向来源请求一次。",
                actionLabel = "刷新",
                onAction = { onEvent(ChannelEventV2.Refresh) },
            )

            else -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = ThreadLayout.listRowHeight * 6),
                horizontalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                CategoryRail(
                    groups = groups,
                    selectedGroupId = categoryId,
                    onSelectGroup = { id -> categoryId = id },
                    modifier = Modifier.width(ThreadLayout.channelTile * 3),
                )
                DirectoryChannelList(
                    groups = if (categoryId == null) {
                        groups
                    } else {
                        groups.filter { it.id == categoryId }
                    },
                    state = state,
                    onEvent = onEvent,
                    selectedChannelId = selectedChannelId,
                    onSelectChannel = onSelectChannel,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Source switching lives here, not in the list column header (board: 版块目录 header). */
@Composable
private fun SourceSwitcher(
    sources: List<ChannelSourceV2>,
    selected: ChannelSourceV2?,
    onSelect: (String) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sources.forEach { source ->
            ThreadChip(
                label = source.name,
                variant = ThreadChipVariant.Filter,
                selected = source.id == selected?.id,
                onClick = { onSelect(source.id) },
            )
        }
    }
}

/** Catalog groups as the board's left rail; every label is a real `Channel.groupName`. */
@Composable
private fun CategoryRail(
    groups: List<ChannelGroupV2>,
    selectedGroupId: String?,
    onSelectGroup: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.heightIn(max = ThreadLayout.listRowHeight * 6)) {
        item(key = "all") {
            CategoryItem(
                label = "全部",
                selected = selectedGroupId == null,
                onClick = { onSelectGroup(null) },
            )
        }
        items(items = groups, key = { group -> group.id }) { group ->
            CategoryItem(
                label = group.name,
                selected = group.id == selectedGroupId,
                onClick = { onSelectGroup(group.id) },
            )
        }
    }
}

@Composable
private fun CategoryItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "thread-directory-category-background",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .padding(vertical = spacing.s2)
            .clip(RoundedCornerShape(radii.md))
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = spacing.s12, vertical = spacing.s8)
            .semantics { if (selected) this.selected = true },
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            text = label,
            style = (if (selected) typography.bodyStrong else typography.body).copy(
                color = if (selected) colors.accent else colors.inkSecondary,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DirectoryChannelList(
    groups: List<ChannelGroupV2>,
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember(groups) {
        groups.flatMap { group -> group.channels.flattenChannelsWithDepth() }
    }
    LazyColumn(modifier = modifier.heightIn(max = ThreadLayout.listRowHeight * 6)) {
        items(items = entries, key = { entry -> entry.channel.id }) { entry ->
            DirectoryChannelRow(
                channel = entry.channel,
                followed = state.isChannelFollowed(entry.channel.id),
                pending = state.isFollowPending(entry.channel.id),
                followSupported = state.selectedSource?.supportsChannelFollow == true,
                selected = entry.channel.id == selectedChannelId,
                onClick = { onSelectChannel(entry.channel.id) },
                onToggleFollow = { onEvent(ChannelEventV2.ToggleChannelFollow(entry.channel.id)) },
            )
        }
    }
}

/**
 * One catalog row of the modal: 36dp artwork, name, description and the real topic/post
 * counts under it. The board's “今日” figure does not exist in this catalog, so it is not
 * printed; only `topicCount` / `postCount` reach the stats line.
 */
@Composable
private fun DirectoryChannelRow(
    channel: ChannelItemV2,
    followed: Boolean?,
    pending: Boolean,
    followSupported: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "thread-directory-channel-background",
    )
    val stats = threadChannelStats(channel)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.listRowHeight)
            .clip(RoundedCornerShape(radii.md))
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = spacing.s8, vertical = spacing.s8)
            .semantics { if (selected) this.selected = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadChannelArtwork(channel = channel, size = ThreadLayout.channelTile)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = channel.title,
                style = typography.listTitle.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (channel.description.isNotBlank()) {
                BasicText(
                    text = channel.description,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (stats.isNotBlank()) {
                BasicText(
                    text = stats,
                    style = typography.label.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (followSupported) {
            FollowAction(
                followed = followed == true,
                pending = pending,
                onToggleFollow = onToggleFollow,
            )
        }
    }
}

/**
 * 加入/已加入 both route through the real follow connector. 加入 follows immediately;
 * 已加入 asks for confirmation because the reducer requires it before unfollowing, and the
 * confirm dialog lives beside the modal (see [ThreadChannelFollowConfirmDialog]).
 */
@Composable
private fun FollowAction(followed: Boolean, pending: Boolean, onToggleFollow: () -> Unit) {
    ThreadButton(
        text = if (followed) "已加入" else "加入",
        onClick = onToggleFollow,
        variant = if (followed) ThreadButtonVariant.Ghost else ThreadButtonVariant.Secondary,
        size = ThreadButtonSize.Small,
        loading = pending,
        enabled = !pending,
        contentDescription = if (followed) "取消加入该板块" else "加入该板块",
    )
}
