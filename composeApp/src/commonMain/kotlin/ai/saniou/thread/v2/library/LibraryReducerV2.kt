package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure Library reducer: query/filter/search transitions, paging merges, detail
 * selection and remove/undo. Repository reads and writes are returned as
 * [LibraryEffectV2] so tests assert both halves.
 */
object LibraryReducerV2 {

    fun reduce(state: LibraryStateV2, event: LibraryEventV2): LibraryReductionV2 = when (event) {
        LibraryEventV2.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        LibraryEventV2.Retry -> onRetry(state)
        LibraryEventV2.LoadMore -> onLoadMore(state)
        is LibraryEventV2.Loaded -> onLoaded(state, event)
        is LibraryEventV2.LoadFailed -> onLoadFailed(state, event)
        LibraryEventV2.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is LibraryEventV2.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        LibraryEventV2.SearchSubmitted -> onSearchSubmitted(state)
        LibraryEventV2.SearchDismissed -> onSearchDismissed(state)
        is LibraryEventV2.SelectType -> onSelectType(state, event.type)
        is LibraryEventV2.SelectTag -> onSelectTag(state, event.tag)
        LibraryEventV2.ClearFilters -> onClearFilters(state)
        is LibraryEventV2.ItemClicked -> onItemClicked(state, event.id)
        LibraryEventV2.FocusNext -> state.moveFocus(1)
        LibraryEventV2.FocusPrevious -> state.moveFocus(-1)
        LibraryEventV2.FocusFirst -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = false),
        ).reduction()
        LibraryEventV2.FocusLast -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = true),
        ).reduction()
        LibraryEventV2.OpenFocused -> state.focusedId
            ?.let { onItemClicked(state, it) }
            ?: state.reduction()

        LibraryEventV2.OpenFocusedInPane -> state.focusedId
            ?.let { id -> state.copy(selectedId = id, detailId = null).reduceOpenContent() }
            ?: state.reduction()
        is LibraryEventV2.OpenInPane -> onOpenInPane(state, event.id)
        LibraryEventV2.CloseDetail -> state.copy(detailId = null).reduction()
        LibraryEventV2.OpenContent -> onOpenContent(state)
        LibraryEventV2.CopyLink -> onCopyLink(state)
        is LibraryEventV2.RequestRemove -> onRequestRemove(state, event.id)
        LibraryEventV2.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        LibraryEventV2.ConfirmRemove -> onConfirmRemove(state)
        is LibraryEventV2.Removed -> onRemoved(state, event.id)
        is LibraryEventV2.RemoveFailed -> onRemoveFailed(state, event)
        LibraryEventV2.UndoRemove -> onUndoRemove(state)
        is LibraryEventV2.RestoreFailed -> onRestoreFailed(state, event)
        LibraryEventV2.DismissUndo -> state.copy(lastRemoved = null).reduction()
        LibraryEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
        LibraryEventV2.ToggleSelectionMode -> onToggleSelectionMode(state)
        is LibraryEventV2.ToggleSelection -> onToggleSelection(state, event.id)
        LibraryEventV2.SelectAllLoaded -> onSelectAllLoaded(state)
        LibraryEventV2.RequestBulkRemove -> onRequestBulkRemove(state)
        LibraryEventV2.CancelBulkRemove -> state.copy(bulkConfirmOpen = false).reduction()
        LibraryEventV2.ConfirmBulkRemove -> onConfirmBulkRemove(state)
        is LibraryEventV2.BulkRemoved -> onBulkRemoved(state, event.ids)
        is LibraryEventV2.BulkRemoveFailed -> onBulkRemoveFailed(state, event)
        LibraryEventV2.UndoBulkRemove -> onUndoBulkRemove(state)
        is LibraryEventV2.OpenMeta -> onOpenMeta(state, event.id)
        LibraryEventV2.CloseMeta -> state.copy(metaId = null, metaSaving = false).reduction()
        is LibraryEventV2.MetaNameChanged -> state.copy(metaNameDraft = event.value).reduction()
        is LibraryEventV2.MetaReminderChanged ->
            state.copy(metaReminderDraft = event.choice).reduction()

        LibraryEventV2.SubmitMeta -> onSubmitMeta(state)
        LibraryEventV2.MetaSaved -> onMetaSaved(state)
        is LibraryEventV2.MetaSaveFailed -> onMetaSaveFailed(state, event)
        LibraryEventV2.ClearDueReminders -> onClearDueReminders(state)
        LibraryEventV2.DueRemindersCleared -> state.copy(dueReminderCount = 0).reduction()
        is LibraryEventV2.DueRemindersClearFailed -> onDueRemindersClearFailed(state, event)
        is LibraryEventV2.DueRemindersLoaded -> state.copy(dueReminderCount = event.count).reduction()
        LibraryEventV2.OpenSync -> onOpenSync(state)
        LibraryEventV2.CloseSync -> state.copy(syncSheetOpen = false, syncBusy = false).reduction()
        LibraryEventV2.SyncPush -> onSync(state, LibraryEffectV2.SyncPush)
        LibraryEventV2.SyncPull -> onSync(state, LibraryEffectV2.SyncPull)
        is LibraryEventV2.SyncKeyLoaded -> state.copy(syncKey = event.key).reduction()
        is LibraryEventV2.SyncSucceeded -> state.copy(
            syncBusy = false,
            syncMessage = event.message,
            bannerMessage = event.message,
        ).reduction()

        is LibraryEventV2.SyncFailed -> {
            val message = event.message ?: "同步失败"
            state.copy(syncBusy = false, syncMessage = message)
                .reduction(LibraryEffectV2.Notify(message))
        }
    }

    private fun reload(state: LibraryStateV2, keepRows: Boolean): LibraryReductionV2 {
        val next = state.copy(
            phase = if (keepRows) LibraryLoadPhaseV2.Refreshing else LibraryLoadPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(), append = false))
    }

    /** Retry reloads the first page, or the failed append page when rows exist. */
    private fun onRetry(state: LibraryStateV2): LibraryReductionV2 =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: LibraryStateV2): LibraryReductionV2 {
        // Appending continues after the token the previous page returned; there is
        // no offset to recompute, and retry reuses this exact token.
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != LibraryLoadPhaseV2.Ready) return state.reduction()
        val next = state.copy(phase = LibraryLoadPhaseV2.LoadingMore, appendError = null)
        return next.reduction(
            LibraryEffectV2.Load(next.query(PageAnchor.After(token)), append = true),
        )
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
            focusedId = threadFocusReconcileV2(
                merged.map { it.id },
                state.focusedId,
                state.items.indexOfFirst { it.id == state.focusedId },
            ),
            knownTags = tags,
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            totalCount = event.totalCount.coerceAtLeast(merged.size),
            typeCounts = if (event.typeCounts.isEmpty()) state.typeCounts else event.typeCounts,
            phase = LibraryLoadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = state.pendingRemovalId?.takeIf { id -> merged.any { it.id == id } },
            detailId = state.detailId?.takeIf { id -> merged.any { it.id == id } },
            lastRemoved = state.lastRemoved?.takeIf { removed ->
                merged.none { it.id == removed.item.id }
            },
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: LibraryStateV2,
        event: LibraryEventV2.LoadFailed,
    ): LibraryReductionV2 {
        if (event.staleToken) {
            // The token no longer describes this query: restart the first page and
            // drop the token instead of reusing it.
            return reload(
                state.copy(
                    nextToken = null,
                    hasMore = false,
                    appendError = null,
                    errorMessage = null,
                ),
                keepRows = state.items.isNotEmpty(),
            )
        }
        val next = if (event.append) {
            // Keep nextToken so the footer retry requests the same page again.
            state.copy(
                phase = LibraryLoadPhaseV2.Ready,
                appendError = event.message,
            )
        } else {
            state.copy(
                phase = LibraryLoadPhaseV2.Ready,
                errorMessage = event.message,
                bannerMessage = null,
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
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            typeCounts = emptyMap(),
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(), append = false))
    }

    private fun onSearchDismissed(state: LibraryStateV2): LibraryReductionV2 {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(searchOpen = false, searchQuery = "", appliedQuery = "")
        if (!hadQuery) return next.reduction()
        val cleared = next.copy(
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            typeCounts = emptyMap(),
            detailId = null,
        )
        return cleared.reduction(LibraryEffectV2.Load(cleared.query(), append = false))
    }

    private fun onSelectType(state: LibraryStateV2, type: LibraryTypeV2): LibraryReductionV2 {
        if (type == state.type) return state.reduction()
        val next = state.copy(
            type = type,
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(), append = false))
    }

    private fun onSelectTag(state: LibraryStateV2, tag: String?): LibraryReductionV2 {
        if (tag == state.selectedTag) return state.reduction()
        val next = state.copy(
            selectedTag = tag,
            phase = LibraryLoadPhaseV2.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(), append = false))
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
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffectV2.Load(next.query(), append = false))
    }

    private fun LibraryStateV2.moveFocus(delta: Int): LibraryReductionV2 = copy(
        focusedId = threadFocusMoveV2(items.map { it.id }, focusedId, delta),
    ).reduction()

    private fun onOpenInPane(state: LibraryStateV2, id: String): LibraryReductionV2 {
        if (state.item(id) == null) return state.reduction()
        return state.copy(
            focusedId = id,
            selectedId = id,
            detailId = null,
            pendingRemovalId = null,
        ).reduceOpenContent()
    }

    private fun onItemClicked(state: LibraryStateV2, id: String): LibraryReductionV2 {
        if (state.item(id) == null) return state.reduction()
        // In selection mode a click selects; opening is a separate gesture so a
        // bulk action never navigates away mid-selection.
        if (state.selectionMode) return onToggleSelection(state, id)
        return state.copy(
            focusedId = id,
            selectedId = id,
            detailId = id,
            pendingRemovalId = null,
        ).reduction()
    }

    /** `O`: the detail sheet's 打开 action, applied to the focused row directly. */
    private fun LibraryStateV2.reduceOpenContent(): LibraryReductionV2 {
        val item = focusedId?.let(::item) ?: return reduction()
        return when {
            item.opensThread || item.opensArticle -> reduction(LibraryEffectV2.OpenItem(item))
            item.opensLink -> reduction(LibraryEffectV2.OpenLink(item.url.orEmpty()))
            else -> reduction()
        }
    }

    private fun onOpenContent(state: LibraryStateV2): LibraryReductionV2 {
        val item = state.detailItem ?: return state.reduction()
        return when {
            item.opensThread || item.opensArticle ->
                state.reduction(LibraryEffectV2.OpenItem(item))

            item.opensLink -> state.reduction(LibraryEffectV2.OpenLink(item.url.orEmpty()))
            else -> state.reduction()
        }
    }

    private fun onCopyLink(state: LibraryStateV2): LibraryReductionV2 {
        val link = state.detailItem?.url?.takeIf { it.isNotBlank() } ?: return state.reduction()
        return state.reduction(LibraryEffectV2.CopyLink(link))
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
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            lastRemoved = RemovedLibraryItemV2(index, item),
            detailId = state.detailId?.takeUnless { it == id },
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(LibraryEffectV2.RemoveBookmark(item))
    }

    private fun onRemoved(state: LibraryStateV2, id: String): LibraryReductionV2 {
        // The confirm step already dropped the row; this only lands any raced copy
        // and keeps the undo bar for [lastRemoved].
        val next = state.copy(items = state.items.filterNot { it.id == id })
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
            totalCount = if (removed != null && state.items.none { it.id == event.id }) {
                state.totalCount + 1
            } else {
                state.totalCount
            },
            lastRemoved = null,
            pendingRemovalId = null,
            bannerMessage = event.message ?: "移除收藏失败，已恢复",
        ).reduction(LibraryEffectV2.Notify(event.message ?: "移除收藏失败，已恢复"))
    }

    private fun onUndoRemove(state: LibraryStateV2): LibraryReductionV2 {
        val removed = state.lastRemoved ?: return state.reduction()
        val restored = if (state.items.none { it.id == removed.item.id }) {
            state.items.toMutableList().apply {
                add(removed.index.coerceIn(0, size), removed.item)
            }
        } else {
            state.items
        }
        return state.copy(
            items = restored,
            totalCount = (state.totalCount + 1).coerceAtLeast(restored.size),
            lastRemoved = null,
            bannerMessage = "已撤销移除",
        ).reduction(
            LibraryEffectV2.RestoreBookmark(removed.item.bookmark),
            LibraryEffectV2.Notify("已撤销移除"),
        )
    }

    private fun onRestoreFailed(
        state: LibraryStateV2,
        event: LibraryEventV2.RestoreFailed,
    ): LibraryReductionV2 {
        // The re-inserted row is not in the repository: drop it again instead of
        // showing a row that will vanish on the next reload.
        return state.copy(
            items = state.items.filterNot { it.id == event.id },
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            bannerMessage = event.message ?: "撤销失败",
        ).reduction(LibraryEffectV2.Notify(event.message ?: "撤销失败"))
    }
}

internal fun LibraryStateV2.reduction(vararg effects: LibraryEffectV2): LibraryReductionV2 =
    LibraryReductionV2(this, effects.toList())
