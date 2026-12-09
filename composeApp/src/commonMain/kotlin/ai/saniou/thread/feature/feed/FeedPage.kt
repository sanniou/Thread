package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private const val FEED_PAGE_TAG = "feature-thread-feed-page"

/**
 * T2 / Feed. One flat row grammar (or the opt-in card grammar), a 56dp list header, a 40dp
 * filter bar and — when the source declares categories — a 36dp pinned tab strip.
 *
 * The page is stateless: [state] comes from [FeedStore], every interaction is a
 * [FeedEvent]. Search, sort and source menus are presentation-local overlays. Filter gating is
 * already resolved into [FeedState.availableFilters] / [FeedState.availableSorts]; this file
 * never reads capabilities.
 */
@Composable
fun FeedPage(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Opens the social timeline (the 社交 scope of this destination). The host
     * supplies it; null keeps the page free of a destination it does not own.
     */
    onOpenSocial: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    val focusRequester = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTracker()
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(FEED_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                feedShortcuts(state, event, onEvent, textInputFocus.isFocused)
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.selectionMode) {
                FeedSelectionBar(state, onEvent)
            } else {
                FeedHeader(state, onEvent, onOpenSocial)
            }
            if (!window.isShort) {
                FeedFilterRow(state, onEvent, onOpenSocial)
                if (state.showsCategoryTabs) FeedCategoryTabs(state, onEvent)
            }
            if (state.showsSourceFailures) {
                FeedSourceFailuresBanner(state, onEvent)
            }
            val banner = state.bannerMessage
            if (banner != null) {
                FeedInlineBanner(
                    message = banner,
                    onRetry = { onEvent(FeedEvent.Refresh) },
                    onDismiss = { onEvent(FeedEvent.DismissBanner) },
                )
            }
            if (state.cached || state.staleLabel != null) {
                FeedStaleStrip(state, onEvent)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> FeedSkeleton()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(FeedEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.items.isEmpty() -> FeedEmpty(state, onEvent)
                    else -> FeedStream(state, onEvent)
                }
                if (state.newItems > 0 && state.items.isNotEmpty()) {
                    ThreadButton(
                        onClick = { onEvent(FeedEvent.MergeNewItems) },
                        text = "${state.newItems} 条新内容",
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = ThreadTheme.spacing.s3),
                    )
                }
            }
        }
        FeedSheets(state, onEvent)
    }
}

