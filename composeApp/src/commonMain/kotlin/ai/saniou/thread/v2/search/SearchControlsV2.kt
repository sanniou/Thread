package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Toolbar + scope + ordering controls for the Search page.
 *
 * Every control is derived from a declared capability, never from a hardcoded source
 * list: the sort row renders only when the scope declares more than one sort, the mode
 * row only when more than one mode is actually servable, and the filter entry only when
 * the scope has at least one advanced axis. That is what keeps `search.sort`,
 * `search.advanced` and `search.semantic` honest — an unsupported control does not exist
 * rather than existing and doing nothing.
 */
@Composable
internal fun SearchToolbarV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
    onBack: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadIconButton(
            contentDescription = "返回",
            onClick = onBack,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "‹", style = typography.sectionTitle, color = colors.ink)
        }
        ThreadSearchField(
            value = state.query,
            onValueChange = { onEvent(SearchEventV2.QueryChanged(it)) },
            onSearch = { onEvent(SearchEventV2.Submit) },
            modifier = Modifier.weight(1f),
            placeholder = "搜索帖子、回复或用户",
            clearContentDescription = "清除",
            focusRequester = focusRequester,
        )
        ThreadButton(
            onClick = { onEvent(SearchEventV2.Submit) },
            text = "搜索",
            size = ThreadButtonSize.Compact,
        )
    }
}

@Composable
internal fun SearchScopeRowV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5)
            .testTag("v2-search-scope"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadFilterChip(
            label = "全部来源",
            selected = state.selectedSourceId == null,
            onClick = { onEvent(SearchEventV2.SelectSource(null)) },
        )
        state.sources.forEach { source ->
            ThreadFilterChip(
                label = if (source.localOnly) "${source.name}·本地" else source.name,
                selected = state.selectedSourceId == source.id,
                onClick = { onEvent(SearchEventV2.SelectSource(source.id)) },
                leadingIcon = {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = source.accent)
                },
            )
        }
    }
}

/**
 * Ordering, mode and filter entry, on one scrollable row.
 *
 * The jump offer sits here too: a purely numeric query produces
 * [SearchStateV2.jumpOffer], and accepting it is a real navigation (thread or floor),
 * not a search request.
 */
@Composable
internal fun SearchControlsRowV2(
    state: SearchStateV2,
    onEvent: (SearchEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val sorts = state.availableSorts
    val modes = state.availableModes
    val offer = state.jumpOffer
    if (sorts.size <= 1 && modes.size <= 1 && !state.showsAdvancedEntry && offer == null) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5)
            .testTag("v2-search-controls"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        offer?.let {
            ThreadFilterChip(
                label = "跳转到 No.${it.floor}",
                selected = false,
                onClick = { onEvent(SearchEventV2.ActivateJump) },
            )
        }
        if (sorts.size > 1) {
            sorts.forEach { sort ->
                ThreadFilterChip(
                    label = sort.label,
                    selected = state.sort == sort,
                    onClick = { onEvent(SearchEventV2.SelectSort(sort)) },
                )
            }
        }
        if (modes.size > 1) {
            modes.forEach { mode ->
                ThreadFilterChip(
                    label = mode.searchModeLabelV2(),
                    selected = state.mode == mode,
                    onClick = { onEvent(SearchEventV2.SelectMode(mode)) },
                )
            }
        }
        if (state.showsAdvancedEntry) {
            ThreadFilterChip(
                label = state.activeFilterCount.takeIf { it > 0 }
                    ?.let { "筛选 $it" }
                    ?: "筛选",
                selected = state.filtersOpen || state.activeFilterCount > 0,
                onClick = { onEvent(SearchEventV2.ToggleFilters) },
            )
        }
    }
}

internal fun SearchMode.searchModeLabelV2(): String = when (this) {
    SearchMode.Remote -> "远程"
    SearchMode.Local -> "本地缓存"
    SearchMode.Semantic -> "语义"
}

/**
 * Banner, issues and footer. Kept together because all three are one-line status strips
 * that share the same rhythm and are rendered between rows and the list edge.
 */
@Composable
internal fun SearchBannerV2(message: String, onDismiss: () -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.meta,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "×", style = typography.label, color = colors.inkMuted)
        }
    }
}

@Composable
internal fun SearchIssuesV2(
    state: SearchStateV2,
    message: String,
    onEvent: (SearchEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val failed = state.failedIssues.isNotEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (failed) colors.warnSoft else colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.meta,
            color = if (failed) colors.warn else colors.inkMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (failed) {
            ThreadButton(
                onClick = { onEvent(SearchEventV2.Retry) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun SearchFooterV2(state: SearchStateV2, onEvent: (SearchEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.isLoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.currentHasMore -> ThreadButton(
                onClick = { onEvent(SearchEventV2.LoadMore) },
                text = "加载更多",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
            )

            else -> Text("没有更多了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

internal fun searchIssuesMessageV2(state: SearchStateV2): String? {
    if (state.issues.isEmpty()) return null
    val parts = buildList {
        if (state.failedIssues.isNotEmpty()) {
            add(
                "${state.failedIssues.size} 个来源搜索失败：" +
                    state.failedIssues.joinToString("、") { it.sourceName },
            )
        }
        if (state.unsupportedIssues.isNotEmpty()) {
            add(
                "${state.unsupportedIssues.size} 个来源不支持搜索：" +
                    state.unsupportedIssues.joinToString("、") { it.sourceName },
            )
        }
    }
    return parts.joinToString(" · ")
}

/** Keyboard: Up/Down select, Enter opens/submits, Esc dismisses then leaves. */
internal fun searchKeyV2(
    state: SearchStateV2,
    event: androidx.compose.ui.input.key.KeyEvent,
    onEvent: (SearchEventV2) -> Unit,
    onBack: () -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionDown -> {
            onEvent(SearchEventV2.MoveSelection(1))
            true
        }

        Key.DirectionUp -> {
            onEvent(SearchEventV2.MoveSelection(-1))
            true
        }

        Key.Enter, Key.NumPadEnter -> {
            val row = state.selectedRow
            if (row != null) {
                onEvent(SearchEventV2.ActivateRow(row))
            } else {
                onEvent(SearchEventV2.Submit)
            }
            true
        }

        Key.Escape -> {
            when {
                state.suggestions.isNotEmpty() -> onEvent(SearchEventV2.DismissSuggestions)
                state.filtersOpen -> onEvent(SearchEventV2.ToggleFilters)
                state.selectedIndex >= 0 -> onEvent(SearchEventV2.ClearSelection)
                state.query.isNotEmpty() -> onEvent(SearchEventV2.ClearQuery)
                else -> onBack()
            }
            true
        }

        else -> false
    }
}
