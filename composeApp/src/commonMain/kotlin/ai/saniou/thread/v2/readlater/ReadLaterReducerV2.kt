package ai.saniou.thread.v2.readlater

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure 稍后读 reducer: keyset page merges, selection, and remove-one.
 *
 * Same shape as the History reducer: no coroutines, no repository, no clock.
 * Repository work is returned as [ReadLaterEffectV2] so tests assert both halves.
 */
object ReadLaterReducerV2 {

    fun reduce(
        state: ReadLaterStateV2,
        event: ReadLaterEventV2,
    ): ReadLaterReductionV2 = when (event) {
        ReadLaterEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        ReadLaterEventV2.Retry -> onRetry(state)
        ReadLaterEventV2.LoadMore -> onLoadMore(state)
        is ReadLaterEventV2.Loaded -> onLoaded(state, event)
        is ReadLaterEventV2.LoadFailed -> onLoadFailed(state, event)
        is ReadLaterEventV2.RowClicked -> onRowClicked(state, event.id)
        ReadLaterEventV2.ClearSelection -> state.copy(selectedId = null).reduction()
        is ReadLaterEventV2.RequestRemove -> onRequestRemove(state, event.id)
        ReadLaterEventV2.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        ReadLaterEventV2.ConfirmRemove -> onConfirmRemove(state)
        is ReadLaterEventV2.Removed -> onRemoved(state, event.id)
        is ReadLaterEventV2.RemoveFailed -> onRemoveFailed(state, event)
        ReadLaterEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
        ReadLaterEventV2.ToggleSelectionMode -> onToggleSelectionMode(state)
        is ReadLaterEventV2.ToggleSelection -> onToggleSelection(state, event.id)
        ReadLaterEventV2.SelectAllLoaded -> onSelectAllLoaded(state)
        ReadLaterEventV2.RequestBulkRemove -> onRequestBulkRemove(state)
        ReadLaterEventV2.CancelBulkRemove -> state.copy(bulkConfirmOpen = false).reduction()
        ReadLaterEventV2.ConfirmBulkRemove -> onConfirmBulkRemove(state)
        is ReadLaterEventV2.BulkRemoved -> onBulkRemoved(state, event.ids)
        is ReadLaterEventV2.BulkRemoveFailed -> onBulkRemoveFailed(state, event)
    }

    // ---- Multi-select + bulk delete ----

    private fun onToggleSelectionMode(state: ReadLaterStateV2): ReadLaterReductionV2 =
        if (state.selectionMode) {
            state.copy(selectionMode = false, selectedIds = emptySet(), bulkConfirmOpen = false)
                .reduction()
        } else {
            state.copy(selectionMode = true, selectedIds = emptySet(), bulkConfirmOpen = false)
                .reduction()
        }

    private fun onToggleSelection(state: ReadLaterStateV2, id: String): ReadLaterReductionV2 {
        if (state.row(id) == null) return state.reduction()
        val selected = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
        return state.copy(selectedIds = selected, bulkConfirmOpen = false).reduction()
    }

    private fun onSelectAllLoaded(state: ReadLaterStateV2): ReadLaterReductionV2 {
        val allLoaded = state.items.mapTo(LinkedHashSet()) { it.id }
        val everything = state.selectedIds.containsAll(allLoaded)
        return state.copy(selectedIds = if (everything) emptySet() else allLoaded).reduction()
    }

    private fun onRequestBulkRemove(state: ReadLaterStateV2): ReadLaterReductionV2 =
        if (state.selectedRows.isEmpty()) state.reduction()
        else state.copy(bulkConfirmOpen = true).reduction()

