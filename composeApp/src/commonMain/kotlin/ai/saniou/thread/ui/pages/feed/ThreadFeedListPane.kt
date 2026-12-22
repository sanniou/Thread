package ai.saniou.thread.ui.pages.feed

import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.threadKeyboardFocusVisible
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.dialect.FeedFilterKind
import ai.saniou.thread.feature.feed.FeedEvent
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedLoadPhase
import ai.saniou.thread.feature.feed.FeedSource
import ai.saniou.thread.feature.feed.FeedState
import ai.saniou.thread.ui.app.ThreadListAutoLoad
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * Left column of the Feed destination: toolbar, source/filter row, honest failure banners, the
 * real row stream and the store's own paging footer.
 *
 * Every control here dispatches a `FeedEvent`; there is no local state and no dead button.
 * Capability gating is already resolved into `availableFilters` / `restrictedFilters`, so this
 * file never inspects a connector.
 */
@Composable
fun ThreadFeedListPane(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    openItemId: String?,
    cursor: Int,
    onOpenRow: (FeedItem) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(ThreadFeedTestTags.List),
    ) {
        FeedToolbar(state = state, onEvent = onEvent)
        if (state.sources.isNotEmpty()) {
            FeedFilterBar(state = state, onEvent = onEvent)
        }
        if (state.showsSourceFailures) {
            SourceFailuresBanner(state = state, onEvent = onEvent)
        }
        state.bannerMessage?.let { message ->
            FeedNotice(
                message = message,
                tone = colors.danger,
                actionLabel = "重试",
                onAction = { onEvent(FeedEvent.Refresh) },
                onDismiss = { onEvent(FeedEvent.DismissBanner) },
            )
        }
        if (state.cached || state.staleLabel != null) {
            FeedNotice(
                message = state.staleLabel ?: "显示上次缓存的内容",
                tone = colors.inkSecondary,
                actionLabel = "刷新",
                onAction = { onEvent(FeedEvent.Refresh) },
                onDismiss = null,
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isInitialLoading -> FeedSkeleton()

                state.errorMessage != null && state.items.isEmpty() -> ThreadEmpty(
                    title = "信息流读取失败",
                    message = state.errorMessage,
                    kind = ThreadEmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(FeedEvent.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.items.isEmpty() -> FeedEmpty(state = state, onEvent = onEvent)

                else -> {
                    ThreadListAutoLoad(
                        listState = listState,
                        enabled = state.hasMore &&
                            state.phase != FeedLoadPhase.LoadingMore &&
                            state.loadMoreError == null,
                        loadKey = state.items.size,
                        onLoad = { onEvent(FeedEvent.LoadMore) },
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag(ThreadFeedTestTags.Rows),
                    ) {
                        itemsIndexed(items = state.items, key = { _, item -> item.id }) { index, item ->
                            ThreadFeedRow(
                                item = item,
                                selected = item.id == openItemId,
                                focused = threadKeyboardFocusVisible(index == cursor),
                                onClick = { onOpenRow(item) },
                            )
                        }
                        item(key = "feed-footer") { FeedFooter(state = state, onEvent = onEvent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedToolbar(state: FeedState, onEvent: (FeedEvent) -> Unit) {
    val colors = ThreadTheme.colors
    ThreadPaneHeader(
        title = "信息流",
        subtitle = state.selectedSource?.name,
        modifier = Modifier.testTag(ThreadFeedTestTags.Toolbar),
        actions = {
            ThreadIconButton(
                contentDescription = "刷新信息流",
                onClick = { onEvent(FeedEvent.Refresh) },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
                // The store's own phase is the only spinner state; it never claims a read
                // that is not running.
                loading = state.phase == FeedLoadPhase.Refreshing,
            ) {
                ThreadIcon(name = ThreadIconName.Refresh)
            }
        },
    )
}

/**
 * Source scope + the filter chips the wired sources can actually serve.
 *
 * A filter some source declares but an all-source read cannot run stays visible and disabled,
 * with the store's own explanation underneath; hiding it would make the narrower request look
 * like the product's whole vocabulary.
 */
@Composable
private fun FeedFilterBar(state: FeedState, onEvent: (FeedEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(modifier = Modifier.fillMaxWidth().testTag(ThreadFeedTestTags.Filters)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ThreadChip(
                label = "全部来源",
                variant = ThreadChipVariant.Filter,
                selected = state.selectedSourceId == null,
                onClick = { onEvent(FeedEvent.SelectSource(null)) },
            )
            state.sources.forEach { source ->
                ThreadChip(
                    label = sourceChipLabelThread(source),
                    variant = ThreadChipVariant.Filter,
                    selected = state.selectedSourceId == source.id,
                    onClick = { onEvent(FeedEvent.SelectSource(source.id)) },
                )
            }
            if (!state.isTrendScope) {
                state.availableFilters.forEach { filter ->
                    ThreadChip(
                        label = feedFilterLabelThread(filter),
                        variant = ThreadChipVariant.Filter,
                        selected = state.filter == filter,
                        onClick = { onEvent(FeedEvent.SelectFilter(filter)) },
                    )
                }
                state.restrictedFilters.forEach { filter ->
                    ThreadChip(
                        label = feedFilterLabelThread(filter),
                        variant = ThreadChipVariant.Filter,
                        enabled = false,
                    )
                }
            }
            if (state.hasActiveFilters) {
                ThreadChip(
                    label = "清除筛选",
                    variant = ThreadChipVariant.Tag,
                    onClick = { onEvent(FeedEvent.ClearFilters) },
                )
            }
        }
        val note = state.filterRestrictionNote
        if (note != null) {
            BasicText(
                text = note,
                style = typography.meta.copy(color = colors.inkMuted),
                modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s4),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadHairline()
    }
}

/**
 * Clearer labels than the shared domain vocabulary: `最新` and `新` side by side read as
 * duplicates, while `最近活跃` and `最新发布` name the two orderings the connectors implement.
 */
internal fun feedFilterLabelThread(filter: FeedFilterKind): String = when (filter) {
    FeedFilterKind.Latest -> "最近活跃"
    FeedFilterKind.New -> "最新发布"
    else -> filter.label
}

/**
 * The source's real unread count when the port carries one (`null` means "not reported", which
 * prints nothing rather than a fabricated zero).
 */
private fun sourceChipLabelThread(source: FeedSource): String {
    val unread = source.unreadCount
    return if (unread != null && unread > 0) "${source.name} $unread" else source.name
}

@Composable
private fun FeedSkeleton() {
    Column(modifier = Modifier.fillMaxWidth().testTag(ThreadFeedTestTags.Skeleton)) {
        repeat(7) { ThreadSkeletonRow() }
    }
}
