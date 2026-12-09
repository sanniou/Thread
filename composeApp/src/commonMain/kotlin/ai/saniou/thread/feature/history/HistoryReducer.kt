package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure History reducer: filter/search transitions, keyset page merges, row
 * selection, remove-one and clear-all.
 *
 * No coroutines, no repository, no Compose, no clock: repository work is returned
 * as [HistoryEffect] so tests assert both halves of every transition.
 */
object HistoryReducer {

    fun reduce(state: HistoryState, event: HistoryEvent): HistoryReduction = when (event) {
        HistoryEvent.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        HistoryEvent.Retry -> onRetry(state)
        HistoryEvent.LoadMore -> onLoadMore(state)
        is HistoryEvent.Loaded -> onLoaded(state, event)
        is HistoryEvent.LoadFailed -> onLoadFailed(state, event)
        is HistoryEvent.SelectFilter -> onSelectFilter(state, event.filter)
        is HistoryEvent.RowClicked -> onRowClicked(state, event.id)
        HistoryEvent.ClearSelection -> state.copy(selectedId = null).reduction()
        is HistoryEvent.RequestRemove -> onRequestRemove(state, event.id)
        HistoryEvent.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        HistoryEvent.ConfirmRemove -> onConfirmRemove(state)
        is HistoryEvent.Removed -> onRemoved(state, event.id)
        is HistoryEvent.RemoveFailed -> onRemoveFailed(state, event)
        HistoryEvent.RequestClear -> state.copy(clearConfirmOpen = true).reduction()
        HistoryEvent.CancelClear -> state.copy(clearConfirmOpen = false).reduction()
        HistoryEvent.ConfirmClear -> onConfirmClear(state)
        HistoryEvent.Cleared -> onCleared(state)
        is HistoryEvent.ClearFailed -> onClearFailed(state, event)
        is HistoryEvent.SaveForLater -> onSaveForLater(state, event.id)
        is HistoryEvent.SavedForLater -> state.copy(
            savingForLaterId = null,
            savedForLaterIds = state.savedForLaterIds + event.id,
        ).reduction()

        is HistoryEvent.SaveForLaterFailed -> onSaveForLaterFailed(state, event)
        HistoryEvent.DismissBanner -> state.copy(bannerMessage = null).reduction()
        HistoryEvent.Export -> onExport(state)
        is HistoryEvent.Exported -> state.copy(exporting = false, bannerMessage = event.message)
            .reduction()

        is HistoryEvent.ExportFailed -> {
            val message = event.message ?: "导出失败"
            state.copy(exporting = false, bannerMessage = message)
                .reduction(HistoryEffect.Notify(message))
        }

        is HistoryEvent.ChannelsLoaded ->
            state.copy(recentChannels = event.channels).reduction()

        is HistoryEvent.ChannelClicked -> {
            val channel = state.recentChannels.firstOrNull {
                it.sourceId == event.sourceId && it.channelId == event.channelId
            }
            if (channel == null) state.reduction()
            else state.reduction(HistoryEffect.OpenChannel(channel))
        }
    }

    /**
     * Exports exactly the rows on screen, and says so.
     *
     * Paging is forward-only, so the surface cannot promise "all history"; the
     * message the exporter returns names the real row count.
     */
    private fun onExport(state: HistoryState): HistoryReduction {
        if (state.exporting) return state.reduction()
        if (state.items.isEmpty()) {
            return state.copy(bannerMessage = "没有可导出的历史").reduction()
        }
        return state.copy(exporting = true).reduction(HistoryEffect.Export(state.items))
    }

    private fun reload(state: HistoryState, keepRows: Boolean): HistoryReduction {
        val next = state.copy(
            phase = if (keepRows) HistoryPhase.Refreshing else HistoryPhase.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
            clearConfirmOpen = false,
        )
        return next.reduction(HistoryEffect.Load(next.query(), append = false))
    }

