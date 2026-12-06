package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.rememberThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp

private const val FEED_PAGE_TAG = "v2-feed-page"

/**
 * T2 / Feed. One flat row grammar, a 56dp list header and a 40dp filter bar —
 * 96dp of chrome total, no hero, no KPI row, no card.
 *
 * The page is stateless: [state] comes from [FeedStoreV2], every interaction is a
 * [FeedEventV2]. Search, sort and source menus are presentation-local overlays.
 * Filter gating is already resolved into [FeedStateV2.availableFilters] /
 * [FeedStateV2.availableSorts]; this file never reads capabilities.
 */
@Composable
fun FeedPageV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Opens the v2 social timeline (the 社交 scope of this destination). The host
     * supplies it; null keeps the page free of a destination it does not own.
     */
    onOpenSocial: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val focusRequester = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTrackerV2()
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(FEED_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                feedShortcutsV2(state, event, onEvent, textInputFocus.isFocused)
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (state.selectionMode) {
                FeedSelectionBarV2(state, onEvent)
            } else {
                FeedHeaderV2(state, onEvent, onOpenSocial)
            }
            if (!window.isShort) {
                FeedFilterRowV2(state, onEvent, onOpenSocial)
            }
            if (state.showsSourceFailures) {
                FeedSourceFailuresBannerV2(state, onEvent)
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
    onOpenSocial: (() -> Unit)?,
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
                    if (onOpenSocial != null) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "社交动态",
                                onClick = {
                                    overflowOpen = false
                                    onOpenSocial()
                                },
                            ),
                        )
                        add(ThreadPopoverEntryV2.Divider)
                    }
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

/** Keyboard: X selection, Ctrl/Cmd+A select-all, Esc exit, S save, M read. */
private fun feedShortcutsV2(
    state: FeedStateV2,
    event: androidx.compose.ui.input.key.KeyEvent,
    onEvent: (FeedEventV2) -> Unit,
    textInputFocused: Boolean,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val modifier = event.isCtrlPressed || event.isMetaPressed
    // Typing owns the keyboard: the search field must receive J/K/O/X/M as
    // characters. Escape still clears a selection because that is the overlay ladder.
    if (textInputFocused && event.key != Key.Escape) return false
    return when {
        event.key == Key.J && !modifier -> {
            onEvent(FeedEventV2.FocusNext)
            true
        }

        event.key == Key.K && !modifier -> {
            onEvent(FeedEventV2.FocusPrevious)
            true
        }

        event.key == Key.DirectionDown && !modifier -> {
            onEvent(FeedEventV2.FocusNext)
            true
        }

        event.key == Key.DirectionUp && !modifier -> {
            onEvent(FeedEventV2.FocusPrevious)
            true
        }

        event.key == Key.MoveHome -> {
            onEvent(FeedEventV2.FocusFirst)
            true
        }

        event.key == Key.MoveEnd -> {
            onEvent(FeedEventV2.FocusLast)
            true
        }

        (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.O) &&
            !modifier -> {
            onEvent(FeedEventV2.OpenFocused)
            true
        }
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
