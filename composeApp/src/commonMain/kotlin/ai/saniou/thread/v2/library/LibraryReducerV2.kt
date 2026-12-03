package ai.saniou.thread.v2.library

/**
 * Pure Library reducer: filter/search/remove transitions only. Repository reads
 * and deletes are returned as [LibraryEffectV2] so tests can assert both halves.
 */
object LibraryReducerV2 {

    fun reduce(state: LibraryStateV2, event: LibraryEventV2): LibraryReductionV2 = when (event) {
        LibraryEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        LibraryEventV2.Retry -> reload(state.copy(errorMessage = null), state.items.isNotEmpty())
        LibraryEventV2.LoadMore -> onLoadMore(state)
        is LibraryEventV2.Loaded -> onLoaded(state, event)
        is LibraryEventV2.LoadFailed -> onLoadFailed(state, event)
        LibraryEventV2.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is LibraryEventV2.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        LibraryEventV2.SearchSubmitted -> onSearchSubmitted(state)
        LibraryEventV2.SearchDismissed -> onSearchDismissed(state)
        is LibraryEventV2.SelectType -> state.copy(type = event.type).reduction()
        is LibraryEventV2.SelectTag -> onSelectTag(state, event.tag)
        LibraryEventV2.ClearFilters -> onClearFilters(state)
        is LibraryEventV2.ItemClicked -> onItemClicked(state, event.id)
        is LibraryEventV2.RequestRemove -> onRequestRemove(state, event.id)
        LibraryEventV2.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        LibraryEventV2.ConfirmRemove -> onConfirmRemove(state)
        is LibraryEventV2.Removed -> onRemoved(state, event.id)
        is LibraryEventV2.RemoveFailed -> onRemoveFailed(state, event)
        LibraryEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
    }

    private fun reload(state: LibraryStateV2, keepRows: Boolean): LibraryReductionV2 {
        val next = state.copy(
            phase = if (keepRows) LibraryLoadPhaseV2.Refreshing else LibraryLoadPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(0), append = false))
    }

    private fun onLoadMore(state: LibraryStateV2): LibraryReductionV2 {
        val offset = state.nextOffset ?: return state.reduction()
        if (state.phase == LibraryLoadPhaseV2.Loading ||
            state.phase == LibraryLoadPhaseV2.Refreshing ||
            state.phase == LibraryLoadPhaseV2.LoadingMore
        ) {
            return state.reduction()
        }
        val next = state.copy(phase = LibraryLoadPhaseV2.LoadingMore)
        return next.reduction(LibraryEffectV2.Load(next.query(offset), append = true))
    }

    private fun onLoaded(state: LibraryStateV2, event: LibraryEventV2.Loaded): LibraryReductionV2 {
        val merged = if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            state.items + event.items.filter { known.add(it.id) }
        } else {
            event.items
        }
        val tags = (merged.flatMap { it.tags } + state.knownTags).distinct().sorted()
        val next = state.copy(
            items = merged,
            knownTags = tags,
            nextOffset = event.nextOffset,
            phase = LibraryLoadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            pendingRemovalId = state.pendingRemovalId?.takeIf { id -> merged.any { it.id == id } },
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: LibraryStateV2,
        event: LibraryEventV2.LoadFailed,
    ): LibraryReductionV2 {
        val isAppend = event.offset > 0
        val next = if (isAppend) {
            state.copy(phase = LibraryLoadPhaseV2.Ready, bannerMessage = event.message)
        } else {
            state.copy(
                phase = LibraryLoadPhaseV2.Ready,
                errorMessage = event.message.takeIf { state.items.isEmpty() },
                bannerMessage = event.message.takeIf { state.items.isNotEmpty() },
            )
        }
        return next.reduction()
    }

    private fun onSearchSubmitted(state: LibraryStateV2): LibraryReductionV2 {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextOffset = 0,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(0), append = false))
    }

    private fun onSearchDismissed(state: LibraryStateV2): LibraryReductionV2 {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(searchOpen = false, searchQuery = "", appliedQuery = "")
        if (!hadQuery) return next.reduction()
        val cleared = next.copy(
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextOffset = 0,
        )
        return cleared.reduction(LibraryEffectV2.Load(cleared.query(0), append = false))
    }

    private fun onSelectTag(state: LibraryStateV2, tag: String?): LibraryReductionV2 {
        if (tag == state.selectedTag) return state.reduction()
        val next = state.copy(
            selectedTag = tag,
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextOffset = 0,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(0), append = false))
    }

    private fun onClearFilters(state: LibraryStateV2): LibraryReductionV2 {
        if (!state.hasActiveFilters) return state.reduction()
        val next = state.copy(
            type = LibraryTypeV2.All,
            selectedTag = null,
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextOffset = 0,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(0), append = false))
    }

    private fun onItemClicked(state: LibraryStateV2, id: String): LibraryReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        return state.copy(selectedId = id, pendingRemovalId = null).reduction(
            LibraryEffectV2.OpenItem(item),
        )
    }

    private fun onRequestRemove(state: LibraryStateV2, id: String): LibraryReductionV2 {
        if (state.item(id) == null) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: LibraryStateV2): LibraryReductionV2 {
        val id = state.pendingRemovalId ?: return state.reduction()
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.copy(pendingRemovalId = null).reduction()
        val item = state.items[index]
        return state.copy(
            items = state.items.filterNot { it.id == id },
            pendingRemovalId = null,
            lastRemoved = RemovedLibraryItemV2(index, item),
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(LibraryEffectV2.RemoveBookmark(item))
    }

    private fun onRemoved(state: LibraryStateV2, id: String): LibraryReductionV2 {
        // Confirm already removed the row optimistically; this event only lands the
        // banner. A row can still be present if a refresh raced the delete.
        val next = state.copy(
            items = state.items.filterNot { it.id == id },
            bannerMessage = "已移除收藏",
        )
        return next.reduction()
    }

    private fun onRemoveFailed(
        state: LibraryStateV2,
        event: LibraryEventV2.RemoveFailed,
    ): LibraryReductionV2 {
        val removed = state.lastRemoved?.takeIf { it.item.id == event.id }
        val restored = if (removed != null && state.items.none { it.id == event.id }) {
            state.items.toMutableList().apply {
                add(removed.index.coerceIn(0, size), removed.item)
            }
        } else {
            state.items
        }
        return state.copy(
            items = restored,
            lastRemoved = null,
            pendingRemovalId = null,
            bannerMessage = event.message ?: "移除收藏失败，已恢复",
        ).reduction(LibraryEffectV2.Notify(event.message ?: "移除收藏失败，已恢复"))
    }
}

private fun LibraryStateV2.reduction(vararg effects: LibraryEffectV2): LibraryReductionV2 =
    LibraryReductionV2(this, effects.toList())
