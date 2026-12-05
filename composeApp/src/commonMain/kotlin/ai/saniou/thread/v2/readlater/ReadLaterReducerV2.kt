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
