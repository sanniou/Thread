package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2
import ai.saniou.thread.v2.dialect.FeedSortV2

/** Sort preferences are remembered per source, with `null` key meaning "all sources". */
private const val ALL_SOURCES_KEY = "*"

/**
 * Pure feed reducer. Every page transition is one call; effects are returned
 * rather than executed so tests can assert both halves.
 *
 * Filter/sort/tag/category/trend transitions live in `FeedReducerFiltersV2.kt`; row-level
 * ones in `FeedItemReducerV2.kt`; sheet and dismiss transitions in `FeedActionsReducerV2.kt`.
 */
object FeedReducerV2 {

    fun reduce(state: FeedStateV2, event: FeedEventV2): FeedReductionV2 = when (event) {
        is FeedEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is FeedEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is FeedEventV2.SelectFilter -> onSelectFilter(state, event.filter)
        is FeedEventV2.SelectSort -> onSelectSort(state, event.sort)
        is FeedEventV2.SelectPeriod -> onSelectPeriod(state, event.period)
        is FeedEventV2.SelectSubset -> onSelectSubset(state, event.subset)
        is FeedEventV2.SetTags -> onSetTags(state, event.tags)
        is FeedEventV2.SetMatchAllTags -> onSetMatchAllTags(state, event.enabled)
        is FeedEventV2.SelectCategory -> onSelectCategory(state, event.categoryId, event.categorySlug)
        is FeedEventV2.ToggleCategoryPin -> onToggleCategoryPin(state, event.categoryId)
        is FeedEventV2.MoveCategoryPin -> onMoveCategoryPin(state, event.categoryId, event.delta)
        is FeedEventV2.SelectTrendTab -> onSelectTrendTab(state, event.tabId)
        is FeedEventV2.SelectViewMode -> onSelectViewMode(state, event.mode)
        is FeedEventV2.SetColumnWidth -> onSetColumnWidth(state, event.widthDp)
        FeedEventV2.ToggleMultiColumn -> onToggleMultiColumn(state)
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
        FeedEventV2.MarkAllRead -> onMarkAllRead(state)
        is FeedEventV2.MarkAllReadFinished -> onMarkAllReadFinished(state, event.outcome)
        is FeedEventV2.MarkAllReadFailed -> onMarkAllReadFailed(state, event)
        is FeedEventV2.PreferencesSaveFailed -> onPreferencesSaveFailed(state, event)
        is FeedEventV2.NotInterested -> onNotInterested(state, event.id)
        is FeedEventV2.NotInterestedFailed -> onNotInterestedFailed(state, event)
        is FeedEventV2.UndoNotInterested -> onUndoNotInterested(state, event.id)
        is FeedEventV2.CopyLink -> onCopyLink(state, event.id)
        is FeedEventV2.Share -> onShare(state, event.id)
        is FeedEventV2.OpenChannel -> onOpenChannel(state, event)
        FeedEventV2.OpenTagSheet -> state.copy(sheet = FeedSheetV2.Tags).reduction()
        FeedEventV2.OpenCategorySheet -> state.copy(sheet = FeedSheetV2.Categories).reduction()
        FeedEventV2.OpenBlockSheet -> state.copy(sheet = FeedSheetV2.Blocked)
            .reduction(FeedEffectV2.LoadBlockRules)
        FeedEventV2.CloseSheet -> state.copy(sheet = null).reduction()
        is FeedEventV2.BlockRulesLoaded -> state.copy(blockRules = event.rules).reduction()
        is FeedEventV2.AddBlockKeyword -> onAddBlockKeyword(state, event.keyword)
        is FeedEventV2.RemoveBlockRule -> onRemoveBlockRule(state, event.id)
        is FeedEventV2.BlockRulesUpdated -> onBlockRulesUpdated(state, event)
        is FeedEventV2.RequestDismiss ->
            state.copy(sheet = FeedSheetV2.Dismiss(event.unreadOnly)).reduction()
        FeedEventV2.ConfirmDismiss -> onConfirmDismiss(state)
        FeedEventV2.DismissSucceeded -> onDismissSucceeded(state)
        is FeedEventV2.DismissFailed -> state.copy(
            sheet = null,
            dismissing = false,
        ).reduction(FeedEffectV2.Notify(event.message))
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
        FeedEventV2.ScrollToTop -> state.scrollToTop()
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
            preferences = event.preferences,
            supportsChannelNavigation = event.supportsChannelNavigation,
            // A scope whose tab the reloaded source no longer declares is not a read.
            trendTabId = state.trendTabId?.takeIf { id ->
                event.sources.firstOrNull { it.id == selected }?.trendTabs?.any { it.id == id } == true
            },
        ).withValidFilterAndSort()
        return if (state.phase == FeedLoadPhaseV2.Loading && state.items.isEmpty()) {
            next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
        } else {
            next.reduction()
        }
    }

    private fun onSelectSource(state: FeedStateV2, sourceId: String?): FeedReductionV2 {
        // Re-tapping the active scope is the “return to top” gesture; it must not reload.
        if (sourceId == state.selectedSourceId) return state.scrollToTop()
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
            // Trend scopes and category tabs belong to the previously scoped source.
            trendTabId = null,
            categoryId = null,
            categorySlug = null,
            selectionMode = false,
            selectedIds = emptySet(),
            menuItemId = null,
        ).restarting().withValidFilterAndSort()
        return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
    }

    private fun onSearchSubmitted(state: FeedStateV2): FeedReductionV2 {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            menuItemId = null,
        ).restarting()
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
        val cleared = next.restarting()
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
            val reset = state.restarting().copy(
                errorMessage = null,
                bannerMessage = "分页已过期，正在从第一页重新加载",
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

    /**
     * A view preference write failed.
     *
     * The layout on screen is optimistic, so it must go back to what the store actually holds.
     * Only reverted when [FeedEventV2.PreferencesSaveFailed.attempted] is still the value on
     * screen: a newer edit made while the failed write was in flight is the reader's latest
     * intent and must survive. The failure itself always reaches the toast.
     */
    private fun onPreferencesSaveFailed(
        state: FeedStateV2,
        event: FeedEventV2.PreferencesSaveFailed,
    ): FeedReductionV2 {
        val reverted = if (state.preferences == event.attempted) {
            state.copy(preferences = event.previous)
        } else {
            state
        }
        return reverted.reduction(
            FeedEffectV2.Notify(event.message ?: "视图设置未保存，已还原"),
        )
    }
}
