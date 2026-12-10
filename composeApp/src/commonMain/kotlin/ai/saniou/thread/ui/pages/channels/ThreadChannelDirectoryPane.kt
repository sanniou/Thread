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
import ai.saniou.thread.domain.source.RECENT_FORUM_GROUP_ID
import ai.saniou.thread.domain.source.RECENT_FORUM_GROUP_NAME
import ai.saniou.thread.feature.channels.ChannelCatalogPhase
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelGroup
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelSource
import ai.saniou.thread.feature.channels.ChannelState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Directory content of the 版块 modal: the source switcher, 我的关注 / 推荐 filter rows, a
 * banner drawn only from real artwork, a category rail derived from the real catalog groups,
 * and one row per real channel.
 *
 * The 我的关注 / 推荐 rows appear only when the catalog really reports follow state — a source
 * without a follow connector (or one that sent no `isFollowed` at all) has no 关注 list to
 * filter, so it keeps the plain grouped directory instead of an empty tab.
 *
 * The banner is the board's 发现更多板块 panel, and it is drawn only when a channel actually
 * carries `bannerUrl`: a gradient behind a title with no picture would be an invented hero.
 * The category rail is not invented chrome either: it is exactly `ChannelState.groups` (the
 * connector's own `groupName` buckets), plus 全部. 加入 dispatches the real
 * `ToggleChannelFollow` event, which the store forwards to the source's
 * `ChannelFollowConnector`. A source without that connector gets no button at all — the
 * board's promise is not faked for a source that cannot keep it.
 */
@Composable
internal fun ThreadChannelDirectoryContent(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    /** 最近访问 from the source's history payload; empty keeps the section absent. */
    recentChannels: List<ChannelItem> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val groups = remember(state.groups, recentChannels, state.selectedSourceId) {
        val catalog = state.groups.filter { it.channels.isNotEmpty() }
        val knownIds = catalog.flatMap { group -> group.channels }.mapTo(mutableSetOf()) { it.id }
        val recent = recentChannels.filterNot { it.id in knownIds }
        if (recent.isEmpty()) {
            catalog
        } else {
            listOf(
                ChannelGroup(
                    id = RECENT_FORUM_GROUP_ID,
                    name = RECENT_FORUM_GROUP_NAME,
                    channels = recent,
                ),
            ) + catalog
        }
    }
    // Rail selection is presentation state; keyed on the source so a switch cannot carry a
    // category id that belongs to the previous catalog.
    var categoryId by remember(state.selectedSourceId) { mutableStateOf<String?>(null) }
    LaunchedEffect(groups) {
        if (categoryId != null && groups.none { it.id == categoryId }) categoryId = null
    }
    // Follow data is what makes 我的关注 a real tab; without it the rows are omitted entirely.
    // NMB has no follow connector but keeps a real ordered local list, so that list also
    // makes the tab real (and every add/remove/reorder write is reported).
    val followData = remember(groups, state.forums.favoriteChannelIds) {
        state.selectedSource?.supportsLocalFavorite == true ||
            groups.flatMap { group -> group.channels.flattenChannelsWithDepth() }
                .map { entry -> entry.channel.isFollowed }
                .any { it != null }
    }
    var scope by remember(state.selectedSourceId) { mutableStateOf(ThreadChannelScope.Recommended) }
    LaunchedEffect(followData) {
        if (!followData) scope = ThreadChannelScope.Recommended
    }
    val visibleGroups = remember(groups, scope, state.forums.favoriteChannelIds) {
        if (scope == ThreadChannelScope.Followed) {
            groups.mapNotNull { group ->
                val followed = group.channels.filter { state.isChannelFollowed(it.id) == true }
                followed.takeIf { it.isNotEmpty() }?.let { group.copy(channels = it) }
            }
        } else {
            groups
        }
    }
    // The banner names a real board with real artwork: the selected one when it has a banner,
    // else the first in the visible groups. No banner URL anywhere → no banner at all.
    val bannerChannel = remember(visibleGroups, selectedChannelId) {
        val all = visibleGroups.flatMap { group -> group.channels.flattenChannelsWithDepth() }
        all.firstOrNull { it.channel.id == selectedChannelId && !it.channel.bannerUrl.isNullOrBlank() }
            ?.channel
            ?: all.firstOrNull { !it.channel.bannerUrl.isNullOrBlank() }?.channel
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (state.sources.size > 1) {
            SourceSwitcher(
                sources = state.sources,
                selected = state.selectedSource,
                onSelect = { sourceId -> onEvent(ChannelEvent.SelectSource(sourceId)) },
            )
        }
        if (followData) {
            ChannelScopeRows(
                scope = scope,
                onScopeChange = { scope = it },
                followedCount = visibleGroups.sumOf { group -> group.channels.size },
            )
        }
        bannerChannel?.let { channel ->
            DirectoryBanner(channel = channel, onOpen = { onSelectChannel(channel.id) })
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

            state.catalogPhase == ChannelCatalogPhase.Error -> ThreadEmpty(
                title = "板块目录读取失败",
                message = state.catalogError ?: "来源没有返回目录，原因未知。",
                kind = ThreadEmptyKind.Error,
                actionLabel = "重试",
                onAction = { onEvent(ChannelEvent.Retry) },
            )

            visibleGroups.isEmpty() && scope == ThreadChannelScope.Followed -> ThreadEmpty(
                title = "还没有加入任何板块",
                message = "在推荐里点「加入」，板块就会出现在这里。",
                actionLabel = "看看推荐",
                onAction = { scope = ThreadChannelScope.Recommended },
            )

            groups.isEmpty() -> ThreadEmpty(
                title = "没有板块",
                message = "来源返回了空目录。刷新会重新向来源请求一次。",
                actionLabel = "刷新",
                onAction = { onEvent(ChannelEvent.Refresh) },
            )

            else -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = ThreadLayout.listRowHeight * 6),
                horizontalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                CategoryRail(
                    groups = visibleGroups,
                    selectedGroupId = categoryId,
                    onSelectGroup = { id -> categoryId = id },
                    modifier = Modifier.width(ThreadLayout.channelTile * 3),
                )
                DirectoryChannelList(
                    groups = if (categoryId == null) {
                        visibleGroups
                    } else {
                        visibleGroups.filter { it.id == categoryId }
                    },
                    state = state,
                    onEvent = onEvent,
                    selectedChannelId = selectedChannelId,
                    onSelectChannel = onSelectChannel,
                    canReorderFavorites = scope == ThreadChannelScope.Followed &&
                        state.selectedSource?.supportsLocalFavorite == true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Source switching lives here, not in the list column header (board: 版块目录 header). */
@Composable
private fun SourceSwitcher(
    sources: List<ChannelSource>,
    selected: ChannelSource?,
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

@Composable
private fun DirectoryChannelList(
    groups: List<ChannelGroup>,
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
    canReorderFavorites: Boolean = false,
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
                followSupported = state.supportsFollowActions,
                canReorder = canReorderFavorites,
                selected = entry.channel.id == selectedChannelId,
                onClick = { onSelectChannel(entry.channel.id) },
                onToggleFollow = { onEvent(ChannelEvent.ToggleChannelFollow(entry.channel.id)) },
                onMoveUp = { onEvent(ChannelEvent.MoveChannelFavorite(entry.channel.id, up = true)) },
                onMoveDown = { onEvent(ChannelEvent.MoveChannelFavorite(entry.channel.id, up = false)) },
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
    channel: ChannelItem,
    followed: Boolean?,
    pending: Boolean,
    followSupported: Boolean,
    canReorder: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onToggleFollow: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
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
            if (canReorder && followed == true) {
                FavoriteOrderActions(
                    enabled = !pending,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                )
            }
            FollowAction(
                followed = followed == true,
                pending = pending,
                onToggleFollow = onToggleFollow,
            )
        }
    }
}

/** Reorder keys of a local favorite; only composed inside 我的关注 for a local list. */
@Composable
private fun FavoriteOrderActions(
    enabled: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier
            .size(24.dp)
            .clickable(role = Role.Button, enabled = enabled, onClick = onMoveUp)
            .semantics { contentDescription = "上移关注" },
        contentAlignment = Alignment.Center,
    ) {
        BasicText("↑", style = ThreadTheme.typography.meta.copy(color = colors.inkSecondary))
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clickable(role = Role.Button, enabled = enabled, onClick = onMoveDown)
            .semantics { contentDescription = "下移关注" },
        contentAlignment = Alignment.Center,
    ) {
        BasicText("↓", style = ThreadTheme.typography.meta.copy(color = colors.inkSecondary))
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
