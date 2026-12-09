package ai.saniou.thread.feature.readlater

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure 稍后读 reducer: keyset page merges, selection, and remove-one.
 *
 * Same shape as the History reducer: no coroutines, no repository, no clock.
 * Repository work is returned as [ReadLaterEffect] so tests assert both halves.
 */
object ReadLaterReducer {

    fun reduce(
        state: ReadLaterState,
        event: ReadLaterEvent,
    ): ReadLaterReduction = when (event) {
        ReadLaterEvent.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        ReadLaterEvent.Retry -> onRetry(state)
        ReadLaterEvent.LoadMore -> onLoadMore(state)
        is ReadLaterEvent.Loaded -> onLoaded(state, event)
        is ReadLaterEvent.LoadFailed -> onLoadFailed(state, event)
        is ReadLaterEvent.RowClicked -> onRowClicked(state, event.id)
        ReadLaterEvent.ClearSelection -> state.copy(selectedId = null).reduction()
        is ReadLaterEvent.RequestRemove -> onRequestRemove(state, event.id)
        ReadLaterEvent.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        ReadLaterEvent.ConfirmRemove -> onConfirmRemove(state)
        is ReadLaterEvent.Removed -> onRemoved(state, event.id)
        is ReadLaterEvent.RemoveFailed -> onRemoveFailed(state, event)
        ReadLaterEvent.DismissBanner -> state.copy(bannerMessage = null).reduction()
        ReadLaterEvent.ToggleSelectionMode -> onToggleSelectionMode(state)
        is ReadLaterEvent.ToggleSelection -> onToggleSelection(state, event.id)
        ReadLaterEvent.SelectAllLoaded -> onSelectAllLoaded(state)
        ReadLaterEvent.RequestBulkRemove -> onRequestBulkRemove(state)
        ReadLaterEvent.CancelBulkRemove -> state.copy(bulkConfirmOpen = false).reduction()
        ReadLaterEvent.ConfirmBulkRemove -> onConfirmBulkRemove(state)
        is ReadLaterEvent.BulkRemoved -> onBulkRemoved(state, event.ids)
        is ReadLaterEvent.BulkRemoveFailed -> onBulkRemoveFailed(state, event)
    }

    // ---- Multi-select + bulk delete ----

    private fun onToggleSelectionMode(state: ReadLaterState): ReadLaterReduction =
        if (state.selectionMode) {
            state.copy(selectionMode = false, selectedIds = emptySet(), bulkConfirmOpen = false)
                .reduction()
        } else {
            state.copy(selectionMode = true, selectedIds = emptySet(), bulkConfirmOpen = false)
                .reduction()
        }

    private fun onToggleSelection(state: ReadLaterState, id: String): ReadLaterReduction {
        if (state.row(id) == null) return state.reduction()
        val selected = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
        return state.copy(selectedIds = selected, bulkConfirmOpen = false).reduction()
    }

    private fun onSelectAllLoaded(state: ReadLaterState): ReadLaterReduction {
        val allLoaded = state.items.mapTo(LinkedHashSet()) { it.id }
        val everything = state.selectedIds.containsAll(allLoaded)
        return state.copy(selectedIds = if (everything) emptySet() else allLoaded).reduction()
    }

    private fun onRequestBulkRemove(state: ReadLaterState): ReadLaterReduction =
        if (state.selectedRows.isEmpty()) state.reduction()
        else state.copy(bulkConfirmOpen = true).reduction()

    /**
     * Bulk delete is optimistic; the store removes each row and reports the ids
     * that survived. Rows that really were removed stay removed.
     */
    private fun onConfirmBulkRemove(state: ReadLaterState): ReadLaterReduction {
        val victims = state.selectedRows
        if (victims.isEmpty()) return state.copy(bulkConfirmOpen = false).reduction()
        val ids = victims.mapTo(HashSet()) { it.id }
        return state.copy(
            items = state.items.filterNot { it.id in ids },
            totalItems = (state.totalItems - victims.size).coerceAtLeast(0),
            bulkConfirmOpen = false,
            selectionMode = false,
            selectedIds = emptySet(),
            selectedId = state.selectedId?.takeUnless { it in ids },
        ).reduction(ReadLaterEffect.RemoveRows(victims))
    }

