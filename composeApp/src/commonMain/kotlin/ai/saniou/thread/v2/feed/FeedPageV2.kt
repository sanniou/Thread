package ai.saniou.thread.v2.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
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
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import kotlinx.coroutines.delay

private const val FEED_PAGE_TAG = "v2-feed-page"
private const val LOAD_MORE_DWELL_MS = 500L

/**
 * T2 / Feed. One flat row grammar, a 56dp list header and a 40dp filter bar —
 * 96dp of chrome total, no hero, no KPI row, no card.
 *
 * The page is stateless: [state] comes from [FeedStoreV2], every interaction is a
 * [FeedEventV2]. Search, sort and source menus are presentation-local overlays.
 */
@Composable
fun FeedPageV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(FEED_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event -> feedShortcutsV2(state, event, onEvent) },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.selectionMode) {
                FeedSelectionBarV2(state, onEvent)
            } else {
                FeedHeaderV2(state, onEvent)
            }
            if (!window.isShort) {
                FeedFilterRowV2(state, onEvent)
            }
            val banner = state.bannerMessage
            if (banner != null) {
                FeedInlineBannerV2(
                    message = banner,
                    onRetry = { onEvent(FeedEventV2.Refresh) },
                    onDismiss = { onEvent(FeedEventV2.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> FeedSkeletonV2()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(FeedEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.items.isEmpty() -> FeedEmptyV2(state, onEvent)
                    else -> FeedListV2(state, onEvent)
                }
                if (state.newItems > 0 && state.items.isNotEmpty()) {
                    ThreadButton(
                        onClick = { onEvent(FeedEventV2.MergeNewItems) },
                        text = "${state.newItems} 条新内容",
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = ThreadThemeV2.spacing.s3),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedHeaderV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    var overflowOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        if (state.searchOpen) {
            ThreadSearchField(
                value = state.searchQuery,
                onValueChange = { onEvent(FeedEventV2.SearchQueryChanged(it)) },
                onSearch = { onEvent(FeedEventV2.SearchSubmitted) },
                placeholder = "搜索动态",
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭搜索",
                onClick = { onEvent(FeedEventV2.SearchDismissed) },
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("×", style = typography.label) }
        } else {
            Text(
                text = "动态",
                style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
            )
            Text(
                text = "(${state.items.size})",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (state.supportsSearch) {
                ThreadIconButton(
                    contentDescription = "搜索",
                    onClick = { onEvent(FeedEventV2.ToggleSearch) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("⌕", style = typography.sectionTitle) }
            }
            FeedSortControlV2(state, onEvent)
            ThreadIconButton(
                contentDescription = "刷新",
                onClick = { onEvent(FeedEventV2.Refresh) },
                loading = state.phase == FeedLoadPhaseV2.Refreshing,
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("↻", style = typography.sectionTitle) }
            ThreadPopoverMenu(
                expanded = overflowOpen,
                onDismissRequest = { overflowOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "多选",
                            onClick = { onEvent(FeedEventV2.ToggleSelectionMode) },
                            shortcut = "X",
                        ),
                    )
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "全部标为已读",
                            onClick = { onEvent(FeedEventV2.MarkAllRead) },
                        ),
                    )
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "刷新",
                            onClick = { onEvent(FeedEventV2.Refresh) },
                            shortcut = "F5",
                        ),
                    )
                    if (state.hasActiveFilters) {
                        add(ThreadPopoverEntryV2.Divider)
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "清除筛选",
                                onClick = { onEvent(FeedEventV2.ClearFilters) },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { overflowOpen = true },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("⋯", style = typography.sectionTitle) }
                },
            )
        }
    }
}

@Composable
private fun FeedSortControlV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val options = state.availableSorts
    if (options.size <= 1) return
    val typography = ThreadThemeV2.typography
    var open by remember { mutableStateOf(false) }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = options.map { sort ->
            ThreadPopoverEntryV2.Item(
                label = (if (sort == state.sort) "✓ " else "   ") + sort.label,
                onClick = { onEvent(FeedEventV2.SelectSort(sort)) },
            )
        },
        anchor = {
            ThreadChip(
                label = "${state.sort.label} ▾",
                onClick = { open = true },
            )
        },
    )
}

