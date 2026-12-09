package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.coreui.components.patterns.threadFocusReconcile
import ai.saniou.thread.feature.dialect.FeedSort

/** Sort preferences are remembered per source, with `null` key meaning "all sources". */
private const val ALL_SOURCES_KEY = "*"

/**
 * Pure feed reducer. Every page transition is one call; effects are returned
 * rather than executed so tests can assert both halves.
 *
 * Filter/sort/tag/category/trend transitions live in `FeedReducerFilters.kt`; row-level
 * ones in `FeedItemReducer.kt`; sheet and dismiss transitions in `FeedActionsReducer.kt`.
 */
object FeedReducer {

    fun reduce(state: FeedState, event: FeedEvent): FeedReduction = when (event) {
        is FeedEvent.SourcesLoaded -> onSourcesLoaded(state, event)
        is FeedEvent.SelectSource -> onSelectSource(state, event.sourceId)
        is FeedEvent.SelectFilter -> onSelectFilter(state, event.filter)
        is FeedEvent.SelectSort -> onSelectSort(state, event.sort)
        is FeedEvent.SelectPeriod -> onSelectPeriod(state, event.period)
        is FeedEvent.SelectSubset -> onSelectSubset(state, event.subset)
        is FeedEvent.SetTags -> onSetTags(state, event.tags)
        is FeedEvent.SetMatchAllTags -> onSetMatchAllTags(state, event.enabled)
        is FeedEvent.SelectCategory -> onSelectCategory(state, event.categoryId, event.categorySlug)
        is FeedEvent.ToggleCategoryPin -> onToggleCategoryPin(state, event.categoryId)
        is FeedEvent.MoveCategoryPin -> onMoveCategoryPin(state, event.categoryId, event.delta)
        is FeedEvent.SelectTrendTab -> onSelectTrendTab(state, event.tabId)
        is FeedEvent.SelectViewMode -> onSelectViewMode(state, event.mode)
        is FeedEvent.SetColumnWidth -> onSetColumnWidth(state, event.widthDp)
        FeedEvent.ToggleMultiColumn -> onToggleMultiColumn(state)
        FeedEvent.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is FeedEvent.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        FeedEvent.SearchSubmitted -> onSearchSubmitted(state)
        FeedEvent.SearchDismissed -> onSearchDismissed(state)
        FeedEvent.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        FeedEvent.Retry -> reload(state.clearErrors(), keepRows = state.items.isNotEmpty())
        FeedEvent.LoadMore -> onLoadMore(state)
        FeedEvent.RetryFailedSources -> onRetryFailedSources(state)
        is FeedEvent.SourcesRetried -> onSourcesRetried(state, event)
        is FeedEvent.SourceRetryFailed -> state.copy(
            retryingSourceIds = emptySet(),
            retryError = event.message,
        ).reduction()
        is FeedEvent.Loaded -> onLoaded(state, event)
        is FeedEvent.LoadFailed -> onLoadFailed(state, event)
        is FeedEvent.ItemClicked -> onItemClicked(state, event)
        is FeedEvent.ItemLongPressed -> onItemLongPressed(state, event.id)
        FeedEvent.DismissMenu -> state.copy(menuItemId = null).reduction()
        is FeedEvent.ToggleSaved -> onToggleSaved(state, event.id)
        is FeedEvent.SaveFailed -> onSaveFailed(state, event)
        is FeedEvent.ToggleRead -> onToggleRead(state, event.id)
        is FeedEvent.ReadFailed -> onReadFailed(state, event)
        FeedEvent.MarkAllRead -> onMarkAllRead(state)
        is FeedEvent.MarkAllReadFinished -> onMarkAllReadFinished(state, event.outcome)
        is FeedEvent.MarkAllReadFailed -> onMarkAllReadFailed(state, event)
        is FeedEvent.PreferencesSaveFailed -> onPreferencesSaveFailed(state, event)
        is FeedEvent.NotInterested -> onNotInterested(state, event.id)
        is FeedEvent.NotInterestedFailed -> onNotInterestedFailed(state, event)
        is FeedEvent.UndoNotInterested -> onUndoNotInterested(state, event.id)
        is FeedEvent.CopyLink -> onCopyLink(state, event.id)
        is FeedEvent.Share -> onShare(state, event.id)
        is FeedEvent.OpenChannel -> onOpenChannel(state, event)
        FeedEvent.OpenTagSheet -> state.copy(sheet = FeedSheet.Tags).reduction()
        FeedEvent.OpenCategorySheet -> state.copy(sheet = FeedSheet.Categories).reduction()
        FeedEvent.OpenBlockSheet -> state.copy(sheet = FeedSheet.Blocked)
            .reduction(FeedEffect.LoadBlockRules)
        FeedEvent.CloseSheet -> state.copy(sheet = null).reduction()
        is FeedEvent.BlockRulesLoaded -> state.copy(blockRules = event.rules).reduction()
        is FeedEvent.AddBlockKeyword -> onAddBlockKeyword(state, event.keyword)
        is FeedEvent.RemoveBlockRule -> onRemoveBlockRule(state, event.id)
        is FeedEvent.BlockRulesUpdated -> onBlockRulesUpdated(state, event)
        is FeedEvent.RequestDismiss ->
            state.copy(sheet = FeedSheet.Dismiss(event.unreadOnly)).reduction()
        FeedEvent.ConfirmDismiss -> onConfirmDismiss(state)
        FeedEvent.DismissSucceeded -> onDismissSucceeded(state)
        is FeedEvent.DismissFailed -> state.copy(
            sheet = null,
            dismissing = false,
        ).reduction(FeedEffect.Notify(event.message))
        FeedEvent.ToggleSelectionMode -> onToggleSelectionMode(state)
        FeedEvent.SelectAll -> state.copy(
            selectedIds = state.items.map { it.id }.toSet(),
            selectionMode = true,
            selectionAnchorId = state.items.firstOrNull()?.id,
        ).reduction()
        FeedEvent.ClearSelection -> state.copy(
            selectedIds = emptySet(),
            selectionMode = false,
            selectionAnchorId = null,
            menuItemId = null,
        ).reduction()
        is FeedEvent.ToggleSelected -> onToggleSelected(state, event.id)
        FeedEvent.FocusNext -> state.moveFocus(1)
        FeedEvent.FocusPrevious -> state.moveFocus(-1)
        FeedEvent.FocusFirst -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = false),
        ).reduction()
        FeedEvent.FocusLast -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = true),
        ).reduction()
        FeedEvent.OpenFocused -> {
            val id = state.focusedId ?: state.items.firstOrNull()?.id
            if (id == null) state.reduction() else onItemClicked(state, FeedEvent.ItemClicked(id))
        }
        FeedEvent.ScrollToTop -> state.scrollToTop()
        FeedEvent.ClearFilters -> onClearFilters(state)
        FeedEvent.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
            failuresDismissed = true,
            retryError = null,
        ).reduction()
        FeedEvent.MergeNewItems -> onMergeNewItems(state)
    }

    private fun onSourcesLoaded(
        state: FeedState,
        event: FeedEvent.SourcesLoaded,
    ): FeedReduction {
        val selected = state.selectedSourceId?.takeIf { id -> event.sources.any { it.id == id } }
        val next = state.copy(
            sources = event.sources,
            selectedSourceId = selected,
            preferences = event.preferences,
            supportsChannelNavigation = event.supportsChannelNavigation,
            // A scope whose tab the reloaded source no longer declares is not a read.
            trendTabId = state.trendTabId?.takeIf { id ->
                event.sources.firstOrNull { it.id == selected }?.trendTabs?.any { it.id == id } == true
            },
        ).withValidFilterAndSort()
        return if (state.phase == FeedLoadPhase.Loading && state.items.isEmpty()) {
            next.reduction(FeedEffect.Load(next.query(emptyMap()), append = false))
        } else {
            next.reduction()
        }
    }

    private fun onSelectSource(state: FeedState, sourceId: String?): FeedReduction {
        // Re-tapping the active scope is the “return to top” gesture; it must not reload.
        if (sourceId == state.selectedSourceId) return state.scrollToTop()
        val key = sourceId ?: ALL_SOURCES_KEY
        val restoredSort = state.sortBySource[key] ?: FeedSort.LatestActivity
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
            // Trend scopes and category tabs belong to the previously scoped source.
            trendTabId = null,
            categoryId = null,
            categorySlug = null,
            selectionMode = false,
            selectedIds = emptySet(),
            menuItemId = null,
        ).restarting().withValidFilterAndSort()
        return next.reduction(FeedEffect.Load(next.query(emptyMap()), append = false))
    }

    private fun onSearchSubmitted(state: FeedState): FeedReduction {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            menuItemId = null,
        ).restarting()
        return next.reduction(FeedEffect.Load(next.query(emptyMap()), append = false))
    }

    private fun onSearchDismissed(state: FeedState): FeedReduction {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
        ).clearingSourceFailures()
        if (!hadQuery) return next.reduction()
        val cleared = next.restarting()
        return cleared.reduction(FeedEffect.Load(cleared.query(emptyMap()), append = false))
    }

    private fun reload(state: FeedState, keepRows: Boolean): FeedReduction {
        val next = state.copy(
            phase = if (keepRows) FeedLoadPhase.Refreshing else FeedLoadPhase.Loading,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            menuItemId = null,
        ).clearingSourceFailures()
        return next.reduction(FeedEffect.Load(next.query(emptyMap()), append = false))
    }

    private fun onRetryFailedSources(state: FeedState): FeedReduction {
        val failedIds = state.sourceFailures.mapTo(linkedSetOf()) { it.sourceId }
        val busy = state.phase == FeedLoadPhase.Loading ||
            state.phase == FeedLoadPhase.Refreshing ||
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
        return next.reduction(FeedEffect.RetrySources(query, failedIds))
    }

    private fun onSourcesRetried(
        state: FeedState,
        event: FeedEvent.SourcesRetried,
    ): FeedReduction {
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
            phase = FeedLoadPhase.Ready,
        ).reduction()
    }

    private fun onLoadMore(state: FeedState): FeedReduction {
        if (!state.hasMore || state.phase == FeedLoadPhase.LoadingMore ||
            state.phase == FeedLoadPhase.Loading || state.phase == FeedLoadPhase.Refreshing
        ) {
            return state.reduction()
        }
        val next = state.copy(
            phase = FeedLoadPhase.LoadingMore,
            loadMoreError = null,
        )
        return next.reduction(FeedEffect.Load(next.query(), append = true))
    }

    private fun onLoaded(state: FeedState, event: FeedEvent.Loaded): FeedReduction {
        if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            val merged = state.items + event.items.filter { known.add(it.id) }
            return state.copy(
                items = merged,
                focusedId = threadFocusReconcile(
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
                phase = FeedLoadPhase.Ready,
                loadMoreError = null,
                sourceFailures = (state.sourceFailures + event.failures)
                    .distinctBy { it.sourceId },
            ).reduction()
        }

        // A refresh that finds new rows must not yank the reader: keep the current
        // rows and offer "N new items" until the user merges.
        val previousIds = state.items.mapTo(HashSet()) { it.id }
        val added = event.items.count { it.id !in previousIds }
        val showPill = state.items.isNotEmpty() && state.phase == FeedLoadPhase.Refreshing && added > 0
        val next = state.copy(
            items = if (showPill) state.items else event.items,
            focusedId = threadFocusReconcile(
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
            phase = FeedLoadPhase.Ready,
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

    private fun onLoadFailed(state: FeedState, event: FeedEvent.LoadFailed): FeedReduction {
        if (event.append && event.staleToken) {
            val reset = state.restarting().copy(
                errorMessage = null,
                bannerMessage = "分页已过期，正在从第一页重新加载",
            )
            return reset.reduction(FeedEffect.Load(reset.query(emptyMap()), append = false))
        }
        val next = when {
            event.append -> state.copy(
                phase = FeedLoadPhase.Ready,
                loadMoreError = event.message,
            )

            state.items.isEmpty() -> state.copy(
                phase = FeedLoadPhase.Ready,
                errorMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                bannerMessage = null,
            ).clearingSourceFailures()

            else -> state.copy(
                phase = FeedLoadPhase.Ready,
                bannerMessage = event.message,
                cached = event.offline,
                offline = event.offline,
                staleLabel = if (event.offline) "显示上次缓存的内容" else state.staleLabel,
            ).clearingSourceFailures()
        }
        return next.reduction()
    }

    private fun FeedState.moveFocus(delta: Int): FeedReduction = copy(
        focusedId = threadFocusMove(items.map { it.id }, focusedId, delta),
    ).reduction()

    /**
     * A view preference write failed.
     *
     * The layout on screen is optimistic, so it must go back to what the store actually holds.
     * Only reverted when [FeedEvent.PreferencesSaveFailed.attempted] is still the value on
     * screen: a newer edit made while the failed write was in flight is the reader's latest
     * intent and must survive. The failure itself always reaches the toast.
     */
    private fun onPreferencesSaveFailed(
        state: FeedState,
        event: FeedEvent.PreferencesSaveFailed,
    ): FeedReduction {
        val reverted = if (state.preferences == event.attempted) {
            state.copy(preferences = event.previous)
        } else {
            state
        }
        return reverted.reduction(
            FeedEffect.Notify(event.message ?: "视图设置未保存，已还原"),
        )
    }
}