    /**
     * Retry reloads the first page, or the failed append page when rows exist.
     * It reuses the stored token for an append: recomputing a position is exactly
     * what the keyset contract forbids.
     */
    private fun onRetry(state: HistoryState): HistoryReduction =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: HistoryState): HistoryReduction {
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != HistoryPhase.Ready) return state.reduction()
        val next = state.copy(phase = HistoryPhase.LoadingMore, appendError = null)
        return next.reduction(
            HistoryEffect.Load(next.query(PageAnchor.After(token)), append = true),
        )
    }

    private fun onLoaded(
        state: HistoryState,
        event: HistoryEvent.Loaded,
    ): HistoryReduction {
        // Append dedupes by row id: a row that moved to the front between two reads
        // is served again by the next page only if its position was not passed,
        // and a duplicate must never be rendered twice.
        val merged = if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            state.items + event.items.filter { known.add(it.id) }
        } else {
            event.items
        }
        val next = state.copy(
            items = merged,
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            totalItems = event.totalItems.coerceAtLeast(merged.size),
            phase = HistoryPhase.Ready,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = state.pendingRemovalId?.takeIf { id -> merged.any { it.id == id } },
            selectedId = state.selectedId?.takeIf { id -> merged.any { it.id == id } },
            lastRemoved = state.lastRemoved?.takeIf { removed ->
                merged.none { it.id == removed.row.id }
            },
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: HistoryState,
        event: HistoryEvent.LoadFailed,
    ): HistoryReduction {
        if (event.staleToken) {
            // The token no longer describes this filter: drop it, restart from the
            // first page, and say so. Reusing it would merge rows from another query.
            val restarted = state.copy(
                nextToken = null,
                hasMore = false,
                appendError = null,
                errorMessage = null,
                bannerMessage = "历史筛选已变化，已重新加载",
            )
            val next = restarted.copy(
                phase = if (restarted.items.isEmpty()) {
                    HistoryPhase.Loading
                } else {
                    HistoryPhase.Refreshing
                },
            )
            return next.reduction(HistoryEffect.Load(next.query(), append = false))
        }
        val next = if (event.append) {
            // Keep nextToken so the footer retry requests the same page again.
            state.copy(phase = HistoryPhase.Ready, appendError = event.message)
        } else {
            state.copy(
                phase = HistoryPhase.Ready,
                errorMessage = event.message,
                bannerMessage = null,
            )
        }
        return next.reduction()
    }

    private fun onSelectFilter(
        state: HistoryState,
        filter: HistoryFilter,
    ): HistoryReduction {
        if (filter == state.filter) return state.reduction()
        val next = state.copy(
            filter = filter,
            phase = HistoryPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalItems = 0,
            errorMessage = null,
            appendError = null,
            pendingRemovalId = null,
            clearConfirmOpen = false,
            selectedId = null,
            lastRemoved = null,
        )
        return next.reduction(HistoryEffect.Load(next.query(), append = false))
    }

    private fun onRowClicked(state: HistoryState, id: String): HistoryReduction {
        val row = state.row(id) ?: return state.reduction()
        val next = state.copy(selectedId = id, pendingRemovalId = null)
        return if (row.canOpen) {
            next.reduction(HistoryEffect.OpenRow(row))
        } else {
            next.reduction()
        }
    }

    private fun onRequestRemove(state: HistoryState, id: String): HistoryReduction {
        val row = state.row(id) ?: return state.reduction()
        // A row without a stored id cannot be deleted: offering the confirmation
        // would promise a write that the repository cannot perform.
        if (row.historyId <= 0L) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: HistoryState): HistoryReduction {
        val id = state.pendingRemovalId ?: return state.reduction()
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.copy(pendingRemovalId = null).reduction()
        val row = state.items[index]
        if (row.historyId <= 0L) return state.copy(pendingRemovalId = null).reduction()
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalItems = (state.totalItems - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            lastRemoved = RemovedHistoryRow(index, row),
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(HistoryEffect.RemoveRow(row))
    }

    private fun onRemoved(state: HistoryState, id: String): HistoryReduction =
        // The confirm step already dropped the row; this only lands any raced copy.
        state.copy(items = state.items.filterNot { it.id == id }).reduction()

    private fun onRemoveFailed(
        state: HistoryState,
        event: HistoryEvent.RemoveFailed,
    ): HistoryReduction {
        val removed = state.lastRemoved?.takeIf { it.row.id == event.id }
        val alreadyBack = state.items.any { it.id == event.id }
        val restored = if (removed != null && !alreadyBack) {
            state.items.toMutableList().apply {
                add(removed.index.coerceIn(0, size), removed.row)
            }
        } else {
            state.items
        }
        val message = event.message ?: "移除历史失败，已恢复"
        return state.copy(
            items = restored,
            totalItems = if (removed != null && !alreadyBack) state.totalItems + 1 else state.totalItems,
            lastRemoved = null,
            pendingRemovalId = null,
            bannerMessage = message,
        ).reduction(HistoryEffect.Notify(message))
    }

    private fun onConfirmClear(state: HistoryState): HistoryReduction {
        if (state.items.isEmpty() && state.totalItems == 0) {
            return state.copy(clearConfirmOpen = false).reduction()
        }
        return state.copy(clearConfirmOpen = false).reduction(HistoryEffect.ClearHistory)
    }

    private fun onCleared(state: HistoryState): HistoryReduction = state.copy(
        items = emptyList(),
        nextToken = null,
        hasMore = false,
        totalItems = 0,
        phase = HistoryPhase.Ready,
        errorMessage = null,
        appendError = null,
        pendingRemovalId = null,
        clearConfirmOpen = false,
        selectedId = null,
        lastRemoved = null,
        bannerMessage = "已清空历史",
    ).reduction(HistoryEffect.Notify("已清空历史"))

    private fun onClearFailed(
        state: HistoryState,
        event: HistoryEvent.ClearFailed,
    ): HistoryReduction {
        val message = event.message ?: "清空历史失败"
        return state.copy(clearConfirmOpen = false, bannerMessage = message)
            .reduction(HistoryEffect.Notify(message))
    }

    /**
     * 稍后读 from a history row.
     *
     * Only offered when the host bound a real writer ([HistoryState.readLaterAvailable]);
     * the reducer refuses the event otherwise instead of promising a write.
     */
    private fun onSaveForLater(state: HistoryState, id: String): HistoryReduction {
        if (!state.readLaterAvailable) return state.reduction()
        val row = state.row(id) ?: return state.reduction()
        if (id in state.savedForLaterIds || state.savingForLaterId == id) {
            return state.reduction()
        }
        return state.copy(savingForLaterId = id).reduction(HistoryEffect.SaveForLater(row))
    }

    private fun onSaveForLaterFailed(
        state: HistoryState,
        event: HistoryEvent.SaveForLaterFailed,
    ): HistoryReduction {
        val message = event.message ?: "保存到稍后读失败"
        return state.copy(savingForLaterId = null, bannerMessage = message)
            .reduction(HistoryEffect.Notify(message))
    }
}

private fun HistoryState.reduction(vararg effects: HistoryEffect): HistoryReduction =
    HistoryReduction(this, effects.toList())