    /**
     * Bulk delete is optimistic; the store removes each row and reports the ids
     * that survived. Rows that really were removed stay removed.
     */
    private fun onConfirmBulkRemove(state: ReadLaterStateV2): ReadLaterReductionV2 {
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
        ).reduction(ReadLaterEffectV2.RemoveRows(victims))
    }

    private fun onBulkRemoved(state: ReadLaterStateV2, ids: List<String>): ReadLaterReductionV2 {
        val gone = ids.toSet()
        return state.copy(items = state.items.filterNot { it.id in gone }).reduction()
    }

    private fun onBulkRemoveFailed(
        state: ReadLaterStateV2,
        event: ReadLaterEventV2.BulkRemoveFailed,
    ): ReadLaterReductionV2 {
        val message = event.message ?: "有 ${event.ids.size} 条稍后读未能移除"
        return state.copy(bannerMessage = message).reduction(ReadLaterEffectV2.Notify(message))
    }

    private fun reload(state: ReadLaterStateV2, keepRows: Boolean): ReadLaterReductionV2 {
        val next = state.copy(
            phase = if (keepRows) ReadLaterPhaseV2.Refreshing else ReadLaterPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
        )
        return next.reduction(ReadLaterEffectV2.Load(next.query(), append = false))
    }

    private fun onRetry(state: ReadLaterStateV2): ReadLaterReductionV2 =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: ReadLaterStateV2): ReadLaterReductionV2 {
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != ReadLaterPhaseV2.Ready) return state.reduction()
        val next = state.copy(phase = ReadLaterPhaseV2.LoadingMore, appendError = null)
        return next.reduction(
            ReadLaterEffectV2.Load(next.query(PageAnchor.After(token)), append = true),
        )
    }

    private fun onLoaded(
        state: ReadLaterStateV2,
        event: ReadLaterEventV2.Loaded,
    ): ReadLaterReductionV2 {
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
            phase = ReadLaterPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = state.pendingRemovalId?.takeIf { id -> merged.any { it.id == id } },
            selectedId = state.selectedId?.takeIf { id -> merged.any { it.id == id } },
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: ReadLaterStateV2,
        event: ReadLaterEventV2.LoadFailed,
    ): ReadLaterReductionV2 {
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
                    ReadLaterPhaseV2.Loading
                } else {
                    ReadLaterPhaseV2.Refreshing
                },
            )
            return next.reduction(ReadLaterEffectV2.Load(next.query(), append = false))
        }
        val next = if (event.append) {
            state.copy(phase = ReadLaterPhaseV2.Ready, appendError = event.message)
        } else {
            state.copy(
                phase = ReadLaterPhaseV2.Ready,
                errorMessage = event.message,
                bannerMessage = null,
            )
        }
        return next.reduction()
    }

    private fun onRowClicked(state: ReadLaterStateV2, id: String): ReadLaterReductionV2 {
        // In selection mode a click selects; opening stays a separate gesture.
        if (state.selectionMode) return onToggleSelection(state, id)
        val row = state.row(id) ?: return state.reduction()
        return state.copy(selectedId = id, pendingRemovalId = null)
            .reduction(ReadLaterEffectV2.OpenRow(row))
    }

    private fun onRequestRemove(state: ReadLaterStateV2, id: String): ReadLaterReductionV2 {
        if (state.row(id) == null) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: ReadLaterStateV2): ReadLaterReductionV2 {
        val id = state.pendingRemovalId ?: return state.reduction()
        val row = state.row(id) ?: return state.copy(pendingRemovalId = null).reduction()
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalItems = (state.totalItems - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(ReadLaterEffectV2.RemoveRow(row))
    }

    private fun onRemoved(state: ReadLaterStateV2, id: String): ReadLaterReductionV2 =
        state.copy(items = state.items.filterNot { it.id == id }).reduction()

    private fun onRemoveFailed(
        state: ReadLaterStateV2,
        event: ReadLaterEventV2.RemoveFailed,
    ): ReadLaterReductionV2 {
        val message = event.message ?: "移除稍后读失败"
        // The confirm step already dropped the row; a failed write re-reads the
        // first page instead of re-inserting a row at a guessed position, because
        // only the store knows the real order.
        val next = state.copy(
            phase = ReadLaterPhaseV2.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            pendingRemovalId = null,
            bannerMessage = message,
        )
        return next.reduction(
            ReadLaterEffectV2.Load(next.query(), append = false),
            ReadLaterEffectV2.Notify(message),
        )
    }
}

private fun ReadLaterStateV2.reduction(
    vararg effects: ReadLaterEffectV2,
): ReadLaterReductionV2 = ReadLaterReductionV2(this, effects.toList())
