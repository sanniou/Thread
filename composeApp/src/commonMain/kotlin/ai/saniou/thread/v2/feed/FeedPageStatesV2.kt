package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.ThreadFeedPullRefreshV2
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val LOAD_MORE_DWELL_MS = 500L

/**
 * The stream itself: one column by default, the reference's opt-in grid when the reader turned
 * 分栏 on. Both branches share the row grammar, the footer, the pull gesture and the
 * scroll-to-top signal, so the two layouts cannot drift.
 */
@Composable
internal fun FeedStreamV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (state.preferences.multiColumn) {
            feedColumnsV2(maxWidth.value.toInt(), state.preferences.columnWidthDp)
        } else {
            1
        }
        if (columns <= 1) {
            FeedListV2(state, onEvent, columns = 1)
        } else {
            FeedGridV2(state, onEvent, columns = columns)
        }
    }
}

@Composable
private fun FeedListV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    columns: Int,
) {
    val spacing = ThreadThemeV2.spacing
    val listState = rememberLazyListState()
    // A merged page that replaced the visible rows asks for the top. The counter is
    // monotonic so two consecutive merges both scroll, and `0` is the initial state
    // that must not scroll on first composition.
    LaunchedEffect(state.scrollToTopSignal) {
        if (state.scrollToTopSignal > 0) listState.animateScrollToItem(0)
    }
    val atTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    ThreadFeedPullRefreshV2(
        atTop = atTop,
        refreshing = state.phase == FeedLoadPhaseV2.Refreshing,
        onRefresh = { onEvent(FeedEventV2.Refresh) },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            items(state.items, key = { it.id }) { item ->
                FeedRowV2(item = item, state = state, onEvent = onEvent, columns = columns)
            }
            item(key = "feed-footer") {
                FeedLoadMoreFooterV2(state, onEvent)
            }
        }
    }
}

@Composable
private fun FeedGridV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    columns: Int,
) {
    val spacing = ThreadThemeV2.spacing
    val gridState = rememberLazyGridState()
    LaunchedEffect(state.scrollToTopSignal) {
        if (state.scrollToTopSignal > 0) gridState.animateScrollToItem(0)
    }
    val atTop by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
        }
    }
    ThreadFeedPullRefreshV2(
        atTop = atTop,
        refreshing = state.phase == FeedLoadPhaseV2.Refreshing,
        onRefresh = { onEvent(FeedEventV2.Refresh) },
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            items(state.items, key = { it.id }) { item ->
                FeedRowV2(item = item, state = state, onEvent = onEvent, columns = columns)
            }
            item(key = "feed-footer", span = { GridItemSpan(maxLineSpan) }) {
                FeedLoadMoreFooterV2(state, onEvent)
            }
        }
    }
}

@Composable
private fun FeedLoadMoreFooterV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.items.size, state.hasMore, state.phase, state.loadMoreError) {
        if (state.hasMore && state.phase == FeedLoadPhaseV2.Ready && state.loadMoreError == null) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(FeedEventV2.LoadMore)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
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
                    onClick = { onEvent(FeedEventV2.LoadMore) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.phase == FeedLoadPhaseV2.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> Text(
                text = when {
                    state.offline -> "离线 · 显示缓存内容"
                    state.isTrendScope -> "继续滚动加载"
                    else -> "下拉加载更多"
                },
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> Text("没有更多了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

@Composable
internal fun FeedSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(6) {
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
internal fun FeedEmptyV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val reason = state.emptyReason(offline = state.offline) ?: return
    val filtered = reason == ThreadEmptyReasonV2.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = when {
            filtered -> reason.defaultTitle
            reason == ThreadEmptyReasonV2.Offline -> "离线"
            else -> reason.defaultTitle
        },
        body = when (reason) {
            ThreadEmptyReasonV2.NoContent ->
                if (state.sources.isEmpty()) "先添加一个来源。" else reason.defaultBody

            ThreadEmptyReasonV2.FilteredEmpty ->
                "已隐藏 ${state.hiddenByFilter} 条 · 清除筛选后可查看全部。"

            else -> reason.defaultBody
        },
        primaryAction = {
            when {
                filtered && state.hiddenByFilter > 0 -> ThreadButton(
                    onClick = { onEvent(FeedEventV2.OpenBlockSheet) },
                    text = "查看屏蔽规则",
                    size = ThreadButtonSize.Compact,
                )

                filtered && state.hasActiveFilters -> ThreadButton(
                    onClick = { onEvent(FeedEventV2.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )

                else -> ThreadButton(
                    onClick = { onEvent(FeedEventV2.Retry) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
