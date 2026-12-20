package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadKeycap
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.ChannelTopic
import ai.saniou.thread.feature.channels.ChannelSearchPhase
import ai.saniou.thread.feature.channels.ChannelTopicsPhase
import ai.saniou.thread.feature.wiring.listHeading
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * The selected channel's real topic page.
 *
 * The header (see [ChannelHeader]) is the board's tinted channel block; the rows below are
 * the board's 56dp topic rows: a real cover when the topic's channel carries one, else the
 * author's initial disc, a 15sp title, one meta line and a right column with the real
 * reply count, relative time and unread dot. Paging stays the shell store's own
 * (`LoadMore` / `Retry`), so this pane only renders the four states the store exposes.
 */
@Composable
fun ThreadTopicListPane(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    selectedTopicId: String?,
    onSelectTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenDirectory: (() -> Unit)? = null,
) {
    // One list state for both the topic rows and the search hits, so switching channel or
    // leaving search starts at the top instead of inheriting the previous scroll offset.
    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedChannelId, state.isSearching) {
        listState.scrollToItem(0)
    }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(ThreadChannelsTestTags.TopicList),
    ) {
        val searchFocus = remember { FocusRequester() }
        ChannelHeader(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            onOpenDirectory = onOpenDirectory,
            onOpenSearch = if (state.supportsSearch && state.selectedChannel != null) {
                { searchFocus.requestFocus() }
            } else {
                null
            },
        )
        if (state.supportsSearch && state.selectedChannel != null) {
            TopicSearchField(state = state, onEvent = onEvent, focusRequester = searchFocus)
        }
        // The list filters with the same local rules as the reader; say how many rows it
        // dropped instead of silently shortening the page.
        if (!state.isSearching && state.blockedCount > 0) {
            BasicText(
                text = "已隐藏 ${state.blockedCount} 条（内容屏蔽）",
                style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                modifier = Modifier
                    .padding(horizontal = ThreadTheme.spacing.s16, vertical = ThreadTheme.spacing.s4)
                    .testTag("thread-channel-blocked-count"),
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isSearching && state.searchPhase == ChannelSearchPhase.Loading &&
                    state.searchResults.isEmpty() -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(5) { ThreadSkeletonRow() }
                }

                state.isSearching && state.searchResults.isEmpty() &&
                    state.searchPhase != ChannelSearchPhase.Loading -> ThreadEmpty(
                    title = "没有匹配的主题",
                    message = "「${state.searchSubmitted}」在「${state.selectedChannel?.title.orEmpty()}」内没有结果。",
                    actionLabel = "退出搜索",
                    onAction = { onEvent(ChannelEvent.ClearSearch) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.isSearching -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items = state.searchResults, key = { topic -> topic.id }) { topic ->
                        TopicRow(
                            topic = topic,
                            coverUrl = state.topicCoverUrl(topic),
                            selected = topic.topicId == selectedTopicId,
                            onClick = { onSelectTopic(topic.topicId) },
                        )
                    }
                    item(key = "topic-search-footer") {
                        SearchFooter(state = state, onEvent = onEvent)
                    }
                }

                state.selectedChannel == null -> ThreadEmpty(
                    title = "选择一个板块",
                    message = "左侧目录里选一个板块，它的主题会加载到这里。",
                    modifier = Modifier.align(Alignment.Center),
                )

                state.isTopicsLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { ThreadSkeletonRow() }
                }

                state.topicsError != null && state.topics.isEmpty() -> ThreadEmpty(
                    title = "主题读取失败",
                    message = state.topicsError,
                    kind = ThreadEmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ChannelEvent.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.topics.isEmpty() -> ThreadEmpty(
                    title = "这个板块还没有主题",
                    message = "来源返回了空列表。刷新会重新请求第一页。",
                    actionLabel = "刷新",
                    onAction = { onEvent(ChannelEvent.RefreshTopics) },
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> {
                    // End-of-list prefetch, the same rule as the reader: the footer button is
                    // the manual retry, but normal scrolling continues the list by itself.
                    // The key is the loaded row count (Tieba's channel tokens carry no page
                    // index the pane can see), so each appended page fires once; the in-flight
                    // phase is the guard and a recorded page error stops the automatic path
                    // until the reader presses 重试.
                    val autoLoadKey = state.topics.size
                    // Reset on channel change: the key is only a row count, so a new board
                    // with the same page size would otherwise inherit the old "already loaded".
                    var autoLoadedKey by remember(listState, state.selectedChannelId) {
                        mutableStateOf<Int?>(null)
                    }
                    val nearBottom by remember(listState, autoLoadKey) {
                        androidx.compose.runtime.derivedStateOf {
                            val info = listState.layoutInfo
                            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index
                                ?: return@derivedStateOf false
                            lastVisible >= info.totalItemsCount - 3
                        }
                    }
                    LaunchedEffect(
                        nearBottom,
                        state.hasMore,
                        state.topicsPhase,
                        autoLoadKey,
                        state.loadMoreError,
                    ) {
                        if (!nearBottom || !state.hasMore) return@LaunchedEffect
                        if (state.topicsPhase == ChannelTopicsPhase.LoadingMore) {
                            return@LaunchedEffect
                        }
                        if (state.loadMoreError != null) return@LaunchedEffect
                        if (autoLoadedKey == autoLoadKey) return@LaunchedEffect
                        autoLoadedKey = autoLoadKey
                        kotlinx.coroutines.delay(200)
                        onEvent(ChannelEvent.LoadMore)
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(ThreadChannelsTestTags.TopicRows),
                    ) {
                        items(items = state.topics, key = { topic -> topic.id }) { topic ->
                            TopicRow(
                                topic = topic,
                                coverUrl = state.topicCoverUrl(topic),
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
}

/**
 * Board search field of the middle column: a real in-forum search, only for a source that
 * declared one (`supportsInChannelSearch`). `Ctrl/⌘+K` focuses it; Enter submits; the
 * `⌘K` keycap is a label, the field is the control.
 */
@Composable
private fun TopicSearchField(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    focusRequester: FocusRequester,
) {
    val spacing = ThreadTheme.spacing
    val submit = { onEvent(ChannelEvent.SubmitSearch) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s12, vertical = spacing.s8)
            .onPreviewKeyEvent { event ->
                val chord = event.type == KeyEventType.KeyDown &&
                    (event.isCtrlPressed || event.isMetaPressed) &&
                    event.key == Key.K
                if (!chord) {
                    false
                } else {
                    focusRequester.requestFocus()
                    true
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadField(
            value = state.searchQuery,
            onValueChange = { onEvent(ChannelEvent.SearchQueryChanged(it)) },
            modifier = Modifier.weight(1f),
            fieldFocusRequester = focusRequester,
            type = ThreadFieldType.Search,
            placeholder = "搜索「${state.selectedChannel?.title.orEmpty()}」",
            fieldContentDescription = "吧内搜索",
            onSearch = submit,
            onClear = if (state.searchQuery.isEmpty()) {
                null
            } else {
                { onEvent(ChannelEvent.ClearSearch) }
            },
            trailing = { ThreadKeycap(text = "⌘K") },
        )
        if (state.isSearching) {
            ThreadButton(
                text = "退出搜索",
                onClick = { onEvent(ChannelEvent.ClearSearch) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        } else {
            ThreadButton(
                text = "搜索",
                onClick = submit,
                enabled = state.searchQuery.isNotBlank(),
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/** Search results footer: how many hits, and the way back to the channel's own topics. */
@Composable
private fun SearchFooter(state: ChannelState, onEvent: (ChannelEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = "${state.searchResults.size} 条结果",
            style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
        )
        ThreadButton(
            text = "退出搜索",
            onClick = { onEvent(ChannelEvent.ClearSearch) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
    }
}

/**
 * One 56dp topic row of the board: 36dp cover (real channel artwork when the catalog has
 * one, else the author's initial disc), 15sp title, one meta line, and a right column with
 * the real reply count, the time and the unread dot. Selection is the `accentSoft` fill
 * plus a 2dp accent bar; hover is the 80ms `surfaceSunken` fade.
 */
@Composable
private fun TopicRow(
    topic: ChannelTopic,
    coverUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val motion = ThreadTheme.motion
    val feed = topic.feed
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-topic-row-background",
    )
    val accent = colors.accent
    val meta = feed.authorName.takeIf { it.isNotBlank() }.orEmpty()
    val count = if (feed.replyCountKnown) {
        feed.replyCount.toString()
    } else {
        feed.hotLabel?.takeIf { it.isNotBlank() }.orEmpty()
    }
    val time = feed.timeLabel.takeIf { it.isNotBlank() }.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ThreadLayout.listRowHeight)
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
        if (!coverUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .size(ThreadLayout.channelTile)
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .background(colors.surfaceSunken),
            ) {
                ThreadRemoteImage(
                    url = coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            if (feed.showAuthorAvatar) {
                ThreadAvatar(
                    name = feed.authorName,
                    size = ThreadLayout.avatarSmall,
                    url = feed.authorAvatarUrl,
                )
            } else {
                // No portrait from this source; the tile slot keeps the title aligned.
                Spacer(Modifier.size(ThreadLayout.avatarSmall))
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            listHeading(feed.title, feed.excerpt, feed.usesPlaceholderSentinels)?.let { heading ->
                BasicText(
                    text = heading.text,
                    style = typography.listTitle.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (meta.isNotBlank()) {
                BasicText(
                    text = meta,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (count.isNotBlank() || time.isNotBlank() || feed.unread) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    if (count.isNotBlank()) {
                        BasicText(
                            text = count,
                            style = typography.body.copy(
                                color = colors.inkSecondary,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )
                    }
                    if (time.isNotBlank()) {
                        BasicText(
                            text = time,
                            style = typography.label.copy(
                                color = colors.inkMuted,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )
                    }
                }
                UnreadDot(visible = feed.unread)
            }
        }
    }
}

/** Inline unread marker that trails the meta line instead of occupying its own gutter. */
@Composable
internal fun UnreadDot(visible: Boolean) {
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier
            .size(ThreadLayout.unreadDotInline)
            .clip(CircleShape)
            .background(if (visible) colors.unread else Color.Transparent)
            .semantics { if (visible) contentDescription = "未读" },
    )
}

@Composable
private fun TopicListFooter(state: ChannelState, onEvent: (ChannelEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        when {
            state.topicsPhase == ChannelTopicsPhase.LoadingMore -> ThreadSkeletonRow()

            state.loadMoreError != null -> {
                BasicText(
                    text = state.loadMoreError,
                    style = ThreadTheme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.s16),
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(ChannelEvent.LoadMore) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                )
            }

            state.hasMore -> ThreadButton(
                text = "加载更多",
                onClick = { onEvent(ChannelEvent.LoadMore) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

/**
 * Real cover of a topic row: the topic's own first picture, else nothing.
 *
 * The board gives a topic row its own thumbnail; repeating the *channel's* logo on every row
 * said "this is the board" thirty times and, when the board's artwork was unreachable, made
 * the whole list look broken. A topic with no image therefore keeps the author's initials
 * disc (see [TopicRow]) rather than a borrowed logo.
 */
private fun ChannelState.topicCoverUrl(topic: ChannelTopic): String? =
    topic.coverUrl?.takeIf { it.isNotBlank() }
