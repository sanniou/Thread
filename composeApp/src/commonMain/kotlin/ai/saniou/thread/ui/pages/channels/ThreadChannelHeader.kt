package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelForumEvent
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelSignPhase
import ai.saniou.thread.feature.channels.ChannelState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * 发帖 offered by the workspace for the selected board.
 *
 * The header is rendered by the topic-list pane; the workspace installing an ambient
 * affordance keeps one header implementation instead of a second, drifting copy of the
 * channel band. `null` means "this host or this board cannot be posted to", and the action
 * is then absent rather than disabled.
 */
internal class ChannelComposeAffordance(val onClick: () -> Unit)

/** Ambient side of [ChannelComposeAffordance]; see the type for why it is ambient. */
internal val LocalChannelComposeAffordance =
    compositionLocalOf<ChannelComposeAffordance?> { null }

/**
 * Middle-pane channel header, following the board's grammar: one identity row and one
 * overflow.
 *
 * The row carries the board's real artwork, its name and its real counts, then exactly the
 * three primary actions — 关注 / 发帖 / 搜索. Everything else (刷新, 版块目录, 板块详情, 吧规,
 * 吧务名单, 订阅级别, 签到, 一键签到, 自动签到) lives in the single `⋯` menu, so the band no
 * longer stacks chips above the list. Every one of those actions stays reachable, and each
 * entry is gated on the connector the catalog really registered.
 *
 * Numbers are real catalog fields (`topicCount` / `postCount`, or the loaded topic total when
 * the catalog omitted a count). There is no invented cover, gradient or daily counter.
 */
@Composable
internal fun ChannelHeader(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    onBack: (() -> Unit)?,
    onOpenDirectory: (() -> Unit)? = null,
    /** Reveals/focuses the in-forum search field; only offered where the source really has it. */
    onOpenSearch: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val channel = state.selectedChannel
    val source = state.selectedSource

    if (channel == null) {
        ThreadPaneHeader(
            title = "主题",
            onBack = onBack,
            backContentDescription = "返回频道列表",
            actions = {
                SearchAction(state, onOpenSearch)
                DirectoryAction(onOpenDirectory)
                RefreshTopicsAction(onEvent)
            },
        )
        return
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ThreadLayout.channelHeaderHeight)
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
                        .height(ThreadLayout.toolbarHeight)
                        .padding(
                            start = if (onBack == null) spacing.s16 else spacing.s4,
                            end = spacing.s8,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    if (onBack != null) {
                        ThreadIconButton(
                            contentDescription = "返回频道列表",
                            onClick = onBack,
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Medium,
                        ) {
                            BasicText(
                                text = "←",
                                style = typography.heading.copy(color = colors.ink),
                            )
                        }
                    }
                    // Identity: the board's own artwork, then its name. The counts sit on the
                    // line below, so the row stays one line at every window width.
                    ChannelArtworkTile(channel = channel)
                    BasicText(
                        text = channel.title,
                        style = typography.title.copy(color = colors.ink),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // Primary actions, in the board's order: 关注, 发帖, 搜索.
                    ChannelFollowAction(state = state, channelId = channel.id, onEvent = onEvent)
                    LocalChannelComposeAffordance.current?.let { affordance ->
                        ThreadButton(
                            text = "发帖",
                            onClick = affordance.onClick,
                            modifier = Modifier.testTag(ThreadChannelsTestTags.ComposeAction),
                            variant = ThreadButtonVariant.Primary,
                            size = ThreadButtonSize.Small,
                        )
                    }
                    SearchAction(state, onOpenSearch)
                    // One overflow for every secondary action; no chip row above the list.
                    BoardOverflowAction(
                        state = state,
                        channel = channel,
                        onEvent = onEvent,
                        onOpenDirectory = onOpenDirectory,
                    )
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
                        topics?.let { "${threadCompactCount(it)} 主题" },
                        channel.postCount?.let { "${threadCompactCount(it)} 回复" },
                        // Sign state is a real payload fact; it is a label here, not a chip.
                        state.forums.signStreakDays
                            ?.takeIf { state.forums.signedIn == true }
                            ?.let { "已签 $it 天" },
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
                ThreadRemoteImage(
                    url = channel.bannerUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .height(ThreadLayout.channelHeaderHeight)
                        .width(ThreadLayout.channelBannerWidth)
                        .testTag(ThreadChannelsTestTags.ChannelBanner),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        // The list's own ordering axes stay with the list: they change what the rows are, not
        // what the board is. A source that declares no ordering renders nothing.
        if (source?.supportsChannelSort == true) {
            SortRow(
                sort = state.forums.sort,
                classifies = state.forums.classifies,
                classifyId = state.forums.classifyId,
                onSelectSort = { sort -> onEvent(ChannelForumEvent.SetSort(sort)) },
                onSelectClassify = { id -> onEvent(ChannelForumEvent.SetClassify(id)) },
            )
        }
    }
}

/** 36dp board artwork: the catalog logo when it has one, else its emoji/initial tile. */
@Composable
private fun ChannelArtworkTile(channel: ChannelItem) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val shape = RoundedCornerShape(ThreadTheme.radius.sm)
    val tileColor = threadChannelColor(channel.color) ?: colors.surfaceSunken
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(ThreadLayout.channelTile)
            .clip(shape)
            .background(tileColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !channel.logoUrl.isNullOrBlank() -> ThreadRemoteImage(
                url = channel.logoUrl,
                contentDescription = null,
                modifier = Modifier.size(ThreadLayout.channelTile),
                contentScale = ContentScale.Crop,
            )

            !channel.emoji.isNullOrBlank() -> BasicText(
                text = channel.emoji,
                style = typography.title.copy(
                    color = colors.ink,
                    lineHeight = typography.title.fontSize,
                ),
                maxLines = 1,
            )

            else -> BasicText(
                text = channel.title.take(1),
                style = typography.heading.copy(color = colors.onAccentSoft),
                maxLines = 1,
            )
        }
    }
}

