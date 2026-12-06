package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.rememberThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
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

private const val CHANNEL_PAGE_TAG = "v2-channels-page"
private const val CHANNEL_CATALOG_TAG = "v2-channel-catalog"
private const val CHANNEL_TOPICS_TAG = "v2-channel-topics"
private const val CHANNEL_DETAIL_SHEET_TAG = "v2-channel-detail-sheet"

/**
 * T2 / Channels. A source-scoped channel browser with a topic list.
 *
 * The page never renders a page title: the shell's 56dp list header already says
 * "板块" and owns the source chip. This page starts below it with a filter/refresh
 * toolbar, then the grouped channel catalog and, on wide layouts, the selected
 * channel's topics beside it. Phone keeps a page-local stack (catalog → topics) with
 * an explicit back row, because the shell's back stack only knows reading routes.
 *
 * The page is stateless: [state] comes from [ChannelStoreV2] and every interaction is
 * a [ChannelEventV2].
 */
@Composable
fun ChannelPageV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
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
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val showTopicsOnly = topicsOnly ||
        (window.isPhone && state.mobileShowsTopics && state.selectedChannel != null)
    val pageFocus = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTrackerV2()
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
                        onEvent(ChannelEventV2.FocusTopicNext)
                        true
                    }

                    Key.K, Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ChannelEventV2.FocusTopicPrevious)
                        true
                    }

                    Key.MoveHome -> {
                        onEvent(ChannelEventV2.FocusTopicFirst)
                        true
                    }

                    Key.MoveEnd -> {
                        onEvent(ChannelEventV2.FocusTopicLast)
                        true
                    }

                    Key.Enter, Key.NumPadEnter, Key.O -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ChannelEventV2.OpenFocusedTopic)
                        true
                    }

                    else -> false
                }
            }
            .testTag(CHANNEL_PAGE_TAG),
    ) {
        if (showTopicsOnly) {
            Column(Modifier.fillMaxSize()) {
                ChannelTopicsHeaderV2(
                    state = state,
                    onEvent = onEvent,
                    showBack = !topicsOnly && onBack == null,
                    onBack = onBack,
                )
                ChannelBannerV2(state = state, onEvent = onEvent)
                ChannelTopicsBodyV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ChannelToolbarV2(state = state, onEvent = onEvent)
                ChannelBannerV2(state = state, onEvent = onEvent)
                val split = !window.isPhone && state.selectedChannel != null
                ChannelCatalogBodyV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(if (split) 0.45f else 1f),
                )
                if (split) {
                    ThreadDivider()
                    ChannelTopicsHeaderV2(state = state, onEvent = onEvent, showBack = false)
                    ChannelTopicsBodyV2(
                        state = state,
                        onEvent = onEvent,
                        modifier = Modifier.weight(0.55f),
                    )
                }
            }
        }
        if (state.isDetailOpen) {
            ChannelDetailSheetV2(state = state, onEvent = onEvent)
        }
        if (state.followConfirmChannelId != null) {
            ChannelUnfollowConfirmSheetV2(state = state, onEvent = onEvent)
        }
        if (state.isTopicHubPickerOpen) {
            ChannelTopicHubSheetV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ChannelToolbarV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors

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
            onValueChange = { onEvent(ChannelEventV2.FilterChanged(it)) },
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
        ChannelTopicHubActionV2(state = state, onEvent = onEvent)
        ChannelDetailActionV2(state = state, onEvent = onEvent)
        ThreadIconButton(
            contentDescription = "刷新板块",
            onClick = { onEvent(ChannelEventV2.Refresh) },
            loading = state.catalogPhase == ChannelCatalogPhaseV2.Refreshing,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("↻", style = typography.sectionTitle)
        }
    }
}

@Composable
private fun ChannelBannerV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val message = state.bannerMessage ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = { onEvent(ChannelEventV2.DismissBanner) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = typography.label)
        }
    }
}

