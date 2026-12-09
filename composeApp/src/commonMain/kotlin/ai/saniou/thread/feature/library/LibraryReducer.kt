package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.coreui.components.patterns.threadFocusReconcile
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure Library reducer: query/filter/search transitions, paging merges, detail
 * selection and remove/undo. Repository reads and writes are returned as
 * [LibraryEffect] so tests assert both halves.
 */
object LibraryReducer {

    fun reduce(state: LibraryState, event: LibraryEvent): LibraryReduction = when (event) {
        LibraryEvent.Refresh -> reload(state, keepRows = state.items.isNotEmpty())
        LibraryEvent.Retry -> onRetry(state)
        LibraryEvent.LoadMore -> onLoadMore(state)
        is LibraryEvent.Loaded -> onLoaded(state, event)
        is LibraryEvent.LoadFailed -> onLoadFailed(state, event)
        LibraryEvent.ToggleSearch -> state.copy(searchOpen = !state.searchOpen).reduction()
        is LibraryEvent.SearchQueryChanged -> state.copy(searchQuery = event.query).reduction()
        LibraryEvent.SearchSubmitted -> onSearchSubmitted(state)
        LibraryEvent.SearchDismissed -> onSearchDismissed(state)
        is LibraryEvent.SelectType -> onSelectType(state, event.type)
        is LibraryEvent.SelectTag -> onSelectTag(state, event.tag)
        LibraryEvent.ClearFilters -> onClearFilters(state)
        is LibraryEvent.ItemClicked -> onItemClicked(state, event.id)
        LibraryEvent.FocusNext -> state.moveFocus(1)
        LibraryEvent.FocusPrevious -> state.moveFocus(-1)
        LibraryEvent.FocusFirst -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = false),
        ).reduction()
        LibraryEvent.FocusLast -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = true),
        ).reduction()
        LibraryEvent.OpenFocused -> state.focusedId
            ?.let { onItemClicked(state, it) }
            ?: state.reduction()

        LibraryEvent.OpenFocusedInPane -> state.focusedId
            ?.let { id -> state.copy(selectedId = id, detailId = null).reduceOpenContent() }
            ?: state.reduction()
        is LibraryEvent.OpenInPane -> onOpenInPane(state, event.id)
        LibraryEvent.CloseDetail -> state.copy(detailId = null).reduction()
        LibraryEvent.OpenContent -> onOpenContent(state)
        LibraryEvent.CopyLink -> onCopyLink(state)
        is LibraryEvent.RequestRemove -> onRequestRemove(state, event.id)
        LibraryEvent.CancelRemove -> state.copy(pendingRemovalId = null).reduction()
        LibraryEvent.ConfirmRemove -> onConfirmRemove(state)
        is LibraryEvent.Removed -> onRemoved(state, event.id)
        is LibraryEvent.RemoveFailed -> onRemoveFailed(state, event)
        LibraryEvent.UndoRemove -> onUndoRemove(state)
        is LibraryEvent.RestoreFailed -> onRestoreFailed(state, event)
        LibraryEvent.DismissUndo -> state.copy(lastRemoved = null).reduction()
        LibraryEvent.DismissBanner -> state.copy(bannerMessage = null).reduction()
        LibraryEvent.ToggleSelectionMode -> onToggleSelectionMode(state)
        is LibraryEvent.ToggleSelection -> onToggleSelection(state, event.id)
        LibraryEvent.SelectAllLoaded -> onSelectAllLoaded(state)
        LibraryEvent.RequestBulkRemove -> onRequestBulkRemove(state)
        LibraryEvent.CancelBulkRemove -> state.copy(bulkConfirmOpen = false).reduction()
        LibraryEvent.ConfirmBulkRemove -> onConfirmBulkRemove(state)
        is LibraryEvent.BulkRemoved -> onBulkRemoved(state, event.ids)
        is LibraryEvent.BulkRemoveFailed -> onBulkRemoveFailed(state, event)
        LibraryEvent.UndoBulkRemove -> onUndoBulkRemove(state)
        is LibraryEvent.OpenMeta -> onOpenMeta(state, event.id)
        LibraryEvent.CloseMeta -> state.copy(metaId = null, metaSaving = false).reduction()
        is LibraryEvent.MetaNameChanged -> state.copy(metaNameDraft = event.value).reduction()
        is LibraryEvent.MetaReminderChanged ->
            state.copy(metaReminderDraft = event.choice).reduction()

        LibraryEvent.SubmitMeta -> onSubmitMeta(state)
        LibraryEvent.MetaSaved -> onMetaSaved(state)
        is LibraryEvent.MetaSaveFailed -> onMetaSaveFailed(state, event)
        LibraryEvent.ClearDueReminders -> onClearDueReminders(state)
        LibraryEvent.DueRemindersCleared -> state.copy(dueReminderCount = 0).reduction()
        is LibraryEvent.DueRemindersClearFailed -> onDueRemindersClearFailed(state, event)
        is LibraryEvent.DueRemindersLoaded -> state.copy(dueReminderCount = event.count).reduction()
        LibraryEvent.OpenSync -> onOpenSync(state)
        LibraryEvent.CloseSync -> state.copy(syncSheetOpen = false, syncBusy = false).reduction()
        LibraryEvent.SyncPush -> onSync(state, LibraryEffect.SyncPush)
        LibraryEvent.SyncPull -> onSync(state, LibraryEffect.SyncPull)
        is LibraryEvent.SyncKeyLoaded -> state.copy(syncKey = event.key).reduction()
        is LibraryEvent.SyncSucceeded -> state.copy(
            syncBusy = false,
            syncMessage = event.message,
            bannerMessage = event.message,
        ).reduction()

        is LibraryEvent.SyncFailed -> {
            val message = event.message ?: "同步失败"
            state.copy(syncBusy = false, syncMessage = message)
                .reduction(LibraryEffect.Notify(message))
        }
    }

    private fun reload(state: LibraryState, keepRows: Boolean): LibraryReduction {
        val next = state.copy(
            phase = if (keepRows) LibraryLoadPhase.Refreshing else LibraryLoadPhase.Loading,
            errorMessage = null,
            bannerMessage = null,
            appendError = null,
            pendingRemovalId = null,
        )
        return next.reduction(LibraryEffect.Load(next.query(), append = false))
    }

    /** Retry reloads the first page, or the failed append page when rows exist. */
    private fun onRetry(state: LibraryState): LibraryReduction =
        if (state.items.isEmpty() || state.errorMessage != null) {
            reload(
                state.copy(errorMessage = null, appendError = null),
                keepRows = state.items.isNotEmpty(),
            )
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: LibraryState): LibraryReduction {
        // Appending continues after the token the previous page returned; there is
        // no offset to recompute, and retry reuses this exact token.
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != LibraryLoadPhase.Ready) return state.reduction()
        val next = state.copy(phase = LibraryLoadPhase.LoadingMore, appendError = null)
        return next.reduction(
            LibraryEffect.Load(next.query(PageAnchor.After(token)), append = true),
        )
    }

    private fun onLoaded(state: LibraryState, event: LibraryEvent.Loaded): LibraryReduction {
        val merged = if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            state.items + event.items.filter { known.add(it.id) }
        } else {
            event.items
        }
        val tags = (merged.flatMap { it.tags } + state.knownTags).distinct().sorted()
        val next = state.copy(
            items = merged,
            focusedId = threadFocusReconcile(
                merged.map { it.id },
                state.focusedId,
                state.items.indexOfFirst { it.id == state.focusedId },
            ),
            knownTags = tags,
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            totalCount = event.totalCount.coerceAtLeast(merged.size),
            typeCounts = if (event.typeCounts.isEmpty()) state.typeCounts else event.typeCounts,
            phase = LibraryLoadPhase.Ready,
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
        state: LibraryState,
        event: LibraryEvent.LoadFailed,
    ): LibraryReduction {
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
                phase = LibraryLoadPhase.Ready,
                appendError = event.message,
            )
        } else {
            state.copy(
                phase = LibraryLoadPhase.Ready,
                errorMessage = event.message,
                bannerMessage = null,
            )
        }
        return next.reduction()
    }

    private fun onSearchSubmitted(state: LibraryState): LibraryReduction {
        val query = state.searchQuery.trim()
        val next = state.copy(
            appliedQuery = query,
            searchOpen = query.isNotEmpty() || state.searchOpen,
            phase = LibraryLoadPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            typeCounts = emptyMap(),
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffect.Load(next.query(), append = false))
    }

    private fun onSearchDismissed(state: LibraryState): LibraryReduction {
        val hadQuery = state.appliedQuery.isNotEmpty()
        val next = state.copy(searchOpen = false, searchQuery = "", appliedQuery = "")
        if (!hadQuery) return next.reduction()
        val cleared = next.copy(
            phase = LibraryLoadPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            typeCounts = emptyMap(),
            detailId = null,
        )
        return cleared.reduction(LibraryEffect.Load(cleared.query(), append = false))
    }

    private fun onSelectType(state: LibraryState, type: LibraryType): LibraryReduction {
        if (type == state.type) return state.reduction()
        val next = state.copy(
            type = type,
            phase = LibraryLoadPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffect.Load(next.query(), append = false))
    }

    private fun onSelectTag(state: LibraryState, tag: String?): LibraryReduction {
        if (tag == state.selectedTag) return state.reduction()
        val next = state.copy(
            selectedTag = tag,
            phase = LibraryLoadPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffect.Load(next.query(), append = false))
    }

    private fun onClearFilters(state: LibraryState): LibraryReduction {
        if (!state.hasActiveFilters) return state.reduction()
        val next = state.copy(
            type = LibraryType.All,
            selectedTag = null,
            searchOpen = false,
            searchQuery = "",
            appliedQuery = "",
            phase = LibraryLoadPhase.Loading,
            items = emptyList(),
            nextToken = null,
            hasMore = false,
            totalCount = 0,
            pendingRemovalId = null,
            detailId = null,
            lastRemoved = null,
        )
        return next.reduction(LibraryEffect.Load(next.query(), append = false))
    }

    private fun LibraryState.moveFocus(delta: Int): LibraryReduction = copy(
        focusedId = threadFocusMove(items.map { it.id }, focusedId, delta),
    ).reduction()

    private fun onOpenInPane(state: LibraryState, id: String): LibraryReduction {
        if (state.item(id) == null) return state.reduction()
        return state.copy(
            focusedId = id,
            selectedId = id,
            detailId = null,
            pendingRemovalId = null,
        ).reduceOpenContent()
    }

    private fun onItemClicked(state: LibraryState, id: String): LibraryReduction {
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
    private fun LibraryState.reduceOpenContent(): LibraryReduction {
        val item = focusedId?.let(::item) ?: return reduction()
        return when {
            item.opensThread || item.opensArticle -> reduction(LibraryEffect.OpenItem(item))
            item.opensLink -> reduction(LibraryEffect.OpenLink(item.url.orEmpty()))
            else -> reduction()
        }
    }

    private fun onOpenContent(state: LibraryState): LibraryReduction {
        val item = state.detailItem ?: return state.reduction()
        return when {
            item.opensThread || item.opensArticle ->
                state.reduction(LibraryEffect.OpenItem(item))

            item.opensLink -> state.reduction(LibraryEffect.OpenLink(item.url.orEmpty()))
            else -> state.reduction()
        }
    }

    private fun onCopyLink(state: LibraryState): LibraryReduction {
        val link = state.detailItem?.url?.takeIf { it.isNotBlank() } ?: return state.reduction()
        return state.reduction(LibraryEffect.CopyLink(link))
    }

    private fun onRequestRemove(state: LibraryState, id: String): LibraryReduction {
        if (state.item(id) == null) return state.reduction()
        return state.copy(pendingRemovalId = id).reduction()
    }

    private fun onConfirmRemove(state: LibraryState): LibraryReduction {
        val id = state.pendingRemovalId ?: return state.reduction()
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.copy(pendingRemovalId = null).reduction()
        val item = state.items[index]
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            pendingRemovalId = null,
            lastRemoved = RemovedLibraryItem(index, item),
            detailId = state.detailId?.takeUnless { it == id },
            selectedId = state.selectedId?.takeUnless { it == id },
        ).reduction(LibraryEffect.RemoveBookmark(item))
    }

    private fun onRemoved(state: LibraryState, id: String): LibraryReduction {
        // The confirm step already dropped the row; this only lands any raced copy
        // and keeps the undo bar for [lastRemoved].
        val next = state.copy(items = state.items.filterNot { it.id == id })
        return next.reduction()
    }

    private fun onRemoveFailed(
        state: LibraryState,
        event: LibraryEvent.RemoveFailed,
    ): LibraryReduction {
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
        ).reduction(LibraryEffect.Notify(event.message ?: "移除收藏失败，已恢复"))
    }

    private fun onUndoRemove(state: LibraryState): LibraryReduction {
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
            LibraryEffect.RestoreBookmark(removed.item.bookmark),
            LibraryEffect.Notify("已撤销移除"),
        )
    }

    private fun onRestoreFailed(
        state: LibraryState,
        event: LibraryEvent.RestoreFailed,
    ): LibraryReduction {
        // The re-inserted row is not in the repository: drop it again instead of
        // showing a row that will vanish on the next reload.
        return state.copy(
            items = state.items.filterNot { it.id == event.id },
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            bannerMessage = event.message ?: "撤销失败",
        ).reduction(LibraryEffect.Notify(event.message ?: "撤销失败"))
    }
}

internal fun LibraryState.reduction(vararg effects: LibraryEffect): LibraryReduction =
    LibraryReduction(this, effects.toList())
