package ai.saniou.thread.v2.inbox

/**
 * Pure Inbox reducer: filters, optimistic mark-read/delete and rollback. I/O is
 * returned as [InboxEffectV2] so tests assert state and effects separately.
 */
object InboxReducerV2 {

    fun reduce(state: InboxStateV2, event: InboxEventV2): InboxReductionV2 = when (event) {
        is InboxEventV2.Loaded -> onLoaded(state, event)
        is InboxEventV2.LoadFailed -> state.copy(
            phase = InboxLoadPhaseV2.Ready,
            errorMessage = if (state.items.isEmpty()) event.message else null,
        ).reduction()

        InboxEventV2.Retry -> state.copy(
            phase = if (state.items.isEmpty()) InboxLoadPhaseV2.Loading else InboxLoadPhaseV2.Ready,
            errorMessage = null,
        ).reduction()

        is InboxEventV2.SelectFilter -> state.copy(filter = event.filter).reduction()
        is InboxEventV2.ItemClicked -> onItemClicked(state, event.id)
        is InboxEventV2.MarkRead -> onMarkRead(state, event.id)
        is InboxEventV2.MarkReadFailed -> onMarkReadFailed(state, event)
        InboxEventV2.MarkAllRead -> onMarkAllRead(state)
        is InboxEventV2.MarkAllReadFailed -> onMarkAllReadFailed(state, event)
        is InboxEventV2.Delete -> onDelete(state, event.id)
        is InboxEventV2.DeleteFailed -> onDeleteFailed(state, event)
        InboxEventV2.UndoDelete -> onUndoDelete(state)
        InboxEventV2.DismissUndo -> state.copy(deleted = null).reduction()
    }

    private fun onLoaded(state: InboxStateV2, event: InboxEventV2.Loaded): InboxReductionV2 {
        // Restore the row that is mid-undo if the repository emission still excludes
        // it (the upsert may land after the next observe emission).
        val items = event.items
        val next = state.copy(
            items = items,
            phase = InboxLoadPhaseV2.Ready,
            errorMessage = null,
            deleted = state.deleted?.takeIf { deletedItem ->
                items.none { it.id == deletedItem.item.id }
            },
            readBackup = null,
            markReadBackup = null,
        )
        return next.reduction()
    }

    private fun onItemClicked(state: InboxStateV2, id: String): InboxReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.reduction(InboxEffectV2.OpenItem(item))
        val updated = item.copy(read = true)
        return state.copy(items = state.items.replaced(updated)).reduction(
            InboxEffectV2.OpenItem(updated),
            InboxEffectV2.PersistRead(id),
        )
    }

    private fun onMarkRead(state: InboxStateV2, id: String): InboxReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.reduction()
        val updated = item.copy(read = true)
        return state.copy(
            items = state.items.replaced(updated),
            markReadBackup = MarkReadBackupV2(id, item.read),
        ).reduction(
            InboxEffectV2.PersistRead(id),
        )
    }

    private fun onMarkReadFailed(
        state: InboxStateV2,
        event: InboxEventV2.MarkReadFailed,
    ): InboxReductionV2 {
        val item = state.item(event.id) ?: return state.reduction()
        val previous = state.markReadBackup?.takeIf { it.id == event.id }?.read
            ?: item.event.isRead
        val next = state.copy(
            items = state.items.replaced(item.copy(read = previous)),
            markReadBackup = null,
        )
        return next.reduction(InboxEffectV2.Notify(event.message ?: "标记已读失败"))
    }

    private fun onMarkAllRead(state: InboxStateV2): InboxReductionV2 {
        if (state.items.none { !it.read }) return state.reduction()
        val backup = state.items.associate { it.id to it.read }
        val next = state.copy(
            items = state.items.map { it.copy(read = true) },
            readBackup = backup,
        )
        return next.reduction(InboxEffectV2.PersistAllRead)
    }

    private fun onMarkAllReadFailed(
        state: InboxStateV2,
        event: InboxEventV2.MarkAllReadFailed,
    ): InboxReductionV2 {
        val backup = state.readBackup
        val restored = if (backup == null) {
            state.items
        } else {
            state.items.map { item -> item.copy(read = backup[item.id] ?: item.read) }
        }
        return state.copy(items = restored, readBackup = null).reduction(
            InboxEffectV2.Notify(event.message ?: "全部标为已读失败"),
        )
    }

    private fun onDelete(state: InboxStateV2, id: String): InboxReductionV2 {
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.reduction()
        val item = state.items[index]
        return state.copy(
            items = state.items.filterNot { it.id == id },
            deleted = DeletedInboxItemV2(index, item),
        ).reduction(InboxEffectV2.DeleteRow(item))
    }

    private fun onDeleteFailed(
        state: InboxStateV2,
        event: InboxEventV2.DeleteFailed,
    ): InboxReductionV2 {
        val deleted = state.deleted?.takeIf { it.item.id == event.id }
        val restored = if (deleted != null && state.items.none { it.id == event.id }) {
            state.items.toMutableList().apply {
                add(deleted.index.coerceIn(0, size), deleted.item)
            }
        } else {
            state.items
        }
        return state.copy(items = restored, deleted = null).reduction(
            InboxEffectV2.Notify(event.message ?: "删除失败，已恢复"),
        )
    }

    private fun onUndoDelete(state: InboxStateV2): InboxReductionV2 {
        val deleted = state.deleted ?: return state.reduction()
        val restored = if (state.items.none { it.id == deleted.item.id }) {
            state.items.toMutableList().apply {
                add(deleted.index.coerceIn(0, size), deleted.item)
            }
        } else {
            state.items
        }
        return state.copy(items = restored, deleted = null).reduction(
            InboxEffectV2.RestoreRow(deleted.item.event),
            InboxEffectV2.Notify("已撤销删除"),
        )
    }
}

private fun InboxStateV2.reduction(vararg effects: InboxEffectV2): InboxReductionV2 =
    InboxReductionV2(this, effects.toList())

private fun List<InboxItemV2>.replaced(item: InboxItemV2): List<InboxItemV2> =
    map { if (it.id == item.id) item else it }