    private fun onBulkRemoved(state: ReadLaterState, ids: List<String>): ReadLaterReduction {
        val gone = ids.toSet()
        return state.copy(items = state.items.filterNot { it.id in gone }).reduction()
    }

    private fun onBulkRemoveFailed(
        state: ReadLaterState,
        event: ReadLaterEvent.BulkRemoveFailed,
    ): ReadLaterReduction {
        val message = event.message ?: "有 ${event.ids.size} 条稍后读未能移除"
        return state.copy(bannerMessage = message).reduction(ReadLaterEffect.Notify(message))
    }

    private fun reload(state: ReadLaterState, keepRows: Boolean): ReadLaterReduction {
        val next = state.copy(
            phase = if (keepRows) ReadLaterPhase.Refreshing else ReadLaterPhase.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
        )
        return next.reduction(ReadLaterEffect.Load(next.query(), append = false))
    }

    private fun onRetry(state: ReadLaterState): ReadLaterReduction =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: ReadLaterState): ReadLaterReduction {
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != ReadLaterPhase.Ready) return state.reduction()
        val next = state.copy(phase = ReadLaterPhase.LoadingMore, appendError = null)
        return next.reduction(
            ReadLaterEffect.Load(next.query(PageAnchor.After(token)), append = true),
        )
    }

    private fun onLoaded(
        state: ReadLaterState,
        event: ReadLaterEvent.Loaded,
    ): ReadLaterReduction {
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
            phase = ReadLaterPhase.Ready,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = state.pendingRemovalId?.takeIf { id -> merged.any { it.id == id } },
            selectedId = state.selectedId?.takeIf { id -> merged.any { it.id == id } },
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: ReadLaterState,
        event: ReadLaterEvent.LoadFailed,
    ): ReadLaterReduction {
        if (event.staleToken) {
            val restarted = state.copy(
                nextToken = null,
                hasMore = false,
                appendError = null,
                errorMessage = null,
                bannerMessage = "稍后读列表已变化，已重新加载",
            )
            val next = restarted.copy(
                phase = if (restarted.items.isEmpty()) {
                    ReadLaterPhase.Loading
                } else {
                    ReadLaterPhase.Refreshing
                },
            )
            return next.reduction(ReadLaterEffect.Load(next.query(), append = false))
        }
        val next = if (event.append) {
            state.copy(phase = ReadLaterPhase.Ready, appendError = event.message)
        } else {
            state.copy(
                phase = ReadLaterPhase.Ready,
                errorMessage = event.message,
                bannerMessage = null,
            )
        }
        return next.reduction()
    }

    private fun onRowClicked(state: ReadLaterState, id: String): ReadLaterReduction {
        // In selection mode a click selects; opening stays a separate gesture.
        if (state.selectionMode) return onToggleSelection(state, id)
        val row = state.row(id) ?: return state.reduction()
        return state.copy(selectedId = id, pendingRemovalId = null)
            .reduction(ReadLaterEffect.OpenRow(row))
    }

    private fun onRequestRemove(state: ReadLaterState, id: String): ReadLaterReduction {
        if (state.row(id) == null) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: ReadLaterState): ReadLaterReduction {
        val id = state.pendingRemovalId ?: return state.reduction()
        val row = state.row(id) ?: return state.copy(pendingRemovalId = null).reduction()
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalItems = (state.totalItems - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(ReadLaterEffect.RemoveRow(row))
    }

    private fun onRemoved(state: ReadLaterState, id: String): ReadLaterReduction =
        state.copy(items = state.items.filterNot { it.id == id }).reduction()

    private fun onRemoveFailed(
        state: ReadLaterState,
        event: ReadLaterEvent.RemoveFailed,
    ): ReadLaterReduction {
        val message = event.message ?: "移除稍后读失败"
        // The confirm step already dropped the row; a failed write re-reads the
        // first page instead of re-inserting a row at a guessed position, because
        // only the store knows the real order.
        val next = state.copy(
            phase = ReadLaterPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            pendingRemovalId = null,
            bannerMessage = message,
        )
        return next.reduction(
            ReadLaterEffect.Load(next.query(), append = false),
            ReadLaterEffect.Notify(message),
        )
    }
}

private fun ReadLaterState.reduction(
    vararg effects: ReadLaterEffect,
): ReadLaterReduction = ReadLaterReduction(this, effects.toList())
