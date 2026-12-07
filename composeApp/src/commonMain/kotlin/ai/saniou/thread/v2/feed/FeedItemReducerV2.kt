package ai.saniou.thread.v2.feed

/**
 * Row-level feed transitions: open, save/read toggles, hide-with-undo,
 * selection and clipboard/share. Pure functions in the same package so
 * [FeedReducerV2] can dispatch to them without a second state owner.
 */

internal fun onItemClicked(state: FeedStateV2, event: FeedEventV2.ItemClicked): FeedReductionV2 {
    if (!state.selectionMode) {
        val item = state.item(event.id) ?: return state.reduction()
        return state.copy(focusedId = event.id).reduction(FeedEffectV2.OpenItem(item))
    }
    val anchor = state.selectionAnchorId
    val selected = when {
        event.range && anchor != null -> rangeSelection(state, anchor, event.id)
        else -> state.selectedIds.toggle(event.id)
    }
    return state.copy(
        focusedId = event.id,
        selectedIds = selected,
        selectionAnchorId = if (event.range) anchor else event.id,
    ).reduction()
}

internal fun onItemLongPressed(state: FeedStateV2, id: String): FeedReductionV2 {
    if (state.item(id) == null) return state.reduction()
    return state.copy(menuItemId = id).reduction()
}

internal fun onToggleSaved(state: FeedStateV2, id: String): FeedReductionV2 {
    val item = state.item(id) ?: return state.reduction()
    val saved = !item.saved
    val updated = item.copy(saved = saved)
    val next = state.copy(items = state.items.replaced(updated), menuItemId = null)
    return next.reduction(
        FeedEffectV2.PersistSaved(updated, saved),
        FeedEffectV2.Notify(if (saved) "已收藏" else "已取消收藏"),
    )
}

internal fun onSaveFailed(state: FeedStateV2, event: FeedEventV2.SaveFailed): FeedReductionV2 {
    val item = state.item(event.id) ?: return state.reduction()
    val reverted = item.copy(saved = !item.saved)
    return state.copy(items = state.items.replaced(reverted)).reduction(
        FeedEffectV2.Notify(event.message ?: "收藏失败，已还原"),
    )
}

internal fun onToggleRead(state: FeedStateV2, id: String): FeedReductionV2 {
    val item = state.item(id) ?: return state.reduction()
    val read = item.unread
    val updated = item.copy(unread = !read, visited = read)
    val next = state.copy(items = state.items.replaced(updated), menuItemId = null)
    return next.reduction(FeedEffectV2.PersistRead(updated, read))
}

/**
 * Read state is a local marker, but the write can still fail (a locked database,
 * a cancelled visit). Rolling the dot back is the only honest outcome: the row
 * must not keep claiming a read that never landed.
 */
internal fun onReadFailed(state: FeedStateV2, event: FeedEventV2.ReadFailed): FeedReductionV2 {
    val item = state.item(event.id) ?: return state.reduction()
    val reverted = item.copy(unread = !item.unread, visited = !item.visited)
    return state.copy(items = state.items.replaced(reverted)).reduction(
        FeedEffectV2.Notify(event.message ?: "标记已读失败，已还原"),
    )
}

/**
 * Bulk “mark all read”.
 *
 * The rows flip immediately (the reader asked for a list with no unread dots), but the write
 * is real: every visible unread row is handed to the port, and [onMarkAllReadFinished] puts
 * back exactly the ones that did not land. Only unread rows are sent — re-marking an already
 * read row would be a write nobody asked for.
 */
internal fun onMarkAllRead(state: FeedStateV2): FeedReductionV2 {
    val unread = state.items.filter { it.unread }
    if (unread.isEmpty()) return state.reduction()
    val next = state.copy(
        items = state.items.map { if (it.unread) it.copy(unread = false, visited = true) else it },
        pendingReadIds = unread.mapTo(linkedSetOf()) { it.id },
        menuItemId = null,
    )
    return next.reduction(FeedEffectV2.PersistAllRead(unread))
}

/**
 * The bulk write answered. A partial result is reported as such — “saved 3 of 5” — and only
 * the failed rows go back to unread, so the list matches what is stored.
 */
internal fun onMarkAllReadFinished(
    state: FeedStateV2,
    outcome: FeedMarkAllReadOutcomeV2,
): FeedReductionV2 {
    val failed = outcome.failed.toSet()
    val restored = if (failed.isEmpty()) {
        state.items
    } else {
        state.items.map { item ->
            if (item.id in failed) item.copy(unread = true, visited = false) else item
        }
    }
    val message = if (outcome.isComplete) {
        "已标为已读（${outcome.saved.size} 条）"
    } else {
        val reason = outcome.firstError?.takeIf { it.isNotBlank() }?.let { "：$it" } ?: ""
        "已保存 ${outcome.saved.size} / ${outcome.requested} 条，${failed.size} 条未保存$reason"
    }
    return state.copy(items = restored, pendingReadIds = emptySet())
        .reduction(FeedEffectV2.Notify(message))
}

/**
 * The bulk write could not start at all; every row the reader saw flip comes back, because
 * nothing was stored. A port without a store answers here, never with a silent success.
 */
internal fun onMarkAllReadFailed(
    state: FeedStateV2,
    event: FeedEventV2.MarkAllReadFailed,
): FeedReductionV2 {
    val pending = state.pendingReadIds
    val restored = if (pending.isEmpty()) {
        state.items
    } else {
        state.items.map { item ->
            if (item.id in pending) item.copy(unread = true, visited = false) else item
        }
    }
    return state.copy(items = restored, pendingReadIds = emptySet()).reduction(
        FeedEffectV2.Notify(event.message ?: "全部标为已读失败"),
    )
}