@Composable
private fun FeedHeader(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    onOpenSocial: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window
    var overflowOpen by remember { mutableStateOf(false) }
    var columnSheetOpen by remember { mutableStateOf(false) }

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
                onValueChange = { onEvent(FeedEvent.SearchQueryChanged(it)) },
                onSearch = { onEvent(FeedEvent.SearchSubmitted) },
                placeholder = "搜索动态",
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭搜索",
                onClick = { onEvent(FeedEvent.SearchDismissed) },
                size = ThreadIconButtonSize.Compact,
            ) { Text("×", style = typography.label) }
        } else {
            Text(
                text = "动态",
                style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                modifier = Modifier
                    .clickable { onEvent(FeedEvent.ScrollToTop) }
                    .semantics { contentDescription = "回到顶部" },
            )
            Text(
                text = if (state.trendLabel != null) "· ${state.trendLabel}" else "(${state.items.size})",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (state.supportsSearch) {
                ThreadIconButton(
                    contentDescription = "搜索",
                    onClick = { onEvent(FeedEvent.ToggleSearch) },
                    size = ThreadIconButtonSize.Compact,
                ) { Text("⌕", style = typography.sectionTitle) }
            }
            FeedSortControl(state, onEvent)
            ThreadIconButton(
                contentDescription = "刷新",
                onClick = { onEvent(FeedEvent.Refresh) },
                loading = state.phase == FeedLoadPhase.Refreshing,
                size = ThreadIconButtonSize.Compact,
            ) { Text("↻", style = typography.sectionTitle) }
            ThreadPopoverMenu(
                expanded = overflowOpen,
                onDismissRequest = { overflowOpen = false },
                items = buildList {
                    if (onOpenSocial != null) {
                        add(
                            ThreadPopoverEntry.Item(
                                label = "社交动态",
                                onClick = {
                                    overflowOpen = false
                                    onOpenSocial()
                                },
                            ),
                        )
                        add(ThreadPopoverEntry.Divider)
                    }
                    add(
                        ThreadPopoverEntry.Item(
                            label = "多选",
                            onClick = { onEvent(FeedEvent.ToggleSelectionMode) },
                            shortcut = "X",
                        ),
                    )
                    add(
                        ThreadPopoverEntry.Item(
                            label = "全部标为已读",
                            onClick = { onEvent(FeedEvent.MarkAllRead) },
                        ),
                    )
                    add(
                        ThreadPopoverEntry.Item(
                            label = "刷新",
                            onClick = { onEvent(FeedEvent.Refresh) },
                            shortcut = "F5",
                        ),
                    )
                    add(ThreadPopoverEntry.Divider)
                    // Row grammar: the active mode is the one that is not offered as an action.
                    FeedViewMode.entries.forEach { mode ->
                        add(
                            ThreadPopoverEntry.Item(
                                label = (if (state.preferences.viewMode == mode) "✓ " else "   ") +
                                    mode.label + "视图",
                                onClick = { onEvent(FeedEvent.SelectViewMode(mode)) },
                            ),
                        )
                    }
                    add(
                        ThreadPopoverEntry.Item(
                            label = (if (state.preferences.multiColumn) "✓ " else "   ") + "分栏",
                            onClick = { onEvent(FeedEvent.ToggleMultiColumn) },
                        ),
                    )
                    add(
                        ThreadPopoverEntry.Item(
                            label = "分栏宽度…",
                            onClick = {
                                overflowOpen = false
                                columnSheetOpen = true
                            },
                        ),
                    )
                    add(ThreadPopoverEntry.Divider)
                    if (state.supportsTags) {
                        add(
                            ThreadPopoverEntry.Item(
                                label = if (state.tags.isEmpty()) "标签筛选…" else "标签筛选 (${state.tags.size})…",
                                onClick = { onEvent(FeedEvent.OpenTagSheet) },
                            ),
                        )
                    }
                    if (state.categoryOptions.isNotEmpty()) {
                        add(
                            ThreadPopoverEntry.Item(
                                label = "分类标签…",
                                onClick = { onEvent(FeedEvent.OpenCategorySheet) },
                            ),
                        )
                    }
                    add(
                        ThreadPopoverEntry.Item(
                            label = if (state.hiddenByFilter > 0) {
                                "已隐藏 ${state.hiddenByFilter} 条 · 屏蔽规则…"
                            } else {
                                "屏蔽规则…"
                            },
                            onClick = { onEvent(FeedEvent.OpenBlockSheet) },
                        ),
                    )
                    if (state.supportsDismiss) {
                        add(
                            ThreadPopoverEntry.Item(
                                label = "清除新话题…",
                                onClick = { onEvent(FeedEvent.RequestDismiss(unreadOnly = false)) },
                            ),
                        )
                        add(
                            ThreadPopoverEntry.Item(
                                label = "清除未读…",
                                onClick = { onEvent(FeedEvent.RequestDismiss(unreadOnly = true)) },
                            ),
                        )
                    }
                    if (state.hasActiveFilters) {
                        add(ThreadPopoverEntry.Divider)
                        add(
                            ThreadPopoverEntry.Item(
                                label = "清除筛选",
                                onClick = { onEvent(FeedEvent.ClearFilters) },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { overflowOpen = true },
                        size = ThreadIconButtonSize.Compact,
                    ) { Text("⋯", style = typography.sectionTitle) }
                },
            )
        }
    }
    if (columnSheetOpen) {
        FeedColumnWidthSheet(state, onEvent) { columnSheetOpen = false }
    }
}

/** Keyboard: X selection, Ctrl/Cmd+A select-all, Esc exit, S save, M read. */
private fun feedShortcuts(
    state: FeedState,
    event: androidx.compose.ui.input.key.KeyEvent,
    onEvent: (FeedEvent) -> Unit,
    textInputFocused: Boolean,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val modifier = event.isCtrlPressed || event.isMetaPressed
    // Typing owns the keyboard: the search field must receive J/K/O/X/M as
    // characters. Escape still clears a selection because that is the overlay ladder.
    if (textInputFocused && event.key != Key.Escape) return false
    return when {
        event.key == Key.J && !modifier -> {
            onEvent(FeedEvent.FocusNext)
            true
        }

        event.key == Key.K && !modifier -> {
            onEvent(FeedEvent.FocusPrevious)
            true
        }

        event.key == Key.DirectionDown && !modifier -> {
            onEvent(FeedEvent.FocusNext)
            true
        }

        event.key == Key.DirectionUp && !modifier -> {
            onEvent(FeedEvent.FocusPrevious)
            true
        }

        event.key == Key.MoveHome -> {
            onEvent(FeedEvent.FocusFirst)
            true
        }

        event.key == Key.MoveEnd -> {
            onEvent(FeedEvent.FocusLast)
            true
        }

        (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.O) &&
            !modifier -> {
            onEvent(FeedEvent.OpenFocused)
            true
        }
        event.key == Key.X && !modifier -> {
            onEvent(FeedEvent.ToggleSelectionMode)
            true
        }

        event.key == Key.A && modifier -> {
            onEvent(FeedEvent.SelectAll)
            true
        }

        event.key == Key.Escape && state.selectionMode -> {
            onEvent(FeedEvent.ClearSelection)
            true
        }

        event.key == Key.M && state.selectedIds.isNotEmpty() -> {
            state.selectedIds.forEach { onEvent(FeedEvent.ToggleRead(it)) }
            true
        }

        event.key == Key.S && state.selectedIds.size == 1 -> {
            onEvent(FeedEvent.ToggleSaved(state.selectedIds.first()))
            true
        }

        else -> false
    }
}
