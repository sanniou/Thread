package ai.saniou.thread.v2.history

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure History reducer: filter/search transitions, keyset page merges, row
 * selection, remove-one and clear-all.
 *
 * No coroutines, no repository, no Compose, no clock: repository work is returned
 * as [HistoryEffectV2] so tests assert both halves of every transition.
 */
object HistoryReducerV2 {

    fun reduce(state: HistoryStateV2, event: HistoryEventV2): HistoryReductionV2 = when (event) {
        HistoryEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        HistoryEventV2.Retry -> onRetry(state)
        HistoryEventV2.LoadMore -> onLoadMore(state)
        is HistoryEventV2.Loaded -> onLoaded(state, event)
        is HistoryEventV2.LoadFailed -> onLoadFailed(state, event)
        is HistoryEventV2.SelectFilter -> onSelectFilter(state, event.filter)
        is HistoryEventV2.RowClicked -> onRowClicked(state, event.id)
        HistoryEventV2.ClearSelection -> state.copy(selectedId = null).reduction()
        is HistoryEventV2.RequestRemove -> onRequestRemove(state, event.id)
        HistoryEventV2.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        HistoryEventV2.ConfirmRemove -> onConfirmRemove(state)
        is HistoryEventV2.Removed -> onRemoved(state, event.id)
        is HistoryEventV2.RemoveFailed -> onRemoveFailed(state, event)
        HistoryEventV2.RequestClear -> state.copy(clearConfirmOpen = true).reduction()
        HistoryEventV2.CancelClear -> state.copy(clearConfirmOpen = false).reduction()
        HistoryEventV2.ConfirmClear -> onConfirmClear(state)
        HistoryEventV2.Cleared -> onCleared(state)
        is HistoryEventV2.ClearFailed -> onClearFailed(state, event)
        is HistoryEventV2.SaveForLater -> onSaveForLater(state, event.id)
        is HistoryEventV2.SavedForLater -> state.copy(
            savingForLaterId = null,
            savedForLaterIds = state.savedForLaterIds + event.id,
        ).reduction()

        is HistoryEventV2.SaveForLaterFailed -> onSaveForLaterFailed(state, event)
        HistoryEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
        HistoryEventV2.Export -> onExport(state)
        is HistoryEventV2.Exported -> state.copy(exporting = false, bannerMessage = event.message)
            .reduction()

        is HistoryEventV2.ExportFailed -> {
            val message = event.message ?: "导出失败"
            state.copy(exporting = false, bannerMessage = message)
                .reduction(HistoryEffectV2.Notify(message))
        }

        is HistoryEventV2.ChannelsLoaded ->
            state.copy(recentChannels = event.channels).reduction()

        is HistoryEventV2.ChannelClicked -> {
            val channel = state.recentChannels.firstOrNull {
                it.sourceId == event.sourceId && it.channelId == event.channelId
            }
            if (channel == null) state.reduction()
            else state.reduction(HistoryEffectV2.OpenChannel(channel))
        }
    }

    /**
     * Exports exactly the rows on screen, and says so.
     *
     * Paging is forward-only, so the surface cannot promise "all history"; the
     * message the exporter returns names the real row count.
     */
    private fun onExport(state: HistoryStateV2): HistoryReductionV2 {
        if (state.exporting) return state.reduction()
        if (state.items.isEmpty()) {
            return state.copy(bannerMessage = "没有可导出的历史").reduction()
        }
        return state.copy(exporting = true).reduction(HistoryEffectV2.Export(state.items))
    }

    private fun reload(state: HistoryStateV2, keepRows: Boolean): HistoryReductionV2 {
        val next = state.copy(
            phase = if (keepRows) HistoryPhaseV2.Refreshing else HistoryPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
            clearConfirmOpen = false,
        )
        return next.reduction(HistoryEffectV2.Load(next.query(), append = false))
    }

