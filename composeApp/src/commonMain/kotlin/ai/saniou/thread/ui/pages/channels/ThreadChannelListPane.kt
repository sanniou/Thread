package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelCatalogPhase
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The board's two scopes of the channel list. 推荐 is the source catalog as ranked by the
 * connector; 关注 is the same catalog narrowed to `Channel.isFollowed == true`, which only a
 * source with a follow connector can report. Neither scope invents a channel.
 */
internal enum class ThreadChannelScope(val id: String, val label: String) {
    Recommended("recommended", "推荐"),
    Followed("followed", "关注"),
}

/**
 * Left content column of the workspace: the board's channel list (m30298).
 *
 * Header: 推荐 · 关注 segmented control, the 发帖 `+` (only when the host can really publish
 * to the selected board), and the 版块 button that opens the directory modal. The fixed
 * source switcher is gone from this header; it lives in the modal. Rows use the catalog's
 * real logo/emoji, description and topic/post counts. The catalog itself carries no unread
 * field, but a channel's real unread total *is* derivable from the cached topics' local read
 * markers (`ChannelUnreadRepository`); that aggregate feeds the rail's 版块 badge. This row
 * paints no dot yet, and the board's daily counter has no data source at all, so neither is
 * invented here.
 */
@Composable
internal fun ThreadChannelListPane(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    onOpenDirectory: () -> Unit,
    scope: ThreadChannelScope,
    onScopeChange: (ThreadChannelScope) -> Unit,
    onOpenSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(ThreadChannelsTestTags.ChannelList),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ThreadLayout.toolbarHeight)
                .padding(horizontal = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ChannelScopeMenu(scope = scope, onScopeChange = onScopeChange)
            Spacer(modifier = Modifier.weight(1f))
            LocalChannelComposeAffordance.current?.let { affordance ->
                ThreadIconButton(
                    contentDescription = "发帖",
                    onClick = affordance.onClick,
                    modifier = Modifier.testTag(ThreadChannelsTestTags.ComposeAction),
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText(
                        text = "+",
                        style = ThreadTheme.typography.heading.copy(color = colors.ink),
                    )
                }
            }
            ThreadButton(
                text = "版块",
                onClick = onOpenDirectory,
                modifier = Modifier.testTag(ThreadChannelsTestTags.DirectoryAction),
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                contentDescription = "版块目录",
            )
        }
        // Primary search is the global surface; the catalog filter is a secondary control
        // and only appears when the reader asks for it or a filter is already active.
        var filterOpen by remember(state.selectedSourceId) { mutableStateOf(false) }
        if (onOpenSearch != null) {
            ChannelSearchEntry(
                onOpenSearch = onOpenSearch,
                filterOpen = filterOpen,
                hasFilter = state.filter.isNotBlank(),
                onToggleFilter = { filterOpen = !filterOpen },
                modifier = Modifier.padding(horizontal = spacing.s12, vertical = spacing.s4),
            )
            if (filterOpen || state.filter.isNotBlank()) {
                ThreadField(
                    value = state.filter,
                    onValueChange = { onEvent(ChannelEvent.FilterChanged(it)) },
                    modifier = Modifier.padding(horizontal = spacing.s12, vertical = spacing.s4),
                    type = ThreadFieldType.Search,
                    placeholder = "筛选当前目录",
                    fieldContentDescription = "筛选板块目录",
                    onClear = if (state.filter.isBlank()) {
                        null
                    } else {
                        { onEvent(ChannelEvent.FilterChanged("")) }
                    },
                )
            }
        } else {
            ThreadField(
                value = state.filter,
                onValueChange = { onEvent(ChannelEvent.FilterChanged(it)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s12, vertical = spacing.s4),
                type = ThreadFieldType.Search,
                placeholder = "搜索板块",
                fieldContentDescription = "搜索板块",
                onClear = if (state.filter.isBlank()) {
                    null
                } else {
                    { onEvent(ChannelEvent.FilterChanged("")) }
                },
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isCatalogLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { ThreadSkeletonRow() }
                }

                state.catalogPhase == ChannelCatalogPhase.Error -> ThreadEmpty(
                    title = "板块目录读取失败",
                    message = state.catalogError ?: "来源没有返回目录，原因未知。",
                    kind = ThreadEmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ChannelEvent.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> {
                    val channels = state.visibleGroups
                        .flatMap { group -> group.channels.flattenChannelsWithDepth() }
                        .filter { entry ->
                            scope == ThreadChannelScope.Recommended ||
                                entry.channel.isFollowed == true
                        }
                    if (channels.isEmpty()) {
                        EmptyChannelList(
                            state = state,
                            scope = scope,
                            onEvent = onEvent,
                            onOpenDirectory = onOpenDirectory,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(items = channels, key = { entry -> entry.channel.id }) { entry ->
                                ChannelListRow(
                                    channel = entry.channel,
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
}

@Composable
private fun EmptyChannelList(
    state: ChannelState,
    scope: ThreadChannelScope,
    onEvent: (ChannelEvent) -> Unit,
    onOpenDirectory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        state.hasActiveFilter -> ThreadEmpty(
            title = "没有匹配的板块",
            message = "「${state.filter.trim()}」在当前目录里没有结果。",
            actionLabel = "清除筛选",
            onAction = { onEvent(ChannelEvent.FilterChanged("")) },
            modifier = modifier,
        )

        scope == ThreadChannelScope.Followed &&
            state.selectedSource?.supportsChannelFollow != true -> ThreadEmpty(
            title = "来源不支持加入板块",
            message = "这个来源没有接入关注连接器，所以没有关注列表可读。",
            actionLabel = "浏览板块目录",
            onAction = onOpenDirectory,
            modifier = modifier,
        )

        scope == ThreadChannelScope.Followed -> ThreadEmpty(
            title = "还没有加入任何板块",
            message = "在版块目录里点「加入」，板块就会出现在这里。",
            actionLabel = "打开版块目录",
            onAction = onOpenDirectory,
            modifier = modifier,
        )

        else -> ThreadEmpty(
            title = "没有板块",
            message = "来源返回了空目录。刷新会重新向来源请求一次。",
            actionLabel = "刷新",
            onAction = { onEvent(ChannelEvent.Refresh) },
            modifier = modifier,
        )
    }
}

/**
 * One board row of the m30298 channel list: 40dp artwork, 15sp name, a one-line description
 * and the real counts. Selection is the flat `accentSoft` plate (no card, no shadow).
 */
@Composable
private fun ChannelListRow(
    channel: ChannelItem,
    selected: Boolean,
    onClick: () -> Unit,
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
        label = "thread-channel-list-row-background",
    )
    val stats = threadChannelStats(channel)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.listRowHeight)
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = spacing.s16, vertical = spacing.s8)
            .semantics { if (selected) this.selected = true }
            .testTag(ThreadChannelsTestTags.channelRow(channel.id)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadChannelArtwork(channel = channel, size = ThreadLayout.avatarMedium)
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
        }
        if (stats.isNotBlank()) {
            BasicText(
                text = stats,
                modifier = Modifier.testTag(ThreadChannelsTestTags.channelStats(channel.id)),
                style = typography.label.copy(
                    color = colors.inkMuted,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
