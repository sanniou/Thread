package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val LIBRARY_PAGE_TAG = "v2-library-page"
private const val LOAD_MORE_DWELL_MS = 400L

/**
 * T2 / Library. Bookmark rows grouped by kind, with repository-backed search and
 * tag filtering. The page is stateless: [state] comes from [LibraryStoreV2] and
 * every interaction is a [LibraryEventV2].
 */
@Composable
fun LibraryPageV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onOpenReader: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val focusRequester = remember { FocusRequester() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(LIBRARY_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        when {
                            state.pendingRemovalId != null -> {
                                onEvent(LibraryEventV2.CancelRemove)
                                true
                            }

                            state.searchOpen -> {
                                onEvent(LibraryEventV2.SearchDismissed)
                                true
                            }

                            else -> false
                        }
                    }

                    Key.Slash -> {
                        if (!state.searchOpen) onEvent(LibraryEventV2.ToggleSearch)
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            LibraryHeaderV2(state, onEvent, onOpenReader)
            LibraryFilterRowV2(state, onEvent)
            val banner = state.bannerMessage
            if (banner != null) {
                LibraryInlineBannerV2(
                    message = banner,
                    onDismiss = { onEvent(LibraryEventV2.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isInitialLoading -> LibrarySkeletonV2()
                    state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                        title = "加载收藏失败",
                        message = state.errorMessage,
                        onRetry = { onEvent(LibraryEventV2.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    state.visibleItems.isEmpty() -> LibraryEmptyV2(state, onEvent)
                    else -> LibraryListV2(state, onEvent)
                }
            }
        }

        val pending = state.pendingRemovalId?.let(state::item)
        if (pending != null) {
            ThreadSheetScaffold(
                title = "移除收藏？",
                subtitle = pending.title,
                onDismiss = { onEvent(LibraryEventV2.CancelRemove) },
                dismissContentDescription = "取消移除",
                actions = {
                    ThreadButton(
                        onClick = { onEvent(LibraryEventV2.CancelRemove) },
                        text = "取消",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = { onEvent(LibraryEventV2.ConfirmRemove) },
                        text = "移除",
                        variant = ThreadButtonVariant.Destructive,
                        size = ThreadButtonSize.Compact,
                    )
                },
            ) {
                Text(
                    text = "收藏会从本机资料库移除，来源内容不会被删除。",
                    style = ThreadThemeV2.typography.uiBody,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.spacing.s6,
                        vertical = ThreadThemeV2.spacing.s4,
                    ),
                )
            }
        }
    }
}

@Composable
private fun LibraryHeaderV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
    onOpenReader: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window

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
                onValueChange = { onEvent(LibraryEventV2.SearchQueryChanged(it)) },
                onSearch = { onEvent(LibraryEventV2.SearchSubmitted) },
                placeholder = "搜索收藏",
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭搜索",
                onClick = { onEvent(LibraryEventV2.SearchDismissed) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null)
            }
        } else {
            Text(
                text = "资料库",
                style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
            )
            Text(
                text = "(${state.visibleItems.size})",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (onOpenReader != null) {
                ThreadIconButton(
                    contentDescription = "打开订阅",
                    onClick = onOpenReader,
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Icon(Icons.Outlined.DynamicFeed, contentDescription = null)
                }
            }
            ThreadIconButton(
                contentDescription = "搜索收藏",
                onClick = { onEvent(LibraryEventV2.ToggleSearch) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null)
            }
            ThreadIconButton(
                contentDescription = "刷新收藏",
                onClick = { onEvent(LibraryEventV2.Refresh) },
                loading = state.phase == LibraryLoadPhaseV2.Refreshing,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
    }
}

@Composable
private fun LibraryFilterRowV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    var tagMenuOpen by remember { mutableStateOf(false) }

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
            LibraryTypeV2.entries.forEach { type ->
                ThreadFilterChip(
                    label = type.label,
                    selected = state.type == type,
                    onClick = { onEvent(LibraryEventV2.SelectType(type)) },
                    count = if (type == LibraryTypeV2.All) {
                        state.items.size
                    } else {
                        state.items.count { it.type == type }
                    },
                )
            }
            ThreadPopoverMenu(
                expanded = tagMenuOpen,
                onDismissRequest = { tagMenuOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = (if (state.selectedTag == null) "✓ " else "   ") + "全部标签",
                            onClick = {
                                tagMenuOpen = false
                                onEvent(LibraryEventV2.SelectTag(null))
                            },
                        ),
                    )
                    if (state.knownTags.isNotEmpty()) add(ThreadPopoverEntryV2.Divider)
                    state.knownTags.forEach { tag ->
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = (if (tag == state.selectedTag) "✓ " else "   ") + tag,
                                onClick = {
                                    tagMenuOpen = false
                                    onEvent(LibraryEventV2.SelectTag(tag))
                                },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadChip(
                        label = (state.selectedTag ?: "全部标签") + " ▾",
                        onClick = { tagMenuOpen = true },
                        leadingIcon = {
                            ThreadBadgeDot(
                                tone = ThreadBadgeTone.Accent,
                                source = state.items.firstOrNull()?.source,
                            )
                        },
                    )
                },
            )
        }
        if (state.hasActiveFilters) {
            ThreadButton(
                onClick = { onEvent(LibraryEventV2.ClearFilters) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (state.type != LibraryTypeV2.All && state.visibleItems.isEmpty() && state.items.isNotEmpty()) {
            Text(
                text = "此类型暂无收藏",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun LibraryInlineBannerV2(
    message: String,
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
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

@Composable
private fun LibraryListV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        state.groupedItems.forEach { (type, rows) ->
            item(key = "section-${type.name}") {
                ThreadSectionHeader(
                    title = type.label,
                    count = rows.size.toString(),
                )
            }
            rows.forEach { item ->
                item(key = item.id) {
                    LibraryRowV2(item, state, onEvent)
                }
            }
        }
        item(key = "library-footer") {
            LibraryFooterV2(state, onEvent)
        }
    }
}

@Composable
private fun LibraryRowV2(
    item: LibraryItemV2,
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val typography = ThreadThemeV2.typography
    val meta = listOfNotNull(
        item.meta.takeIf { it.isNotBlank() },
        item.snippet.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")

    ThreadListRow(
        title = item.title,
        meta = meta,
        onClick = { onEvent(LibraryEventV2.ItemClicked(item.id)) },
        selected = state.selectedId == item.id,
        avatarName = item.title,
        avatarSource = item.source,
        badges = {
            ThreadBadge(text = item.type.label, tone = ThreadBadgeTone.Neutral)
            item.tags.take(2).forEach { tag -> ThreadTag(text = tag) }
        },
        trailing = {
            ThreadIconButton(
                contentDescription = "移除收藏",
                onClick = { onEvent(LibraryEventV2.RequestRemove(item.id)) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
            }
        },
        minHeight = 56.dp,
        contentDescription = "${item.type.label}: ${item.title}",
    )
}

@Composable
private fun LibraryFooterV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.nextOffset, state.phase) {
        if (state.nextOffset != null && state.phase == LibraryLoadPhaseV2.Ready) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(LibraryEventV2.LoadMore)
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
            state.phase == LibraryLoadPhaseV2.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.nextOffset != null -> Text(
                text = "继续滚动加载更多",
                style = typography.meta,
                color = colors.inkMuted,
            )

            state.items.isNotEmpty() -> Text(
                text = "没有更多收藏了",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun LibrarySkeletonV2() {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(5) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun LibraryEmptyV2(
    state: LibraryStateV2,
    onEvent: (LibraryEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReasonV2.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = if (filtered) {
            "当前筛选没有收藏；清除筛选后可查看全部。"
        } else {
            "在帖子或文章上点收藏，内容会出现在这里。"
        },
        primaryAction = {
            if (filtered && state.hasActiveFilters) {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.ClearFilters) },
                    text = "清除筛选",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(LibraryEventV2.Refresh) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