    /**
     * Retry reloads the first page, or the failed append page when rows exist.
     * It reuses the stored token for an append: recomputing a position is exactly
     * what the keyset contract forbids.
     */
    private fun onRetry(state: HistoryStateV2): HistoryReductionV2 =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: HistoryStateV2): HistoryReductionV2 {
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != HistoryPhaseV2.Ready) return state.reduction()
        val next = state.copy(phase = HistoryPhaseV2.LoadingMore, appendError = null)
        return next.reduction(
            HistoryEffectV2.Load(next.query(PageAnchor.After(token)), append = true),
        )
    }

    private fun onLoaded(
        state: HistoryStateV2,
        event: HistoryEventV2.Loaded,
    ): HistoryReductionV2 {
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
            phase = HistoryPhaseV2.Ready,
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
        state: HistoryStateV2,
        event: HistoryEventV2.LoadFailed,
    ): HistoryReductionV2 {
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
                    HistoryPhaseV2.Loading
                } else {
                    HistoryPhaseV2.Refreshing
                },
            )
            return next.reduction(HistoryEffectV2.Load(next.query(), append = false))
        }
        val next = if (event.append) {
            // Keep nextToken so the footer retry requests the same page again.
            state.copy(phase = HistoryPhaseV2.Ready, appendError = event.message)
        } else {
            state.copy(
                phase = HistoryPhaseV2.Ready,
                errorMessage = event.message,
                bannerMessage = null,
            )
        }
        return next.reduction()
    }

    private fun onSelectFilter(
        state: HistoryStateV2,
        filter: HistoryFilterV2,
    ): HistoryReductionV2 {
        if (filter == state.filter) return state.reduction()
        val next = state.copy(
            filter = filter,
            phase = HistoryPhaseV2.Loading,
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
        return next.reduction(HistoryEffectV2.Load(next.query(), append = false))
    }

    private fun onRowClicked(state: HistoryStateV2, id: String): HistoryReductionV2 {
        val row = state.row(id) ?: return state.reduction()
        val next = state.copy(selectedId = id, pendingRemovalId = null)
        return if (row.canOpen) {
            next.reduction(HistoryEffectV2.OpenRow(row))
        } else {
            next.reduction()
        }
    }

    private fun onRequestRemove(state: HistoryStateV2, id: String): HistoryReductionV2 {
        val row = state.row(id) ?: return state.reduction()
        // A row without a stored id cannot be deleted: offering the confirmation
        // would promise a write that the repository cannot perform.
        if (row.historyId <= 0L) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: HistoryStateV2): HistoryReductionV2 {
        val id = state.pendingRemovalId ?: return state.reduction()
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.copy(pendingRemovalId = null).reduction()
        val row = state.items[index]
        if (row.historyId <= 0L) return state.copy(pendingRemovalId = null).reduction()
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalItems = (state.totalItems - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            lastRemoved = RemovedHistoryRowV2(index, row),
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(HistoryEffectV2.RemoveRow(row))
    }

    private fun onRemoved(state: HistoryStateV2, id: String): HistoryReductionV2 =
        // The confirm step already dropped the row; this only lands any raced copy.
        state.copy(items = state.items.filterNot { it.id == id }).reduction()

    private fun onRemoveFailed(
        state: HistoryStateV2,
        event: HistoryEventV2.RemoveFailed,
    ): HistoryReductionV2 {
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
        ).reduction(HistoryEffectV2.Notify(message))
    }

    private fun onConfirmClear(state: HistoryStateV2): HistoryReductionV2 {
        if (state.items.isEmpty() && state.totalItems == 0) {
            return state.copy(clearConfirmOpen = false).reduction()
        }
        return state.copy(clearConfirmOpen = false).reduction(HistoryEffectV2.ClearHistory)
    }

    private fun onCleared(state: HistoryStateV2): HistoryReductionV2 = state.copy(
        items = emptyList(),
        nextToken = null,
        hasMore = false,
        totalItems = 0,
        phase = HistoryPhaseV2.Ready,
        errorMessage = null,
        appendError = null,
        pendingRemovalId = null,
        clearConfirmOpen = false,
        selectedId = null,
        lastRemoved = null,
        bannerMessage = "已清空历史",
    ).reduction(HistoryEffectV2.Notify("已清空历史"))

    private fun onClearFailed(
        state: HistoryStateV2,
        event: HistoryEventV2.ClearFailed,
    ): HistoryReductionV2 {
        val message = event.message ?: "清空历史失败"
        return state.copy(clearConfirmOpen = false, bannerMessage = message)
            .reduction(HistoryEffectV2.Notify(message))
    }

    /**
     * 稍后读 from a history row.
     *
     * Only offered when the host bound a real writer ([HistoryStateV2.readLaterAvailable]);
     * the reducer refuses the event otherwise instead of promising a write.
     */
    private fun onSaveForLater(state: HistoryStateV2, id: String): HistoryReductionV2 {
        if (!state.readLaterAvailable) return state.reduction()
        val row = state.row(id) ?: return state.reduction()
        if (id in state.savedForLaterIds || state.savingForLaterId == id) {
            return state.reduction()
        }
        return state.copy(savingForLaterId = id).reduction(HistoryEffectV2.SaveForLater(row))
    }

    private fun onSaveForLaterFailed(
        state: HistoryStateV2,
        event: HistoryEventV2.SaveForLaterFailed,
    ): HistoryReductionV2 {
        val message = event.message ?: "保存到稍后读失败"
        return state.copy(savingForLaterId = null, bannerMessage = message)
            .reduction(HistoryEffectV2.Notify(message))
    }
}

private fun HistoryStateV2.reduction(vararg effects: HistoryEffectV2): HistoryReductionV2 =
    HistoryReductionV2(this, effects.toList())