/**
 * 关注 / 取消关注 as the header's first primary action.
 *
 * Absent — not disabled, not a badge — for a source that registered no follow connector, so a
 * board on a site with no follow endpoint never shows a dead 关注. When the catalog did not
 * report a state (`isChannelFollowed` is null until the detail payload says) the label is
 * 「关注」, the same reading `ChannelFollowButton` uses: the follow call itself is the source of
 * truth for the new state.
 */
@Composable
private fun ChannelFollowAction(
    state: ChannelState,
    channelId: String,
    onEvent: (ChannelEvent) -> Unit,
) {
    if (state.selectedSource?.supportsChannelFollow != true) return
    val followed = state.isChannelFollowed(channelId) == true
    val pending = state.isFollowPending(channelId)
    ThreadButton(
        onClick = { onEvent(ChannelEvent.ToggleChannelFollow(channelId)) },
        text = if (followed) "已关注" else "关注",
        variant = if (followed) ThreadButtonVariant.Secondary else ThreadButtonVariant.Primary,
        size = ThreadButtonSize.Small,
        loading = pending,
        enabled = !pending,
        contentDescription = if (followed) "取消关注该板块" else "关注该板块",
        modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelFollow),
    )
}

/**
 * The single `⋯` menu of the band.
 *
 * One entry per action the connectors really registered: the directory modal, a topic refresh,
 * the forum detail / 吧规 / 吧务名单 / 订阅级别 sheets, and the sign family (签到, 一键签到,
 * 自动签到). A source that registered none of them renders no anchor at all, so the band never
 * shows an empty menu.
 */
@Composable
private fun BoardOverflowAction(
    state: ChannelState,
    channel: ChannelItem,
    onEvent: (ChannelEvent) -> Unit,
    onOpenDirectory: (() -> Unit)?,
) {
    val source = state.selectedSource ?: return
    var expanded by remember(channel.id) { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    val signed = state.forums.signedIn == true
    val items = buildList {
        if (onOpenDirectory != null) {
            add(
                ThreadPopoverEntry.Item(
                    label = "版块目录",
                    onClick = {
                        expanded = false
                        onOpenDirectory()
                    },
                ),
            )
        }
        add(
            ThreadPopoverEntry.Item(
                label = "刷新主题",
                onClick = {
                    expanded = false
                    onEvent(ChannelEvent.RefreshTopics)
                },
            ),
        )
        if (source.supportsForumDetail) {
            add(
                ThreadPopoverEntry.Item(
                    label = "板块详情",
                    onClick = {
                        expanded = false
                        onEvent(ChannelEvent.OpenChannelDetail(channel.id))
                    },
                ),
            )
        }
        if (source.supportsForumRules) {
            add(
                ThreadPopoverEntry.Item(
                    label = "吧规",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenRules)
                    },
                ),
            )
        }
        if (source.supportsChannelRoster) {
            add(
                ThreadPopoverEntry.Item(
                    label = "吧务名单",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenRoster)
                    },
                ),
            )
        }
        if (source.supportsChannelNotifyLevel) {
            add(
                ThreadPopoverEntry.Item(
                    label = "订阅级别",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenNotifyLevel)
                    },
                ),
            )
        }
        if (source.supportsChannelSign) {
            add(ThreadPopoverEntry.Divider)
            add(
                ThreadPopoverEntry.Item(
                    label = when {
                        state.forums.signPhase == ChannelSignPhase.Signing -> "签到中…"
                        signed -> state.forums.signStreakDays?.let { "已签 $it 天" } ?: "已签到"
                        else -> "签到"
                    },
                    enabled = !signed && state.forums.signPhase != ChannelSignPhase.Signing,
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.SignChannel)
                    },
                ),
            )
            add(
                ThreadPopoverEntry.Item(
                    label = "一键签到",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.OpenBatchSign)
                    },
                ),
            )
            add(
                ThreadPopoverEntry.Item(
                    label = if (state.forums.autoSignEnabled) "关闭自动签到" else "开启自动签到",
                    onClick = {
                        expanded = false
                        onEvent(ChannelForumEvent.ToggleAutoSign)
                    },
                ),
            )
        }
    }
    ThreadPopoverMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        items = items,
        anchor = {
            ThreadIconButton(
                contentDescription = "更多板块操作",
                onClick = { expanded = true },
                modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelMore),
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                BasicText(
                    text = "⋯",
                    style = ThreadTheme.typography.title.copy(color = colors.inkMuted),
                )
            }
        },
    )
}

