package ai.saniou.thread.v2.library

/**
 * Library reducer handlers for multi-select and bulk delete.
 *
 * Bulk delete is optimistic like the single-row one: the rows leave the list, the
 * store removes each row, a partial failure restores only the rows that survived,
 * and undo re-inserts exactly the stored bookmarks that were removed.
 */

// ---- Multi-select + bulk delete ----

/**
 * Enters/leaves multi-select.
 *
 * Leaving drops the selection: a set of rows the bar no longer shows would
 * act on rows the user cannot see any more.
 */
internal fun onToggleSelectionMode(state: LibraryStateV2): LibraryReductionV2 =
    if (state.selectionMode) {
        state.copy(selectionMode = false, selectedIds = emptySet(), bulkConfirmOpen = false)
            .reduction()
    } else {
        state.copy(
            selectionMode = true,
            selectedIds = emptySet(),
            bulkConfirmOpen = false,
            detailId = null,
            metaId = null,
            pendingRemovalId = null,
        ).reduction()
    }

internal fun onToggleSelection(state: LibraryStateV2, id: String): LibraryReductionV2 {
    if (state.item(id) == null) return state.reduction()
    val selected = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
    return state.copy(selectedIds = selected, bulkConfirmOpen = false).reduction()
}

internal fun onSelectAllLoaded(state: LibraryStateV2): LibraryReductionV2 {
    val allLoaded = state.items.mapTo(LinkedHashSet()) { it.id }
    val everythingSelected = state.selectedIds.containsAll(allLoaded)
    return state.copy(selectedIds = if (everythingSelected) emptySet() else allLoaded)
        .reduction()
}

internal fun onRequestBulkRemove(state: LibraryStateV2): LibraryReductionV2 {
    if (state.selectedItems.isEmpty()) return state.reduction()
    return state.copy(bulkConfirmOpen = true).reduction()
}

/**
 * Bulk delete is optimistic like the per-row one: the rows leave the list, the
 * store removes each row and reports failures, and undo re-inserts exactly the
 * stored bookmarks that were removed.
 */
internal fun onConfirmBulkRemove(state: LibraryStateV2): LibraryReductionV2 {
    val victims = state.selectedItems
    if (victims.isEmpty()) return state.copy(bulkConfirmOpen = false).reduction()
    val ids = victims.mapTo(HashSet()) { it.id }
    val removed = victims.map { item ->
        RemovedLibraryItemV2(state.items.indexOf(item), item)
    }
    return state.copy(
        items = state.items.filterNot { it.id in ids },
        totalCount = (state.totalCount - victims.size).coerceAtLeast(0),
        bulkConfirmOpen = false,
        selectionMode = false,
        selectedIds = emptySet(),
        lastBulkRemoved = removed,
        detailId = state.detailId?.takeUnless { it in ids },
        selectedId = state.selectedId?.takeUnless { it in ids },
        metaId = state.metaId?.takeUnless { it in ids },
        bannerMessage = null,
    ).reduction(LibraryEffectV2.RemoveBookmarks(victims))
}

internal fun onBulkRemoved(state: LibraryStateV2, ids: List<String>): LibraryReductionV2 {
    val gone = ids.toSet()
    return state.copy(items = state.items.filterNot { it.id in gone }).reduction()
}

/**
 * A partial bulk failure restores only the rows the store could not delete, in
 * their original order, and says how many failed. The rows that did delete stay
 * deleted — putting them back would show rows that no longer exist.
 */
internal fun onBulkRemoveFailed(
    state: LibraryStateV2,
    event: LibraryEventV2.BulkRemoveFailed,
): LibraryReductionV2 {
    val failed = event.ids.toSet()
    val restored = state.lastBulkRemoved
        .filter { it.item.id in failed && state.items.none { row -> row.id == it.item.id } }
    val items = state.items.toMutableList()
    restored.sortedBy { it.index }.forEach { removed ->
        items.add(removed.index.coerceIn(0, items.size), removed.item)
    }
    val message = event.message ?: "有 ${failed.size} 条收藏未能移除，已恢复"
    return state.copy(
        items = items,
        totalCount = (state.totalCount + restored.size).coerceAtLeast(items.size),
        lastBulkRemoved = state.lastBulkRemoved.filterNot { it.item.id in failed },
        bannerMessage = message,
    ).reduction(LibraryEffectV2.Notify(message))
}

internal fun onUndoBulkRemove(state: LibraryStateV2): LibraryReductionV2 {
    val removed = state.lastBulkRemoved
    if (removed.isEmpty()) return state.reduction()
    val items = state.items.toMutableList()
    removed.sortedBy { it.index }.forEach { row ->
        if (items.none { it.id == row.item.id }) {
            items.add(row.index.coerceIn(0, items.size), row.item)
        }
    }
    return state.copy(
        items = items,
        totalCount = (state.totalCount + removed.size).coerceAtLeast(items.size),
        lastBulkRemoved = emptyList(),
        bannerMessage = "已撤销移除 ${removed.size} 条",
    ).reduction(
        LibraryEffectV2.RestoreBookmarks(removed.map { it.item.bookmark }),
        LibraryEffectV2.Notify("已撤销移除"),
    )
}