@Composable
private fun ChannelCatalogBodyV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().testTag(CHANNEL_CATALOG_TAG)) {
        when {
            state.isCatalogLoading -> ChannelCatalogSkeletonV2()
            state.visibleGroups.isEmpty() && state.catalogPhase == ChannelCatalogPhaseV2.Error ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                ) {
                    ThreadErrorState(
                        title = "加载板块失败",
                        message = state.catalogError,
                        onRetry = { onEvent(ChannelEventV2.Retry) },
                    )
                }

            state.visibleGroups.isEmpty() -> ChannelCatalogEmptyV2(state, onEvent)
            else -> ChannelCatalogListV2(state, onEvent)
        }
    }
}

@Composable
private fun ChannelCatalogListV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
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
                                onClick = { onEvent(ChannelEventV2.ToggleGroup(group.id)) },
                                size = ThreadIconButtonSizeV2.Compact,
                            ) {
                                Text(
                                    text = if (expanded) "▾" else "▸",
                                    style = ThreadThemeV2.typography.label,
                                )
                            }
                        }
                    },
                )
            }
            if (expanded) {
                channelRowsV2(
                    channels = group.channels,
                    depth = 0,
                    state = state,
                    onEvent = onEvent,
                )
            }
        }
    }
}

private fun LazyListScope.channelRowsV2(
    channels: List<ChannelItemV2>,
    depth: Int,
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    channels.forEach { channel ->
        item(key = "channel:${channel.id}", contentType = "channel") {
            ChannelRowV2(channel = channel, depth = depth, state = state, onEvent = onEvent)
        }
        val expanded = state.hasActiveFilter || channel.id in state.expandedChannelIds
        if (channel.hasChildren && expanded) {
            channelRowsV2(
                channels = channel.children,
                depth = depth + 1,
                state = state,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ChannelRowV2(
    channel: ChannelItemV2,
    depth: Int,
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val expanded = channel.id in state.expandedChannelIds

    ThreadListRow(
        title = channel.title,
        meta = channelMetaV2(channel),
        onClick = { onEvent(ChannelEventV2.SelectChannel(channel.id)) },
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
                ThreadPopoverEntryV2.Item(
                    label = "打开",
                    onClick = { onEvent(ChannelEventV2.SelectChannel(channel.id)) },
                ),
            )
            if (channel.hasChildren && !state.hasActiveFilter) {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = if (expanded) "收起子板块" else "展开子板块",
                        onClick = { onEvent(ChannelEventV2.ToggleChannelChildren(channel.id)) },
                    ),
                )
            }
            add(
                ThreadPopoverEntryV2.Item(
                    label = "板块详情",
                    onClick = { onEvent(ChannelEventV2.OpenChannelDetail(channel.id)) },
                ),
            )
            if (state.selectedSource?.supportsChannelFollow == true) {
                add(ThreadPopoverEntryV2.Divider)
                add(
                    ThreadPopoverEntryV2.Item(
                        label = if (state.isChannelFollowed(channel.id) == true) "取消关注" else "关注",
                        enabled = !state.isFollowPending(channel.id),
                        onClick = { onEvent(ChannelEventV2.ToggleChannelFollow(channel.id)) },
                    ),
                )
            }
        },
        minHeight = if (ThreadThemeV2.window.isPhone) 56.dp else 52.dp,
        badges = {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = state.selectedSource?.accent,
            )
            if (channel.isTimeline) {
                ThreadBadge(text = "时间线", tone = ThreadBadgeTone.Neutral)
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
                    onClick = { onEvent(ChannelEventV2.ToggleChannelChildren(channel.id)) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text(
                        text = if (expanded) "▾" else "▸",
                        style = typography.label,
                        color = colors.inkMuted,
                    )
                }

                channel.topicCount != null -> Text(
                    text = "${compactCountLabelV2(channel.topicCount)} 主题",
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
private fun ChannelCatalogSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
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
private fun ChannelCatalogEmptyV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val reason = state.catalogEmptyReason() ?: ThreadEmptyReasonV2.NoContent
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = reason,
            title = when (reason) {
                ThreadEmptyReasonV2.FilteredEmpty -> "没有匹配的板块"
                ThreadEmptyReasonV2.Error -> "加载板块失败"
                else -> "还没有板块"
            },
            body = when {
                reason == ThreadEmptyReasonV2.FilteredEmpty ->
                    "换一个关键词，或清除筛选后查看全部板块。"

                state.selectedSourceId == null ->
                    "先在左侧选择一个来源。"

                else -> "这个来源没有缓存板块；刷新后会从来源拉取板块目录。"
            },
            primaryAction = {
                if (reason == ThreadEmptyReasonV2.FilteredEmpty) {
                    ThreadButton(
                        onClick = { onEvent(ChannelEventV2.FilterChanged("")) },
                        text = "清除筛选",
                        size = ThreadButtonSize.Compact,
                    )
                } else {
                    ThreadButton(
                        onClick = { onEvent(ChannelEventV2.Refresh) },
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
private fun ChannelTopicsHeaderV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    showBack: Boolean,
    /** Shell back for a route-hosted page; takes precedence over the local stack back. */
    onBack: (() -> Unit)? = null,
) {
    val channel = state.selectedChannel ?: return
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors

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
                    if (onBack != null) onBack() else onEvent(ChannelEventV2.ShowChannelList)
                },
                size = ThreadIconButtonSizeV2.Compact,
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
                text = channelMetaV2(channel),
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Phone topics view hides the catalog toolbar, so its header owns the
        // same action there; desktop keeps the single toolbar button.
        if (showBack) {
            ChannelDetailActionV2(state = state, onEvent = onEvent)
        }
        ChannelTopicHubActionV2(state = state, onEvent = onEvent)
        ThreadIconButton(
            contentDescription = "刷新主题",
            onClick = { onEvent(ChannelEventV2.RefreshTopics) },
            loading = state.topicsPhase == ChannelTopicsPhaseV2.Refreshing ||
                state.topicsPhase == ChannelTopicsPhaseV2.Loading,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("↻", style = typography.sectionTitle)
        }
    }
    if (state.supportsSearch) {
        ChannelSearchBarV2(state = state, onEvent = onEvent)
    }
}

@Composable
private fun ChannelTopicsBodyV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.selectedChannelId == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            ThreadEmptyState(
                reason = ThreadEmptyReasonV2.NoContent,
                title = "选择一个板块",
                body = "从板块列表选择一个板块，这里会显示它的主题。",
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    if (state.isSearching) {
        ChannelSearchPaneV2(state = state, onEvent = onEvent, modifier = modifier)
        return
    }

    Box(modifier.fillMaxWidth().testTag(CHANNEL_TOPICS_TAG)) {
        when {
            state.isTopicsLoading -> ChannelTopicSkeletonV2()
            state.topicsError != null && state.topics.isEmpty() -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            ) {
                ThreadErrorState(
                    title = "加载主题失败",
                    message = state.topicsError,
                    onRetry = { onEvent(ChannelEventV2.Retry) },
                )
            }

            state.topics.isEmpty() -> ChannelTopicsEmptyV2(state, onEvent)
            else -> ChannelTopicListV2(state, onEvent)
        }
    }
}

@Composable
internal fun ChannelTopicListV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    rows: List<ChannelTopicV2> = state.topics,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(rows, key = { it.id }, contentType = { "channel-topic" }) { topic ->
            ChannelTopicRowV2(
                topic = topic,
                state = state,
                onClick = { onEvent(ChannelEventV2.OpenTopic(topic.topicId)) },
            )
        }
        item(key = "channel-topics-footer", contentType = "footer") {
            ChannelTopicsFooterV2(state, onEvent)
        }
    }
}

@Composable
private fun ChannelTopicRowV2(
    topic: ChannelTopicV2,
    state: ChannelStateV2,
    onClick: () -> Unit,
) {
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val feed = topic.feed
    val meta = feed.excerpt.ifBlank {
        listOf(feed.authorName, feed.channelName)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }

    ThreadListRow(
        title = feed.title,
        meta = meta,
        onClick = onClick,
        modifier = Modifier.testTag("channel-topic-${feed.id}"),
        highlighted = topic.id == state.focusedTopicId,
        contextMenuItems = listOf(
            ThreadPopoverEntryV2.Item(label = "打开", onClick = onClick),
        ),
        avatarName = feed.authorName.ifBlank { null },
        avatarSource = state.selectedSource?.accent,
        minHeight = if (ThreadThemeV2.window.isPhone) 72.dp else 76.dp,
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
                    text = "${compactCountLabelV2(feed.replyCount)} 回复",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        },
        contentDescription = "主题：${feed.title}",
    )
}