@Composable
private fun SearchAction(state: ChannelState, onOpenSearch: (() -> Unit)?) {
    if (onOpenSearch == null || !state.supportsSearch || state.selectedChannel == null) return
    val colors = ThreadTheme.colors
    ThreadIconButton(
        contentDescription = "吧内搜索",
        onClick = onOpenSearch,
        modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelSearch),
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Search, tint = colors.inkMuted)
    }
}

@Composable
private fun DirectoryAction(onOpenDirectory: (() -> Unit)?) {
    if (onOpenDirectory == null) return
    ThreadIconButton(
        contentDescription = "版块目录",
        onClick = onOpenDirectory,
        modifier = Modifier.testTag(ThreadChannelsTestTags.ReaderDirectory),
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Channels)
    }
}

@Composable
private fun RefreshTopicsAction(onEvent: (ChannelEvent) -> Unit) {
    val colors = ThreadTheme.colors
    ThreadIconButton(
        contentDescription = "刷新主题列表",
        onClick = { onEvent(ChannelEvent.RefreshTopics) },
        variant = ThreadIconButtonVariant.Plain,
        size = ThreadIconButtonSize.Small,
    ) {
        ThreadIcon(name = ThreadIconName.Refresh, tint = colors.inkMuted)
    }
}

/**
 * The list's own ordering row: the source's orderings as underline tabs, and — when the
 * forum's first page reported essence buckets — exactly one 精华 selector.
 *
 * The buckets used to be a chip per bucket plus an 全部 chip: with six 精品 categories that
 * was a second, wrapping chip row above the first topic. One chip that opens the bucket list
 * keeps every filter reachable and the band at two lines. A source that declares no ordering
 * renders nothing at all; the row is not decoration.
 */
@Composable
private fun SortRow(
    sort: ChannelTopicSort,
    classifies: List<ChannelClassify>,
    classifyId: String?,
    onSelectSort: (ChannelTopicSort) -> Unit,
    onSelectClassify: (String?) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    var classifyMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadTabs(
            items = ChannelTopicSort.entries.map { option ->
                ThreadTabItem(id = option.name, label = option.label)
            },
            selectedId = sort.name,
            onSelect = { id ->
                ChannelTopicSort.entries.firstOrNull { it.name == id }?.let(onSelectSort)
            },
            modifier = Modifier.weight(1f),
            stretch = false,
        )
        if (classifies.isNotEmpty()) {
            val selected = classifies.firstOrNull { it.id == classifyId }
            ThreadPopoverMenu(
                expanded = classifyMenuOpen,
                onDismissRequest = { classifyMenuOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntry.Item(
                            label = (if (classifyId == null) "✓ " else "   ") + "全部",
                            onClick = {
                                classifyMenuOpen = false
                                onSelectClassify(null)
                            },
                        ),
                    )
                    classifies.forEach { classify ->
                        add(
                            ThreadPopoverEntry.Item(
                                label = (if (classify.id == classifyId) "✓ " else "   ") +
                                    classify.name,
                                onClick = {
                                    classifyMenuOpen = false
                                    onSelectClassify(classify.id)
                                },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadChip(
                        label = (selected?.name ?: "全部") + " ▾",
                        variant = ThreadChipVariant.Filter,
                        selected = selected != null,
                        onClick = { classifyMenuOpen = true },
                        modifier = Modifier.testTag(ThreadChannelsTestTags.ChannelClassify),
                    )
                },
            )
        }
    }
}