@Composable
private fun FeedFilterRowV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    var sourceMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadPopoverMenu(
                expanded = sourceMenuOpen,
                onDismissRequest = { sourceMenuOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = (if (state.selectedSourceId == null) "✓ " else "   ") + "全部来源",
                            onClick = { onEvent(FeedEventV2.SelectSource(null)) },
                        ),
                    )
                    add(ThreadPopoverEntryV2.Divider)
                    state.sources.forEach { source ->
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = (if (source.id == state.selectedSourceId) "✓ " else "   ") +
                                    source.name,
                                onClick = { onEvent(FeedEventV2.SelectSource(source.id)) },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadChip(
                        label = (state.selectedSource?.name ?: "全部来源") + " ▾",
                        onClick = { sourceMenuOpen = true },
                        leadingIcon = {
                            ThreadBadgeDot(
                                tone = ThreadBadgeTone.Source,
                                source = state.selectedSource?.accent
                                    ?: ai.saniou.coreui.v2.theme.ThreadSourceV2.Feed,
                            )
                        },
                    )
                },
            )
            state.availableFilters.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    // One of latest/hot/following/unread is always active, so this
                    // is a radio choice; the reducer ignores a repeat selection.
                    onClick = { onEvent(FeedEventV2.SelectFilter(filter)) },
                )
            }
            if (state.hiddenByFilter > 0) {
                Text(
                    text = "已隐藏 ${state.hiddenByFilter} 条",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
        if (state.hasActiveFilters) {
            ThreadButton(
                onClick = { onEvent(FeedEventV2.ClearFilters) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun FeedInlineBannerV2(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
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
        ThreadButton(
            onClick = onRetry,
            text = "重试",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) { Text("×", style = typography.label) }
    }
}

@Composable
private fun FeedListV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.items, key = { it.id }) { item ->
            FeedRowV2(item = item, state = state, onEvent = onEvent)
        }
        item(key = "feed-footer") {
            FeedLoadMoreFooterV2(state, onEvent)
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

    LaunchedEffect(state.page, state.hasMore, state.phase, state.loadMoreError) {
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
                text = if (state.offline) "离线 · 显示缓存内容" else "下拉加载更多",
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> Text("没有更多了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

@Composable
private fun FeedSkeletonV2() {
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
private fun FeedEmptyV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val reason = state.emptyReason(offline = state.offline) ?: return
    val filtered = reason == ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = when {
            filtered -> reason.defaultTitle
            reason == ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.Offline -> "离线"
            else -> reason.defaultTitle
        },
        body = when (reason) {
            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.NoContent ->
                if (state.sources.isEmpty()) "先添加一个来源。" else reason.defaultBody

            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.FilteredEmpty ->
                "已隐藏 ${state.hiddenByFilter} 条 · 清除筛选后可查看全部。"

            else -> reason.defaultBody
        },
        primaryAction = {
            if (filtered && state.hasActiveFilters) {
                ThreadButton(
                    onClick = { onEvent(FeedEventV2.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(FeedEventV2.Retry) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Keyboard: X selection, Ctrl/Cmd+A select-all, Esc exit, S save, M read. */
private fun feedShortcutsV2(
    state: FeedStateV2,
    event: androidx.compose.ui.input.key.KeyEvent,
    onEvent: (FeedEventV2) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val modifier = event.isCtrlPressed || event.isMetaPressed
    return when {
        event.key == Key.X && !modifier -> {
            onEvent(FeedEventV2.ToggleSelectionMode)
            true
        }

        event.key == Key.A && modifier -> {
            onEvent(FeedEventV2.SelectAll)
            true
        }

        event.key == Key.Escape && state.selectionMode -> {
            onEvent(FeedEventV2.ClearSelection)
            true
        }

        event.key == Key.M && state.selectedIds.isNotEmpty() -> {
            state.selectedIds.forEach { onEvent(FeedEventV2.ToggleRead(it)) }
            true
        }

        event.key == Key.S && state.selectedIds.size == 1 -> {
            onEvent(FeedEventV2.ToggleSaved(state.selectedIds.first()))
            true
        }

        else -> false
    }
}
