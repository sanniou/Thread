package ai.saniou.thread.v2.feed

import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2

/** Sort preferences are remembered per source, with `null` key meaning "all sources". */
private const val ALL_SOURCES_KEY = "*"

/**
 * Pure feed reducer. Every page transition is one call; effects are returned
 * rather than executed so tests can assert both halves.
 */
object FeedReducerV2 {

    fun reduce(state: FeedStateV2, event: FeedEventV2): FeedReductionV2 = when (event) {
        is FeedEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is FeedEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is FeedEventV2.SelectFilter -> onSelectFilter(state, event.filter)
        is FeedEventV2.SelectSort -> onSelectSort(state, event.sort)
        FeedEventV2.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is FeedEventV2.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        FeedEventV2.SearchSubmitted -> onSearchSubmitted(state)
        FeedEventV2.SearchDismissed -> onSearchDismissed(state)
        FeedEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        FeedEventV2.Retry -> reload(state.clearErrors(), keepRows = state.items.isNotEmpty())
        FeedEventV2.LoadMore -> onLoadMore(state)
        is FeedEventV2.Loaded -> onLoaded(state, event)
        is FeedEventV2.LoadFailed -> onLoadFailed(state, event)
        is FeedEventV2.ItemClicked -> onItemClicked(state, event)
        is FeedEventV2.ItemLongPressed -> onItemLongPressed(state, event.id)
        FeedEventV2.DismissMenu -> state.copy(menuItemId = null).reduction()
        is FeedEventV2.ToggleSaved -> onToggleSaved(state, event.id)
        is FeedEventV2.SaveFailed -> onSaveFailed(state, event)
        is FeedEventV2.ToggleRead -> onToggleRead(state, event.id)
        FeedEventV2.MarkAllRead -> state.copy(
            items = state.items.map { it.copy(unread = false, visited = true) },
        ).reduction()
        is FeedEventV2.NotInterested -> onNotInterested(state, event.id)
        is FeedEventV2.NotInterestedFailed -> onNotInterestedFailed(state, event)
        is FeedEventV2.UndoNotInterested -> onUndoNotInterested(state, event.id)
        is FeedEventV2.CopyLink -> onCopyLink(state, event.id)
        is FeedEventV2.Share -> onShare(state, event.id)
        FeedEventV2.ToggleSelectionMode -> onToggleSelectionMode(state)
        FeedEventV2.SelectAll -> state.copy(
            selectedIds = state.items.map { it.id }.toSet(),
            selectionMode = true,
            selectionAnchorId = state.items.firstOrNull()?.id,
        ).reduction()
        FeedEventV2.ClearSelection -> state.copy(
            selectedIds = emptySet(),
            selectionMode = false,
            selectionAnchorId = null,
            menuItemId = null,
        ).reduction()
        is FeedEventV2.ToggleSelected -> onToggleSelected(state, event.id)
        FeedEventV2.ClearFilters -> onClearFilters(state)
        FeedEventV2.DismissBanner -> state.copy(bannerMessage = null, loadMoreError = null).reduction()
        FeedEventV2.MergeNewItems -> onMergeNewItems(state)
    }

    private fun onSourcesLoaded(
        state: FeedStateV2,
        event: FeedEventV2.SourcesLoaded,
    ): FeedReductionV2 {
        val selected = state.selectedSourceId?.takeIf { id -> event.sources.any { it.id == id } }
        val next = state.copy(
            sources = event.sources,
            selectedSourceId = selected,
        ).withValidFilterAndSort()
        return if (state.phase == FeedLoadPhaseV2.Loading && state.items.isEmpty()) {
            next.reduction(FeedEffectV2.Load(next.query(0), append = false))
        } else {
            next.reduction()
        }
    }

