package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val CHANNEL_PAGE_TAG = "feature-thread-channels-page"
private const val CHANNEL_CATALOG_TAG = "thread-channel-catalog"
private const val CHANNEL_TOPICS_TAG = "thread-channel-topics"
private const val CHANNEL_DETAIL_SHEET_TAG = "thread-channel-detail-sheet"

/**
 * T2 / Channels. A source-scoped channel browser with a topic list.
 *
 * The page never renders a page title: the shell's 56dp list header already says
 * "板块" and owns the source chip. This page starts below it with a filter/refresh
 * toolbar, then the grouped channel catalog and, on wide layouts, the selected
 * channel's topics beside it. Phone keeps a page-local stack (catalog → topics) with
 * an explicit back row, because the shell's back stack only knows reading routes.
 *
 * The page is stateless: [state] comes from [ChannelStore] and every interaction is
 * a [ChannelEvent].
 */
@Composable
fun ChannelPage(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Shell back, used when this page is a reading-pane route rather than a destination. */
    onBack: (() -> Unit)? = null,
    /**
     * Show only the selected board's topics, without the catalog.
     *
     * True when the page is a reading-pane route: the list pane beside it already shows
     * the channel catalog, and rendering it twice would be two identical columns with
     * two independent selections.
     */
    topicsOnly: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    val showTopicsOnly = topicsOnly ||
        (window.isPhone && state.mobileShowsTopics && state.selectedChannel != null)
    val pageFocus = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTracker()
    LaunchedEffect(Unit) { runCatching { pageFocus.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .focusRequester(pageFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (textInputFocus.isFocused) return@onPreviewKeyEvent false
                if (state.selectedChannelId == null || state.topics.isEmpty()) {
                    return@onPreviewKeyEvent false
                }
                val command = event.isCtrlPressed || event.isMetaPressed
                when (event.key) {
                    Key.J, Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ChannelEvent.FocusTopicNext)
                        true
                    }

                    Key.K, Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ChannelEvent.FocusTopicPrevious)
                        true
                    }

                    Key.MoveHome -> {
                        onEvent(ChannelEvent.FocusTopicFirst)
                        true
                    }

                    Key.MoveEnd -> {
                        onEvent(ChannelEvent.FocusTopicLast)
                        true
                    }

                    Key.Enter, Key.NumPadEnter, Key.O -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ChannelEvent.OpenFocusedTopic)
                        true
                    }

                    else -> false
                }
            }
            .testTag(CHANNEL_PAGE_TAG),
    ) {
        if (showTopicsOnly) {
            Column(Modifier.fillMaxSize()) {
                ChannelTopicsHeader(
                    state = state,
                    onEvent = onEvent,
                    showBack = !topicsOnly && onBack == null,
                    onBack = onBack,
                )
                ChannelBanner(state = state, onEvent = onEvent)
                ChannelTopicsBody(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ChannelToolbar(state = state, onEvent = onEvent)
                ChannelBanner(state = state, onEvent = onEvent)
                val split = !window.isPhone && state.selectedChannel != null
                ChannelCatalogBody(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(if (split) 0.45f else 1f),
                )
                if (split) {
                    ThreadDivider()
                    ChannelTopicsHeader(state = state, onEvent = onEvent, showBack = false)
                    ChannelTopicsBody(
                        state = state,
                        onEvent = onEvent,
                        modifier = Modifier.weight(0.55f),
                    )
                }
            }
        }
        if (state.isDetailOpen) {
            ChannelDetailSheet(state = state, onEvent = onEvent)
        }
        if (state.followConfirmChannelId != null) {
            ChannelUnfollowConfirmSheet(state = state, onEvent = onEvent)
        }
        if (state.isTopicHubPickerOpen) {
            ChannelTopicHubSheet(state = state, onEvent = onEvent)
        }
        if (state.forums.isRulesOpen) {
            ChannelRulesSheet(state = state, onEvent = onEvent)
        }
        if (state.forums.isRosterOpen) {
            ChannelRosterSheet(state = state, onEvent = onEvent)
        }
        if (state.forums.isNotifyOpen) {
            ChannelNotifySheet(state = state, onEvent = onEvent)
        }
        if (state.forums.isBatchSignOpen) {
            ChannelBatchSignSheet(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ChannelToolbar(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSearchField(
            value = state.filter,
            onValueChange = { onEvent(ChannelEvent.FilterChanged(it)) },
            placeholder = "筛选板块",
            modifier = Modifier.weight(1f),
            clearContentDescription = "清除板块筛选",
        )
        if (state.filter.isNotBlank()) {
            Text(
                text = "${state.visibleGroups.sumOf { it.channelCount }} 个",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        ChannelTopicHubAction(state = state, onEvent = onEvent)
        ChannelDetailAction(state = state, onEvent = onEvent)
        ThreadIconButton(
            contentDescription = "刷新板块",
            onClick = { onEvent(ChannelEvent.Refresh) },
            loading = state.catalogPhase == ChannelCatalogPhase.Refreshing,
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("↻", style = typography.sectionTitle)
        }
    }
}

@Composable
private fun ChannelCatalogBody(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().testTag(CHANNEL_CATALOG_TAG)) {
        when {
            state.isCatalogLoading -> ChannelCatalogSkeleton()
            state.visibleGroups.isEmpty() && state.catalogPhase == ChannelCatalogPhase.Error ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                ) {
                    ThreadErrorState(
                        title = "加载板块失败",
                        message = state.catalogError,
                        onRetry = { onEvent(ChannelEvent.Retry) },
                    )
                }

            state.visibleGroups.isEmpty() -> ChannelCatalogEmpty(state, onEvent)
            else -> ChannelCatalogList(state, onEvent)
        }
    }
}

@Composable
private fun ChannelCatalogList(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        val pinned = state.forums.pinnedChannelIds
        state.visibleGroups.forEach { group ->
            val expanded = state.hasActiveFilter || group.id in state.expandedGroupIds
            item(key = "group:${group.id}", contentType = "channel-group") {
                ThreadSectionHeader(
                    title = group.name,
                    count = "${group.channelCount} 个板块",
                    action = if (state.hasActiveFilter) {
                        null
                    } else {
                        {
                            ThreadIconButton(
                                contentDescription = if (expanded) {
                                    "收起分组 ${group.name}"
                                } else {
                                    "展开分组 ${group.name}"
                                },
                                onClick = { onEvent(ChannelEvent.ToggleGroup(group.id)) },
                                size = ThreadIconButtonSize.Compact,
                            ) {
                                Text(
                                    text = if (expanded) "▾" else "▸",
                                    style = ThreadTheme.typography.label,
                                )
                            }
                        }
                    },
                )
            }
            if (expanded) {
                channelRows(
                    channels = group.channels.pinnedFirst(pinned),
                    depth = 0,
                    state = state,
                    onEvent = onEvent,
                )
            }
        }
    }
}

private fun LazyListScope.channelRows(
    channels: List<ChannelItem>,
    depth: Int,
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    channels.pinnedFirst(state.forums.pinnedChannelIds).forEach { channel ->
        item(key = "channel:${channel.id}", contentType = "channel") {
            ChannelRow(channel = channel, depth = depth, state = state, onEvent = onEvent)
        }
        val expanded = state.hasActiveFilter || channel.id in state.expandedChannelIds
        if (channel.hasChildren && expanded) {
            channelRows(
                channels = channel.children,
                depth = depth + 1,
                state = state,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ChannelRow(
    channel: ChannelItem,
    depth: Int,
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val expanded = channel.id in state.expandedChannelIds

    ThreadListRow(
        title = channel.title,
        meta = channelMeta(channel),
        onClick = { onEvent(ChannelEvent.SelectChannel(channel.id)) },
        modifier = Modifier.testTag("channel-row-${channel.id}").then(
            if (depth > 0) {
                Modifier.padding(start = spacing.s4 * depth)
            } else {
                Modifier
            },
        ),
        selected = channel.id == state.selectedChannelId,
        contextMenuItems = buildList {
            add(
                ThreadPopoverEntry.Item(
                    label = "打开",
                    onClick = { onEvent(ChannelEvent.SelectChannel(channel.id)) },
                ),
            )
            if (channel.hasChildren && !state.hasActiveFilter) {
                add(
                    ThreadPopoverEntry.Item(
                        label = if (expanded) "收起子板块" else "展开子板块",
                        onClick = { onEvent(ChannelEvent.ToggleChannelChildren(channel.id)) },
                    ),
                )
            }
            add(
                ThreadPopoverEntry.Item(
                    label = "板块详情",
                    onClick = { onEvent(ChannelEvent.OpenChannelDetail(channel.id)) },
                ),
            )
            add(
                ThreadPopoverEntry.Item(
                    label = if (state.forums.isPinned(channel.id)) "取消置顶" else "置顶板块",
                    onClick = { onEvent(ChannelForumEvent.TogglePin(channel.id)) },
                ),
            )
            if (state.selectedSource?.supportsChannelFollow == true) {
                add(ThreadPopoverEntry.Divider)
                add(
                    ThreadPopoverEntry.Item(
                        label = if (state.isChannelFollowed(channel.id) == true) "取消关注" else "关注",
                        enabled = !state.isFollowPending(channel.id),
                        onClick = { onEvent(ChannelEvent.ToggleChannelFollow(channel.id)) },
                    ),
                )
            }
        },
        minHeight = if (ThreadTheme.window.isPhone) 56.dp else 52.dp,
        badges = {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = state.selectedSource?.accent,
            )
            if (channel.isTimeline) {
                ThreadBadge(text = "时间线", tone = ThreadBadgeTone.Neutral)
            }
            if (state.forums.isPinned(channel.id)) {
                ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Neutral)
            }
        },
        trailing = {
            when {
                channel.hasChildren && !state.hasActiveFilter -> ThreadIconButton(
                    contentDescription = if (expanded) {
                        "收起 ${channel.title} 的子板块"
                    } else {
                        "展开 ${channel.title} 的子板块"
                    },
                    onClick = { onEvent(ChannelEvent.ToggleChannelChildren(channel.id)) },
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Text(
                        text = if (expanded) "▾" else "▸",
                        style = typography.label,
                        color = colors.inkMuted,
                    )
                }

                channel.topicCount != null -> Text(
                    text = "${compactCountLabel(channel.topicCount)} 主题",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )

                else -> Text(
                    text = channel.groupName,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        contentDescription = "板块：${channel.title}",
    )
}

@Composable
private fun ChannelCatalogSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(6) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun ChannelCatalogEmpty(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val reason = state.catalogEmptyReason() ?: ThreadEmptyReason.NoContent
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = reason,
            title = when (reason) {
                ThreadEmptyReason.FilteredEmpty -> "没有匹配的板块"
                ThreadEmptyReason.Error -> "加载板块失败"
                else -> "还没有板块"
            },
            body = when {
                reason == ThreadEmptyReason.FilteredEmpty ->
                    "换一个关键词，或清除筛选后查看全部板块。"

                state.selectedSourceId == null ->
                    "先在左侧选择一个来源。"

                else -> "这个来源没有缓存板块；刷新后会从来源拉取板块目录。"
            },
            primaryAction = {
                if (reason == ThreadEmptyReason.FilteredEmpty) {
                    ThreadButton(
                        onClick = { onEvent(ChannelEvent.FilterChanged("")) },
                        text = "清除筛选",
                        size = ThreadButtonSize.Compact,
                    )
                } else {
                    ThreadButton(
                        onClick = { onEvent(ChannelEvent.Refresh) },
                        text = "刷新",
                        size = ThreadButtonSize.Compact,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ChannelTopicsHeader(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    showBack: Boolean,
    /** Shell back for a route-hosted page; takes precedence over the local stack back. */
    onBack: (() -> Unit)? = null,
) {
    val channel = state.selectedChannel ?: return
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (showBack) {
            ThreadIconButton(
                contentDescription = if (onBack != null) "返回" else "返回板块列表",
                onClick = {
                    if (onBack != null) onBack() else onEvent(ChannelEvent.ShowChannelList)
                },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = channel.title,
                    style = typography.sectionTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (channel.isTimeline) {
                    ThreadBadge(text = "时间线", tone = ThreadBadgeTone.Neutral)
                }
            }
            Text(
                text = channelMeta(channel),
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Phone topics view hides the catalog toolbar, so its header owns the
        // same action there; desktop keeps the single toolbar button.
        if (showBack) {
            ChannelDetailAction(state = state, onEvent = onEvent)
        }
        ChannelTopicHubAction(state = state, onEvent = onEvent)
        // 分享: only a board the source really addresses has a canonical URL; a source
        // that cannot name one keeps the entry off the header instead of a dead button.
        if (state.shareUrlFor(channel) != null) {
            ThreadIconButton(
                contentDescription = "分享板块",
                onClick = { onEvent(ChannelEvent.ShareChannel(channel.id)) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("⤴", style = typography.sectionTitle)
            }
        }
        ThreadIconButton(
            contentDescription = "刷新主题",
            onClick = { onEvent(ChannelEvent.RefreshTopics) },
            loading = state.topicsPhase == ChannelTopicsPhase.Refreshing ||
                state.topicsPhase == ChannelTopicsPhase.Loading,
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("↻", style = typography.sectionTitle)
        }
    }
    ChannelForumFilterRow(state = state, onEvent = onEvent)
    if (state.supportsSearch) {
        ChannelSearchBar(state = state, onEvent = onEvent)
    }
}

@Composable
private fun ChannelTopicsBody(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.selectedChannelId == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "选择一个板块",
                body = "从板块列表选择一个板块，这里会显示它的主题。",
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    if (state.isSearching) {
        ChannelSearchPane(state = state, onEvent = onEvent, modifier = modifier)
        return
    }

    Box(modifier.fillMaxWidth().testTag(CHANNEL_TOPICS_TAG)) {
        when {
            state.isTopicsLoading -> ChannelTopicSkeleton()
            state.topicsError != null && state.topics.isEmpty() -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            ) {
                ThreadErrorState(
                    title = "加载主题失败",
                    message = state.topicsError,
                    onRetry = { onEvent(ChannelEvent.Retry) },
                )
            }

            state.topics.isEmpty() -> ChannelTopicsEmpty(state, onEvent)
            else -> ChannelTopicList(state, onEvent)
        }
    }
}

@Composable
internal fun ChannelTopicList(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    rows: List<ChannelTopic> = state.topics,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(rows, key = { it.id }, contentType = { "channel-topic" }) { topic ->
            ChannelTopicRow(
                topic = topic,
                state = state,
                onClick = { onEvent(ChannelEvent.OpenTopic(topic.topicId)) },
            )
        }
        item(key = "channel-topics-footer", contentType = "footer") {
            ChannelTopicsFooter(state, onEvent)
        }
    }
}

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

@Composable
private fun ChannelTopicsFooter(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.isSearching) {
            ChannelSearchFooter(state = state, onEvent = onEvent)
            return@Row
        }
        when {
            state.loadMoreError != null -> {
                Text(
                    text = state.loadMoreError,
                    style = typography.meta,
                    color = colors.danger,
                    maxLines = 1,
                )
                Spacer(Modifier.width(spacing.s3))
                ThreadButton(
                    onClick = { onEvent(ChannelEvent.LoadMore) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.topicsPhase == ChannelTopicsPhase.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(ChannelEvent.LoadMore) },
                text = "加载更多",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            state.topics.isNotEmpty() -> Text(
                text = "没有更多主题了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun ChannelTopicSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(4) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun ChannelTopicsEmpty(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val reason = state.topicsEmptyReason() ?: ThreadEmptyReason.NoContent
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = reason,
            title = when (reason) {
                ThreadEmptyReason.Error -> "加载主题失败"
                else -> "此板块暂无主题"
            },
            body = when (reason) {
                ThreadEmptyReason.Error -> state.topicsError ?: reason.defaultBody
                else -> "刷新后再试，或换一个板块。"
            },
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(ChannelEvent.RefreshTopics) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Pinned channels first, stable inside each part; children follow the same rule. */
internal fun List<ChannelItem>.pinnedFirst(pinned: Set<String>): List<ChannelItem> =
    if (pinned.isEmpty()) this
    else sortedWith(compareByDescending<ChannelItem> { it.id in pinned })

private fun channelMeta(channel: ChannelItem): String {
    val description = channel.description.replace('\n', ' ').trim()
    if (description.isNotBlank()) return description.take(72)
    val counts = buildList {
        channel.topicCount?.let { add("$it 主题") }
        channel.postCount?.let { add("$it 回复") }
    }
    return counts.joinToString(" · ").ifBlank {
        channel.groupName.ifBlank { "板块" }
    }
}

/** Toolbar entry point: only sources with a real forum-detail connector get it. */
@Composable
private fun ChannelDetailAction(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val channel = state.selectedChannel ?: return
    if (state.selectedSource?.supportsForumDetail != true) return
    ThreadIconButton(
        contentDescription = "板块详情",
        onClick = { onEvent(ChannelEvent.OpenChannelDetail(channel.id)) },
        loading = state.detailChannelId == channel.id &&
            state.detailPhase == ChannelDetailPhase.Loading,
        size = ThreadIconButtonSize.Compact,
    ) {
        Text("ⓘ", style = ThreadTheme.typography.sectionTitle)
    }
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
