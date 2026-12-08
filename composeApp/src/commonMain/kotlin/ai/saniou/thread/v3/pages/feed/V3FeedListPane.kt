package ai.saniou.thread.v3.pages.feed

import ai.saniou.coreui.v3.primitives.V3Chip
import ai.saniou.coreui.v3.primitives.V3ChipVariant
import ai.saniou.coreui.v3.primitives.v3KeyboardFocusVisible
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3EmptyKind
import ai.saniou.coreui.v3.primitives.V3Hairline
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.primitives.V3Toolbar
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.feed.FeedEventV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedLoadPhaseV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.feed.FeedStateV2
import androidx.compose.foundation.background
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
 * Every control here dispatches a v2 `FeedEventV2`; there is no local state and no dead button.
 * Capability gating is already resolved into `availableFilters` / `restrictedFilters`, so this
 * file never inspects a connector.
 */
@Composable
fun V3FeedListPane(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    openItemId: String?,
    cursor: Int,
    onOpenRow: (FeedItemV2) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadV3Theme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(V3FeedTestTags.List),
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
                onAction = { onEvent(FeedEventV2.Refresh) },
                onDismiss = { onEvent(FeedEventV2.DismissBanner) },
            )
        }
        if (state.cached || state.staleLabel != null) {
            FeedNotice(
                message = state.staleLabel ?: "显示上次缓存的内容",
                tone = colors.inkSecondary,
                actionLabel = "刷新",
                onAction = { onEvent(FeedEventV2.Refresh) },
                onDismiss = null,
            )
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isInitialLoading -> FeedSkeleton()

                state.errorMessage != null && state.items.isEmpty() -> V3Empty(
                    title = "信息流读取失败",
                    message = state.errorMessage,
                    kind = V3EmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(FeedEventV2.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.items.isEmpty() -> FeedEmpty(state = state, onEvent = onEvent)

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag(V3FeedTestTags.Rows),
                ) {
                    itemsIndexed(items = state.items, key = { _, item -> item.id }) { index, item ->
                        V3FeedRow(
                            item = item,
                            selected = item.id == openItemId,
                            focused = v3KeyboardFocusVisible(index == cursor),
                            onClick = { onOpenRow(item) },
                        )
                    }
                    item(key = "feed-footer") { FeedFooter(state = state, onEvent = onEvent) }
                }
            }
        }
    }
}

@Composable
private fun FeedToolbar(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    V3Toolbar(
        title = "信息流",
        subtitle = state.selectedSource?.name,
        modifier = Modifier.testTag(V3FeedTestTags.Toolbar),
        actions = {
            V3IconButton(
                contentDescription = "刷新信息流",
                onClick = { onEvent(FeedEventV2.Refresh) },
                variant = V3IconButtonVariant.Plain,
                size = V3IconButtonSize.Small,
                // The store's own phase is the only spinner state; it never claims a read
                // that is not running.
                loading = state.phase == FeedLoadPhaseV2.Refreshing,
            ) {
                BasicText(
                    text = "↻",
                    style = ThreadV3Theme.typography.bodyStrong.copy(color = colors.inkSecondary),
                )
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
private fun FeedFilterBar(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(modifier = Modifier.fillMaxWidth().testTag(V3FeedTestTags.Filters)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            V3Chip(
                label = "全部来源",
                variant = V3ChipVariant.Filter,
                selected = state.selectedSourceId == null,
                onClick = { onEvent(FeedEventV2.SelectSource(null)) },
            )
            state.sources.forEach { source ->
                V3Chip(
                    label = sourceChipLabelV3(source),
                    variant = V3ChipVariant.Filter,
                    selected = state.selectedSourceId == source.id,
                    onClick = { onEvent(FeedEventV2.SelectSource(source.id)) },
                )
            }
            if (!state.isTrendScope) {
                state.availableFilters.forEach { filter ->
                    V3Chip(
                        label = feedFilterLabelV3(filter),
                        variant = V3ChipVariant.Filter,
                        selected = state.filter == filter,
                        onClick = { onEvent(FeedEventV2.SelectFilter(filter)) },
                    )
                }
                state.restrictedFilters.forEach { filter ->
                    V3Chip(
                        label = feedFilterLabelV3(filter),
                        variant = V3ChipVariant.Filter,
                        enabled = false,
                    )
                }
            }
            if (state.hasActiveFilters) {
                V3Chip(
                    label = "清除筛选",
                    variant = V3ChipVariant.Tag,
                    onClick = { onEvent(FeedEventV2.ClearFilters) },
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
        V3Hairline()
    }
}

/**
 * Clearer labels than the shared domain vocabulary: `最新` and `新` side by side read as
 * duplicates, while `最近活跃` and `最新发布` name the two orderings the connectors implement.
 */
internal fun feedFilterLabelV3(filter: FeedFilterKindV2): String = when (filter) {
    FeedFilterKindV2.Latest -> "最近活跃"
    FeedFilterKindV2.New -> "最新发布"
    else -> filter.label
}

/**
 * The source's real unread count when the port carries one (`null` means "not reported", which
 * prints nothing rather than a fabricated zero).
 */
private fun sourceChipLabelV3(source: FeedSourceV2): String {
    val unread = source.unreadCount
    return if (unread != null && unread > 0) "${source.name} $unread" else source.name
}

@Composable
private fun FeedSkeleton() {
    Column(modifier = Modifier.fillMaxWidth().testTag(V3FeedTestTags.Skeleton)) {
        repeat(7) { V3SkeletonRow() }
    }
}
