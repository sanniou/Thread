package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2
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
        is FeedEventV2.SelectPeriod -> onSelectPeriod(state, event.period)
        is FeedEventV2.SetTags -> onSetTags(state, event.tags)
        is FeedEventV2.SelectCategory -> onSelectCategory(state, event.categoryId, event.categorySlug)
        FeedEventV2.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is FeedEventV2.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        FeedEventV2.SearchSubmitted -> onSearchSubmitted(state)
        FeedEventV2.SearchDismissed -> onSearchDismissed(state)
        FeedEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        FeedEventV2.Retry -> reload(state.clearErrors(), keepRows = state.items.isNotEmpty())
        FeedEventV2.LoadMore -> onLoadMore(state)
        FeedEventV2.RetryFailedSources -> onRetryFailedSources(state)
        is FeedEventV2.SourcesRetried -> onSourcesRetried(state, event)
        is FeedEventV2.SourceRetryFailed -> state.copy(
            retryingSourceIds = emptySet(),
            retryError = event.message,
        ).reduction()
        is FeedEventV2.Loaded -> onLoaded(state, event)
        is FeedEventV2.LoadFailed -> onLoadFailed(state, event)
        is FeedEventV2.ItemClicked -> onItemClicked(state, event)
        is FeedEventV2.ItemLongPressed -> onItemLongPressed(state, event.id)
        FeedEventV2.DismissMenu -> state.copy(menuItemId = null).reduction()
        is FeedEventV2.ToggleSaved -> onToggleSaved(state, event.id)
        is FeedEventV2.SaveFailed -> onSaveFailed(state, event)
        is FeedEventV2.ToggleRead -> onToggleRead(state, event.id)
        is FeedEventV2.ReadFailed -> onReadFailed(state, event)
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
        FeedEventV2.FocusNext -> state.moveFocus(1)
        FeedEventV2.FocusPrevious -> state.moveFocus(-1)
        FeedEventV2.FocusFirst -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = false),
        ).reduction()
        FeedEventV2.FocusLast -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = true),
        ).reduction()
        FeedEventV2.OpenFocused -> {
            val id = state.focusedId ?: state.items.firstOrNull()?.id
            if (id == null) state.reduction() else onItemClicked(state, FeedEventV2.ItemClicked(id))
        }
        FeedEventV2.ClearFilters -> onClearFilters(state)
        FeedEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
            failuresDismissed = true,
            retryError = null,
        ).reduction()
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
            next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
        } else {
            next.reduction()
        }
    }

    private fun onSelectSource(state: FeedStateV2, sourceId: String?): FeedReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        val key = sourceId ?: ALL_SOURCES_KEY
        val restoredSort = state.sortBySource[key] ?: FeedSortV2.LatestActivity
        val supportsSearch = sourceId?.let { id ->
            state.sources.firstOrNull { it.id == id }?.capabilities?.supportsSearch
        } ?: state.sources.any { it.capabilities.supportsSearch }
        // A source without a search connector would fail every keyword read; drop
        // the query instead of sending a request the new scope cannot serve.
        val keepQuery = supportsSearch == true
        val next = state.copy(
            selectedSourceId = sourceId,
            sort = restoredSort,
            searchOpen = if (keepQuery) state.searchOpen else false,
            searchQuery = if (keepQuery) state.searchQuery else "",
            appliedQuery = if (keepQuery) state.appliedQuery else "",
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
            selectionMode = false,
            selectedIds = emptySet(),
            menuItemId = null,
        ).clearingSourceFailures().withValidFilterAndSort()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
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
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    private fun onSelectSort(state: FeedStateV2, sort: FeedSortV2): FeedReductionV2 {
        if (sort == state.sort || sort !in state.availableSorts) return state.reduction()
        val key = state.selectedSourceId ?: ALL_SOURCES_KEY
        val next = state.copy(
            sort = sort,
            sortBySource = state.sortBySource + (key to sort),
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    /**
     * `top` period. Only the period chip group that the source's capabilities advertise can
     * reach this, and `null` restores the site default; a repeat selection is a no-op.
     */
    private fun onSelectPeriod(state: FeedStateV2, period: String?): FeedReductionV2 {
        if (period == state.period) return state.reduction()
        val next = state.copy(
            period = period,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    /** Tag filter; an unchanged list is a no-op so a re-emitted chip does not restart paging. */
    private fun onSetTags(state: FeedStateV2, tags: List<String>): FeedReductionV2 {
        if (tags == state.tags) return state.reduction()
        val next = state.copy(
            tags = tags,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    /**
     * Category scope. A path-based category feed needs the slug as well as the id: with the id
     * alone the connector falls back to `/c/{id}.json`, which is the category default view and
     * drops the read filter. Selecting a category therefore clears both, and a null id clears
     * the slug with it.
     */
    private fun onSelectCategory(
        state: FeedStateV2,
        categoryId: String?,
        categorySlug: String?,
    ): FeedReductionV2 {
        if (categoryId == state.categoryId && categorySlug == state.categorySlug) {
            return state.reduction()
        }
        val next = state.copy(
            categoryId = categoryId,
            categorySlug = categorySlug?.takeIf { categoryId != null },
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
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
            period = null,
            tags = emptyList(),
            categoryId = null,
            categorySlug = null,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
            menuItemId = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    private fun onSearchSubmitted(state: FeedStateV2): FeedReductionV2 {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = true,
            totalItems = null,
            totalPages = null,
            menuItemId = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    private fun onSearchDismissed(state: FeedStateV2): FeedReductionV2 {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
        ).clearingSourceFailures()
        if (!hadQuery) return next.reduction()
        val cleared = next.copy(
            items = emptyList(),
            phase = FeedLoadPhaseV2.Loading,
            sourceTokens = emptyMap(),
            totalItems = null,
            totalPages = null,
        )
        return cleared.reduction(FeedEffectV2.Load(cleared.query(emptyMap()), append = false))
    }

    private fun reload(state: FeedStateV2, keepRows: Boolean): FeedReductionV2 {
        val next = state.copy(
            phase = if (keepRows) FeedLoadPhaseV2.Refreshing else FeedLoadPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            menuItemId = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    private fun onRetryFailedSources(state: FeedStateV2): FeedReductionV2 {
        val failedIds = state.sourceFailures.mapTo(linkedSetOf()) { it.sourceId }
        val busy = state.phase == FeedLoadPhaseV2.Loading ||
            state.phase == FeedLoadPhaseV2.Refreshing ||
            state.retryingSourceIds.isNotEmpty()
        if (failedIds.isEmpty() || busy) return state.reduction()
        val next = state.copy(
            failuresDismissed = false,
            retryingSourceIds = failedIds,
            retryError = null,
        )
        // The failed ids are authoritative; keeping a single-source scope would
        // intersect with them and could retry nothing.
        val query = state.query(state.sourceTokens).copy(sourceId = null)
        return next.reduction(FeedEffectV2.RetrySources(query, failedIds))
    }

    private fun onSourcesRetried(
        state: FeedStateV2,
        event: FeedEventV2.SourcesRetried,
    ): FeedReductionV2 {
        val known = state.items.mapTo(HashSet()) { it.id }
        val merged = state.items + event.items.filter { known.add(it.id) }
        val remaining = (state.sourceFailures.filterNot { it.sourceId in event.sourceIds } +
            event.failures).distinctBy { it.sourceId }
        return state.copy(
            items = merged,
            // Retried sources replace their old token, including dropping it when the
            // retry reached the last page; only untouched sources keep their token.
            sourceTokens = state.sourceTokens - event.sourceIds + event.tokens,
            sourceFailures = remaining,
            hasMore = state.hasMore || event.hasMore,
            retryingSourceIds = state.retryingSourceIds - event.sourceIds,
            retryError = null,
            phase = FeedLoadPhaseV2.Ready,
        ).reduction()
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
        return next.reduction(FeedEffectV2.Load(next.query(), append = true))
    }

    private fun onLoaded(state: FeedStateV2, event: FeedEventV2.Loaded): FeedReductionV2 {
        if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            val merged = state.items + event.items.filter { known.add(it.id) }
            return state.copy(
                items = merged,
                focusedId = threadFocusReconcileV2(
                    merged.map { it.id },
                    state.focusedId,
                    state.items.indexOfFirst { it.id == state.focusedId },
                ),
                sourceTokens = event.tokens,
                hasMore = event.hasMore,
                totalItems = event.totalItems,
                totalPages = event.totalPages,
                hiddenByFilter = event.hiddenByFilter,
                cached = event.cached,
                offline = false,
                staleLabel = event.staleLabel,
                phase = FeedLoadPhaseV2.Ready,
                loadMoreError = null,
                sourceFailures = (state.sourceFailures + event.failures)
                    .distinctBy { it.sourceId },
            ).reduction()
        }

        // A refresh that finds new rows must not yank the reader: keep the current
        // rows and offer "N new items" until the user merges.
        val previousIds = state.items.mapTo(HashSet()) { it.id }
        val added = event.items.count { it.id !in previousIds }
        val showPill = state.items.isNotEmpty() && state.phase == FeedLoadPhaseV2.Refreshing && added > 0
        val next = state.copy(
            items = if (showPill) state.items else event.items,
            focusedId = threadFocusReconcileV2(
                (if (showPill) state.items else event.items).map { it.id },
                state.focusedId,
                state.items.indexOfFirst { it.id == state.focusedId },
            ),
            pendingItems = if (showPill) event.items else null,
            newItems = if (showPill) added else 0,
            sourceTokens = event.tokens,
            hasMore = event.hasMore,
            totalItems = event.totalItems,
            totalPages = event.totalPages,
            hiddenByFilter = event.hiddenByFilter,
            cached = event.cached,
            offline = false,
            staleLabel = event.staleLabel,
            phase = FeedLoadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            sourceFailures = event.failures,
            failuresDismissed = false,
            retryingSourceIds = emptySet(),
            retryError = null,
        )
        return next.reduction()
    }

    private fun onLoadFailed(state: FeedStateV2, event: FeedEventV2.LoadFailed): FeedReductionV2 {
        if (event.append && event.staleToken) {
            val reset = state.copy(
                items = emptyList(),
                sourceTokens = emptyMap(),
                hasMore = true,
                totalItems = null,
                totalPages = null,
                phase = FeedLoadPhaseV2.Loading,
                errorMessage = null,
                bannerMessage = "分页已过期，正在从第一页重新加载",
                loadMoreError = null,
            )
            return reset.reduction(FeedEffectV2.Load(reset.query(emptyMap()), append = false))
        }
        val next = when {
            event.append -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                loadMoreError = event.message,
            )

            state.items.isEmpty() -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                errorMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                bannerMessage = null,
            ).clearingSourceFailures()

            else -> state.copy(
                phase = FeedLoadPhaseV2.Ready,
                bannerMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                staleLabel = if (event.offline) "显示上次缓存的内容" else state.staleLabel,
            ).clearingSourceFailures()
        }
        return next.reduction()
    }

    private fun FeedStateV2.moveFocus(delta: Int): FeedReductionV2 = copy(
        focusedId = threadFocusMoveV2(items.map { it.id }, focusedId, delta),
    ).reduction()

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
    ).clearingSourceFailures()

    private fun FeedStateV2.clearingSourceFailures(): FeedStateV2 = copy(
        sourceFailures = emptyList(),
        failuresDismissed = false,
        retryingSourceIds = emptySet(),
        retryError = null,
    )
}