    private fun onSelectSource(state: FeedStateV2, sourceId: String?): FeedReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        val key = sourceId ?: ALL_SOURCES_KEY
        val restoredSort = state.sortBySource[key] ?: FeedSortV2.LatestActivity
        val next = state.copy(
            selectedSourceId = sourceId,
            sort = restoredSort,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
            hasMore = true,
            selectionMode = false,
            selectedIds = emptySet(),
            menuItemId = null,
        ).withValidFilterAndSort()
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onSelectFilter(
        state: FeedStateV2,
        filter: FeedFilterKindV2,
    ): FeedReductionV2 {
        if (filter == state.filter) return state.reduction()
        // A capability the active source does not advertise removes the chip entirely,
        // so an event for it can only come from stale UI: ignore instead of lying.
        if (filter !in state.availableFilters) return state.reduction()
        val next = state.copy(
            filter = filter,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
            hasMore = true,
        )
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onSelectSort(state: FeedStateV2, sort: FeedSortV2): FeedReductionV2 {
        if (sort == state.sort || sort !in state.availableSorts) return state.reduction()
        val key = state.selectedSourceId ?: ALL_SOURCES_KEY
        val next = state.copy(
            sort = sort,
            sortBySource = state.sortBySource + (key to sort),
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
            hasMore = true,
        )
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onClearFilters(state: FeedStateV2): FeedReductionV2 {
        if (!state.hasActiveFilters) return state.reduction()
        val next = state.copy(
            selectedSourceId = null,
            filter = FeedFilterKindV2.Latest,
            sort = FeedSortV2.LatestActivity,
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
            hasMore = true,
            menuItemId = null,
        )
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onSearchSubmitted(state: FeedStateV2): FeedReductionV2 {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
            hasMore = true,
            menuItemId = null,
        )
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onSearchDismissed(state: FeedStateV2): FeedReductionV2 {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
        )
        if (!hadQuery) return next.reduction()
        val cleared = next.copy(
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            page = 0,
        )
        return cleared.reduction(FeedEffectV2.Load(cleared.query(0), append = false))
    }

    private fun reload(state: FeedStateV2, keepRows: Boolean): FeedReductionV2 {
        val next = state.copy(
            phase = if (keepRows) FeedLoadPhaseV2.Refreshing else FeedLoadPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            menuItemId = null,
        )
        return next.reduction(FeedEffectV2.Load(next.query(0), append = false))
    }

    private fun onLoadMore(state: FeedStateV2): FeedReductionV2 {
        if (!state.hasMore || state.phase == FeedLoadPhaseV2.LoadingMore ||
            state.phase == FeedLoadPhaseV2.Loading || state.phase == FeedLoadPhaseV2.Refreshing
        ) {
            return state.reduction()
        }
        val next = state.copy(
            phase = FeedLoadPhaseV2.LoadingMore,
            loadMoreError = null,
        )
        return next.reduction(FeedEffectV2.Load(next.query(next.page + 1), append = true))
    }

    private fun onLoaded(state: FeedStateV2, event: FeedEventV2.Loaded): FeedReductionV2 {
        val isAppend = event.page > 0
        if (isAppend) {
            val known = state.items.mapTo(HashSet()) { it.id }
            val merged = state.items + event.items.filter { known.add(it.id) }
            return state.copy(
                items = merged,
                page = event.page,
                hasMore = event.hasMore,
                hiddenByFilter = event.hiddenByFilter,
                cached = event.cached,
                offline = false,
                staleLabel = event.staleLabel,
                phase = FeedLoadPhaseV2.Ready,
                loadMoreError = null,
            ).reduction()
        }

        // A refresh that finds new rows must not yank the reader: keep the current
        // rows and offer "N new items" until the user merges.
        val previousIds = state.items.mapTo(HashSet()) { it.id }
        val added = event.items.count { it.id !in previousIds }
        val showPill = state.items.isNotEmpty() && state.phase == FeedLoadPhaseV2.Refreshing && added > 0
        val next = state.copy(
            items = if (showPill) state.items else event.items,
            pendingItems = if (showPill) event.items else null,
            newItems = if (showPill) added else 0,
            page = event.page,
            hasMore = event.hasMore,
            hiddenByFilter = event.hiddenByFilter,
            cached = event.cached,
            offline = false,
            staleLabel = event.staleLabel,
            phase = FeedLoadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
        )
        return next.reduction()
    }

    private fun onLoadFailed(state: FeedStateV2, event: FeedEventV2.LoadFailed): FeedReductionV2 {
        val isAppend = event.page > 0
        val next = when {
            isAppend -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                loadMoreError = event.message,
            )

            state.items.isEmpty() -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                errorMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                bannerMessage = null,
            )

            else -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                bannerMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                staleLabel = if (event.offline) "显示上次缓存的内容" else state.staleLabel,
            )
        }
        return next.reduction()
    }

    private fun onItemClicked(state: FeedStateV2, event: FeedEventV2.ItemClicked): FeedReductionV2 {
        if (!state.selectionMode) {
            val item = state.item(event.id) ?: return state.reduction()
            return state.reduction(FeedEffectV2.OpenItem(item))
        }
        val anchor = state.selectionAnchorId
        val selected = when {
            event.range && anchor != null -> rangeSelection(state, anchor, event.id)
            else -> state.selectedIds.toggle(event.id)
        }
        return state.copy(
            selectedIds = selected,
            selectionAnchorId = if (event.range) anchor else event.id,
        ).reduction()
    }

    private fun onItemLongPressed(state: FeedStateV2, id: String): FeedReductionV2 {
        if (state.item(id) == null) return state.reduction()
        return state.copy(menuItemId = id).reduction()
    }

    private fun onToggleSaved(state: FeedStateV2, id: String): FeedReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        val saved = !item.saved
        val updated = item.copy(saved = saved)
        val next = state.copy(items = state.items.replaced(updated), menuItemId = null)
        return next.reduction(
            FeedEffectV2.PersistSaved(updated, saved),
            FeedEffectV2.Notify(if (saved) "已收藏" else "已取消收藏"),
        )
    }

    private fun onSaveFailed(state: FeedStateV2, event: FeedEventV2.SaveFailed): FeedReductionV2 {
        val item = state.item(event.id) ?: return state.reduction()
        val reverted = item.copy(saved = !item.saved)
        return state.copy(items = state.items.replaced(reverted)).reduction(
            FeedEffectV2.Notify(event.message ?: "收藏失败，已还原"),
        )
    }

    private fun onToggleRead(state: FeedStateV2, id: String): FeedReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        val read = item.unread
        val updated = item.copy(unread = !read, visited = read)
        val next = state.copy(items = state.items.replaced(updated), menuItemId = null)
        return next.reduction(FeedEffectV2.PersistRead(updated, read))
    }

    private fun onNotInterested(state: FeedStateV2, id: String): FeedReductionV2 {
        if (!state.dialect.supportsNotInterested) return state.reduction()
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.reduction()
        val hidden = state.items[index]
        val next = state.copy(
            items = state.items.filterNot { it.id == id },
            hiddenItems = state.hiddenItems + HiddenFeedItemV2(index, hidden),
            hiddenByFilter = state.hiddenByFilter + 1,
            selectedIds = state.selectedIds - id,
            menuItemId = null,
        )
        return next.reduction(
            FeedEffectV2.PersistNotInterested(hidden),
            FeedEffectV2.Notify("已隐藏该条", undoItemId = id),
        )
    }

    private fun onNotInterestedFailed(
        state: FeedStateV2,
        event: FeedEventV2.NotInterestedFailed,
    ): FeedReductionV2 {
        val hidden = state.hiddenItems.lastOrNull { it.item.id == event.id }
            ?: return state.reduction(FeedEffectV2.Notify(event.message ?: "操作失败"))
        return state.copy(
            items = state.items.insertAt(hidden.index, hidden.item),
            hiddenItems = state.hiddenItems.filterNot { it.item.id == event.id },
            hiddenByFilter = (state.hiddenByFilter - 1).coerceAtLeast(0),
        ).reduction(FeedEffectV2.Notify(event.message ?: "操作失败，已恢复"))
    }

    private fun onUndoNotInterested(state: FeedStateV2, id: String): FeedReductionV2 {
        val hidden = state.hiddenItems.lastOrNull { it.item.id == id }
            ?: return state.reduction()
        return state.copy(
            items = state.items.insertAt(hidden.index, hidden.item),
            hiddenItems = state.hiddenItems.filterNot { it.item.id == id },
            hiddenByFilter = (state.hiddenByFilter - 1).coerceAtLeast(0),
        ).reduction(FeedEffectV2.Notify("已恢复"))
    }

    private fun onCopyLink(state: FeedStateV2, id: String): FeedReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.link.isBlank()) return state.reduction()
        return state.copy(menuItemId = null).reduction(
            FeedEffectV2.CopyToClipboard(item.link),
            FeedEffectV2.Notify("链接已复制"),
        )
    }

    private fun onShare(state: FeedStateV2, id: String): FeedReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.link.isBlank()) return state.reduction()
        return state.copy(menuItemId = null).reduction(
            FeedEffectV2.ShareItem(item.title, item.link),
        )
    }

    private fun onToggleSelectionMode(state: FeedStateV2): FeedReductionV2 {
        if (state.selectionMode) {
            return state.copy(
                selectionMode = false,
                selectedIds = emptySet(),
                selectionAnchorId = null,
                menuItemId = null,
            ).reduction()
        }
        return state.copy(
            selectionMode = true,
            selectedIds = emptySet(),
            selectionAnchorId = null,
            menuItemId = null,
        ).reduction()
    }

    private fun onToggleSelected(state: FeedStateV2, id: String): FeedReductionV2 {
        if (state.item(id) == null) return state.reduction()
        val selected = state.selectedIds.toggle(id)
        return state.copy(
            selectionMode = selected.isNotEmpty() || state.selectionMode,
            selectedIds = selected,
            selectionAnchorId = id,
        ).reduction()
    }

    private fun onMergeNewItems(state: FeedStateV2): FeedReductionV2 {
        val pending = state.pendingItems ?: return state.reduction()
        return state.copy(
            items = pending,
            pendingItems = null,
            newItems = 0,
        ).reduction(FeedEffectV2.ScrollToTop)
    }

    private fun rangeSelection(state: FeedStateV2, anchorId: String, targetId: String): Set<String> {
        val from = state.items.indexOfFirst { it.id == anchorId }
        val to = state.items.indexOfFirst { it.id == targetId }
        if (from < 0 || to < 0) return state.selectedIds.toggle(targetId)
        val range = if (from <= to) from..to else to..from
        return state.selectedIds + range.map { state.items[it].id }
    }

    private fun FeedStateV2.withValidFilterAndSort(): FeedStateV2 {
        val filters = availableFilters
        val sorts = availableSorts
        return copy(
            filter = if (filter in filters) filter else filters.first(),
            sort = if (sort in sorts) sort else sorts.first(),
        )
    }

    private fun FeedStateV2.clearErrors(): FeedStateV2 = copy(
        errorMessage = null,
        bannerMessage = null,
        loadMoreError = null,
    )
}

private fun FeedStateV2.reduction(vararg effects: FeedEffectV2): FeedReductionV2 =
    FeedReductionV2(this, effects.toList())

private fun Set<String>.toggle(id: String): Set<String> =
    if (id in this) this - id else this + id

private fun List<FeedItemV2>.replaced(item: FeedItemV2): List<FeedItemV2> =
    map { if (it.id == item.id) item else it }

private fun List<FeedItemV2>.insertAt(index: Int, item: FeedItemV2): List<FeedItemV2> {
    if (any { it.id == item.id }) return this
    val target = index.coerceIn(0, size)
    return toMutableList().apply { add(target, item) }
}