internal fun onNotInterested(state: FeedStateV2, id: String): FeedReductionV2 {
    val index = state.items.indexOfFirst { it.id == id }
    if (index < 0) return state.reduction()
    val hidden = state.items[index]
    if (!state.supportsNotInterested(hidden)) return state.reduction()
    val next = state.copy(
        items = state.items.filterNot { it.id == id },
        hiddenItems = state.hiddenItems + HiddenFeedItemV2(index, hidden),
        hiddenByFilter = state.hiddenByFilter + 1,
        selectedIds = state.selectedIds - id,
        menuItemId = null,
    )
    return next.reduction(
        FeedEffectV2.PersistNotInterested(hidden),
        FeedEffectV2.Notify("已隐藏该条", undoItemId = id),
    )
}

internal fun onNotInterestedFailed(
    state: FeedStateV2,
    event: FeedEventV2.NotInterestedFailed,
): FeedReductionV2 {
    val hidden = state.hiddenItems.lastOrNull { it.item.id == event.id }
        ?: return state.reduction(FeedEffectV2.Notify(event.message ?: "操作失败"))
    return state.copy(
        items = state.items.insertAt(hidden.index, hidden.item),
        hiddenItems = state.hiddenItems.filterNot { it.item.id == event.id },
        hiddenByFilter = (state.hiddenByFilter - 1).coerceAtLeast(0),
    ).reduction(FeedEffectV2.Notify(event.message ?: "操作失败，已恢复"))
}

internal fun onUndoNotInterested(state: FeedStateV2, id: String): FeedReductionV2 {
    val hidden = state.hiddenItems.lastOrNull { it.item.id == id }
        ?: return state.reduction()
    return state.copy(
        items = state.items.insertAt(hidden.index, hidden.item),
        hiddenItems = state.hiddenItems.filterNot { it.item.id == id },
        hiddenByFilter = (state.hiddenByFilter - 1).coerceAtLeast(0),
    ).reduction(FeedEffectV2.Notify("已恢复"))
}

    internal fun onCopyLink(state: FeedStateV2, id: String): FeedReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.link.isBlank()) return state.reduction()
        // No success notice here: the clipboard may refuse the text, and the store is the
        // only place that knows. It reports 「链接已复制」 or the platform's failure.
        return state.copy(menuItemId = null)
            .reduction(FeedEffectV2.CopyToClipboard(item.link))
    }

internal fun onShare(state: FeedStateV2, id: String): FeedReductionV2 {
    val item = state.item(id) ?: return state.reduction()
    if (item.link.isBlank()) return state.reduction()
    return state.copy(menuItemId = null).reduction(
        FeedEffectV2.ShareItem(item.title, item.link),
    )
}

/**
 * Opens the row's board; the chip is the only caller.
 *
 * Both gates are repeated here: a row without a board identity has no route to open, and a
 * host that cannot navigate ([FeedStateV2.supportsChannelNavigation]) would silently drop
 * the effect, so the reducer refuses before the port is reached.
 */
internal fun onOpenChannel(
    state: FeedStateV2,
    event: FeedEventV2.OpenChannel,
): FeedReductionV2 {
    if (!state.supportsChannelNavigation) return state.reduction()
    if (event.channelId.isBlank()) return state.reduction()
    return state.copy(menuItemId = null).reduction(
        FeedEffectV2.OpenChannel(event.sourceId, event.channelId),
    )
}

internal fun onToggleSelectionMode(state: FeedStateV2): FeedReductionV2 {
    if (state.selectionMode) {
        return state.copy(
            selectionMode = false,
            selectedIds = emptySet(),
            selectionAnchorId = null,
            menuItemId = null,
        ).reduction()
    }
    return state.copy(
        selectionMode = true,
        selectedIds = emptySet(),
        selectionAnchorId = null,
        menuItemId = null,
    ).reduction()
}

internal fun onToggleSelected(state: FeedStateV2, id: String): FeedReductionV2 {
    if (state.item(id) == null) return state.reduction()
    val selected = state.selectedIds.toggle(id)
    return state.copy(
        selectionMode = selected.isNotEmpty() || state.selectionMode,
        selectedIds = selected,
        selectionAnchorId = id,
    ).reduction()
}

internal fun onMergeNewItems(state: FeedStateV2): FeedReductionV2 {
    val pending = state.pendingItems ?: return state.reduction()
    return state.copy(
        items = pending,
        pendingItems = null,
        newItems = 0,
        scrollToTopSignal = state.scrollToTopSignal + 1,
    ).reduction(FeedEffectV2.ScrollToTop)
}

private fun rangeSelection(state: FeedStateV2, anchorId: String, targetId: String): Set<String> {
    val from = state.items.indexOfFirst { it.id == anchorId }
    val to = state.items.indexOfFirst { it.id == targetId }
    if (from < 0 || to < 0) return state.selectedIds.toggle(targetId)
    val range = if (from <= to) from..to else to..from
    return state.selectedIds + range.map { state.items[it].id }
}

internal fun Set<String>.toggle(id: String): Set<String> =
    if (id in this) this - id else this + id

internal fun List<FeedItemV2>.replaced(item: FeedItemV2): List<FeedItemV2> =
    map { if (it.id == item.id) item else it }

internal fun List<FeedItemV2>.insertAt(index: Int, item: FeedItemV2): List<FeedItemV2> {
    if (any { it.id == item.id }) return this
    val target = index.coerceIn(0, size)
    return toMutableList().apply { add(target, item) }
}