@Composable
private fun ChannelTopicsFooterV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (state.isSearching) {
            ChannelSearchFooterV2(state = state, onEvent = onEvent)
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
                    onClick = { onEvent(ChannelEventV2.LoadMore) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.topicsPhase == ChannelTopicsPhaseV2.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(ChannelEventV2.LoadMore) },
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
private fun ChannelTopicSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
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
private fun ChannelTopicsEmptyV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val reason = state.topicsEmptyReason() ?: ThreadEmptyReasonV2.NoContent
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = reason,
            title = when (reason) {
                ThreadEmptyReasonV2.Error -> "加载主题失败"
                else -> "此板块暂无主题"
            },
            body = when (reason) {
                ThreadEmptyReasonV2.Error -> state.topicsError ?: reason.defaultBody
                else -> "刷新后再试，或换一个板块。"
            },
            primaryAction = {
                ThreadButton(
                    onClick = { onEvent(ChannelEventV2.RefreshTopics) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun channelMetaV2(channel: ChannelItemV2): String {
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
private fun ChannelDetailActionV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val channel = state.selectedChannel ?: return
    if (state.selectedSource?.supportsForumDetail != true) return
    ThreadIconButton(
        contentDescription = "板块详情",
        onClick = { onEvent(ChannelEventV2.OpenChannelDetail(channel.id)) },
        loading = state.detailChannelId == channel.id &&
            state.detailPhase == ChannelDetailPhaseV2.Loading,
        size = ThreadIconButtonSizeV2.Compact,
    ) {
        Text("ⓘ", style = ThreadThemeV2.typography.sectionTitle)
    }
}

/**
 * Forum detail (吧资料) sheet. It renders only connector payload: a missing count
 * is absent, empty member/thread lists drop their section, and a `null` detail
 * says so instead of showing invented rows.
 */
@Composable
private fun ChannelDetailSheetV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val channelId = state.detailChannelId ?: return
    val channel = state.channel(channelId)
    val detail = state.detail
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "板块详情",
        subtitle = channel?.title ?: channelId,
        onDismiss = { onEvent(ChannelEventV2.CloseChannelDetail) },
        dismissContentDescription = "关闭板块详情",
        modifier = Modifier.testTag(CHANNEL_DETAIL_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.CloseChannelDetail) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.RetryChannelDetail) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = state.detailPhase == ChannelDetailPhaseV2.Loading,
                enabled = state.detailPhase != ChannelDetailPhaseV2.Loading,
            )
        },
    ) {
        when {
            state.detailPhase == ChannelDetailPhaseV2.Loading -> Row(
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

            state.detailPhase == ChannelDetailPhaseV2.Error -> ThreadErrorState(
                title = "读取板块详情失败",
                message = state.detailError,
                onRetry = { onEvent(ChannelEventV2.RetryChannelDetail) },
                modifier = Modifier.fillMaxWidth(),
            )

            detail == null -> ThreadEmptyState(
                reason = ThreadEmptyReasonV2.NoContent,
                title = "暂无板块详情",
                body = "该来源没有返回这个板块的资料。",
                primaryAction = {
                    ThreadButton(
                        onClick = { onEvent(ChannelEventV2.RetryChannelDetail) },
                        text = "重新读取",
                        size = ThreadButtonSize.Compact,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            else -> ChannelDetailBodyV2(
                detail = detail,
                state = state,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun ChannelDetailBodyV2(
    detail: ChannelDetailV2,
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val accent = state.selectedSource?.accent

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(ThreadAvatarSizeV2.Xl.size)) {
            ThreadAvatar(
                name = detail.title,
                size = ThreadAvatarSizeV2.Xl,
                source = accent,
            )
            if (!detail.avatarUrl.isNullOrBlank()) {
                ThreadImageV2(
                    url = detail.avatarUrl,
                    contentDescription = "${detail.title} 的吧头像",
                    modifier = Modifier.matchParentSize().clip(CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = detail.title,
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.displayName != null && detail.displayName != detail.forumName) {
                Text(
                    text = detail.forumName,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (detail.isFollowed) {
                    ThreadBadge(text = "已关注", tone = ThreadBadgeTone.Accent)
                }
                detail.level?.let { level ->
                    ThreadBadge(
                        text = detail.levelName?.takeIf { it.isNotBlank() }?.let { "$level · $it" }
                            ?: "等级 $level",
                        tone = ThreadBadgeTone.Neutral,
                    )
                }
                accent?.let { source ->
                    val sourceName = state.selectedSource?.name.orEmpty()
                    if (sourceName.isNotBlank()) {
                        ThreadBadge(
                            text = sourceName,
                            tone = ThreadBadgeTone.Source,
                            source = source,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(spacing.s3))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ChannelFollowButtonV2(
            state = state,
            channelId = detail.channelId,
            onEvent = onEvent,
        )
    }
    ChannelFollowErrorV2(state = state)

    detail.intro?.let { intro ->
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = intro,
            style = typography.uiBody,
            color = colors.inkSecondary,
        )
    }

    if (detail.stats.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s4))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            detail.stats.forEach { (label, value) ->
                ChannelDetailStatV2(label = label, value = value)
            }
        }
    }

    if (detail.members.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s5))
        ThreadSectionHeader(
            title = "成员",
            count = detail.memberCount?.let { "${compactCountLabelV2(it)} 人" },
        )
        detail.members.forEach { member ->
            ChannelMemberRowV2(member = member, accent = accent)
        }
    }

    if (detail.threads.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s5))
        ThreadSectionHeader(
            title = "热门主题",
            count = "${detail.threads.size} 个",
        )
        detail.threads.forEach { topic ->
            ChannelTopicRowV2(
                topic = topic,
                state = state,
                onClick = { onEvent(ChannelEventV2.OpenChannelDetailThread(topic.topicId)) },
            )
        }
    }

    if (detail.members.isEmpty() && detail.threads.isEmpty()) {
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = "来源没有提供成员或热门主题。",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun ChannelDetailStatV2(label: String, value: Long) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .background(
                colors.surfaceSunken,
                RoundedCornerShape(ThreadThemeV2.radii.sm),
            )
            .padding(horizontal = spacing.s3, vertical = spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = compactCountLabelV2(value),
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
        )
        Text(
            text = label,
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChannelMemberRowV2(
    member: ChannelMemberV2,
    accent: ThreadSourceV2?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Box(Modifier.size(ThreadAvatarSizeV2.Md.size)) {
            ThreadAvatar(
                name = member.name,
                size = ThreadAvatarSizeV2.Md,
                source = accent,
            )
            if (!member.avatarUrl.isNullOrBlank()) {
                ThreadImageV2(
                    url = member.avatarUrl,
                    contentDescription = "${member.name} 的头像",
                    modifier = Modifier.matchParentSize().clip(CircleShape),
                )
            }
        }
        Text(
            text = member.name,
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        member.level?.let { level ->
            Text(
                text = "等级 $level",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}
