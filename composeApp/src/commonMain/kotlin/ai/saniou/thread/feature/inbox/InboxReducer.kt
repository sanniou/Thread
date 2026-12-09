package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.coreui.components.patterns.threadFocusReconcile
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure Inbox reducer: filter/paging merges, optimistic mark-read/delete,
 * detail and mute-sheet transitions. I/O is returned as [InboxEffect] so
 * tests assert state and effects separately.
 */
object InboxReducer {

    fun reduce(state: InboxState, event: InboxEvent): InboxReduction = when (event) {
        is InboxEvent.Loaded -> onLoaded(state, event)
        is InboxEvent.LoadFailed -> onLoadFailed(state, event)
        is InboxEvent.CountsLoaded -> onCountsLoaded(state, event)
        InboxEvent.Refresh -> onRefresh(state)
        InboxEvent.Retry -> onRetry(state)
        InboxEvent.LoadMore -> onLoadMore(state)
        is InboxEvent.SelectFilter -> onSelectFilter(state, event.filter)
        is InboxEvent.ItemClicked -> onItemClicked(state, event.id)
        InboxEvent.FocusNext -> state.moveFocus(1)
        InboxEvent.FocusPrevious -> state.moveFocus(-1)
        InboxEvent.FocusFirst -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = false),
        ).reduction()
        InboxEvent.FocusLast -> state.copy(
            focusedId = threadFocusEdge(state.items.map { it.id }, last = true),
        ).reduction()
        InboxEvent.OpenFocused -> state.focusedId
            ?.let { onItemClicked(state, it) }
            ?: state.reduction()

        InboxEvent.OpenFocusedInPane -> onOpenFocusedInPane(state)
        InboxEvent.CloseDetail -> state.copy(detailId = null).reduction()
        InboxEvent.OpenContent -> onOpenContent(state)
        InboxEvent.CopyLink -> onCopyLink(state)
        is InboxEvent.MarkRead -> onMarkRead(state, event.id)
        is InboxEvent.MarkReadSettled -> state.copy(markReadBackup = null).reduction()
        is InboxEvent.MarkReadFailed -> onMarkReadFailed(state, event)
        InboxEvent.MarkAllRead -> onMarkAllRead(state)
        InboxEvent.MarkAllReadSettled -> state.copy(readBackup = null).reduction()
        is InboxEvent.MarkAllReadFailed -> onMarkAllReadFailed(state, event)
        is InboxEvent.ServerReadFailed -> state.onServerReadFailed(event.failures)
        is InboxEvent.RetryServerRead -> state.onRetryServerRead(event.failure)
        is InboxEvent.ServerReadRetrySettled -> state.onServerReadRetrySettled(event.failure)
        is InboxEvent.ServerReadRetryFailed -> state.onServerReadRetryFailed(event.failure)
        is InboxEvent.DismissServerReadFailure ->
            state.dismissServerReadFailure(event.sourceId)

        is InboxEvent.NoticeLoaded -> state.copy(
            notice = event.notice,
            noticeError = null,
        ).reduction()

        InboxEvent.DismissNotice -> state.onDismissNotice()
        is InboxEvent.NoticeDismissed -> state.copy(
            notice = state.notice?.let { notice ->
                if (notice.id == event.id) notice.copy(read = true) else notice
            },
            noticeDismissing = false,
            noticeError = null,
        ).reduction()

        is InboxEvent.NoticeDismissFailed -> state.copy(
            noticeDismissing = false,
            noticeError = event.message ?: "标记公告已读失败",
        ).reduction(InboxEffect.Notify(event.message ?: "标记公告已读失败"))
        is InboxEvent.Delete -> onDelete(state, event.id)
        is InboxEvent.DeleteFailed -> onDeleteFailed(state, event)
        InboxEvent.UndoDelete -> onUndoDelete(state)
        is InboxEvent.RestoreFailed -> onRestoreFailed(state, event)
        InboxEvent.DismissUndo -> state.copy(deleted = null).reduction()
        InboxEvent.OpenMutes -> state.copy(
            muteSheetOpen = true,
            muteSourcesLoading = state.muteSources.isEmpty(),
            muteError = null,
        ).reduction(
            InboxEffect.LoadMutes,
        )

        InboxEvent.CloseMutes -> state.copy(muteSheetOpen = false).reduction()
        InboxEvent.RetryMutes -> state.copy(muteSourcesLoading = true, muteError = null)
            .reduction(InboxEffect.LoadMutes)

        is InboxEvent.MutesLoaded -> state.copy(
            muteSources = event.sources,
            muteSourcesLoading = false,
            muteError = null,
        ).reduction()

        is InboxEvent.MutesFailed -> state.copy(
            muteSourcesLoading = false,
            muteError = event.message,
        ).reduction()

        is InboxEvent.SetSourceMuted -> onSetSourceMuted(state, event)
        is InboxEvent.MuteSettled -> onMuteSettled(state, event)
        is InboxEvent.MuteFailed -> onMuteFailed(state, event)
        InboxEvent.SyncNow -> onSyncNow(state)
        is InboxEvent.SyncStatusChanged -> onSyncStatusChanged(state, event.status)
    }

    /** No local "running" flag: the manual pass is only shown once the sync reports it. */
    private fun onSyncNow(state: InboxState): InboxReduction =
        if (state.sync == null) state.reduction() else state.reduction(InboxEffect.RunSync)

    private fun onSyncStatusChanged(
        state: InboxState,
        status: InboxSyncStatus,
    ): InboxReduction {
        val wasRunning = state.sync?.running == true
        val next = state.copy(sync = status)
        // A finished pass that wrote rows changed the database behind the loaded
        // window, so the first page and the chip counts are re-read. Nothing is
        // re-read for a pass that wrote nothing (e.g. all sources skipped).
        val wroteRows = wasRunning && !status.running && status.upserted > 0
        return if (wroteRows && state.phase == InboxLoadPhase.Ready) {
            next.reduction(
                InboxEffect.Load(next.filter, PageAnchor.Start, append = false),
                InboxEffect.LoadCounts,
            )
        } else {
            next.reduction()
        }
    }

    private fun onLoaded(state: InboxState, event: InboxEvent.Loaded): InboxReduction {
        val merged = if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            state.items + event.items.filter { known.add(it.id) }
        } else {
            event.items
        }
        // The next position is the token the SQL proved, never an offset derived
        // from the row count: a page that merged duplicates cannot make the next
        // request re-read or skip rows.
        val next = state.copy(
            items = merged,
            focusedId = threadFocusReconcile(
                merged.map { it.id },
                state.focusedId,
                state.items.indexOfFirst { it.id == state.focusedId },
            ),
            counts = event.counts,
            totalCount = event.totalCount.coerceAtLeast(merged.size),
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            loadingMore = false,
            phase = InboxLoadPhase.Ready,
            errorMessage = null,
            appendError = null,
            deleted = state.deleted?.takeIf { deleted ->
                merged.none { it.id == deleted.item.id }
            },
            detailId = state.detailId?.takeIf { id -> merged.any { it.id == id } },
            readBackup = null,
            markReadBackup = null,
        )
        return next.reduction()
    }

    private fun onLoadFailed(
        state: InboxState,
        event: InboxEvent.LoadFailed,
    ): InboxReduction {
        if (event.staleToken) {
            // The token does not describe this filter any more: restart the first
            // page and drop it instead of reusing it.
            return state.copy(
                items = emptyList(),
                totalCount = 0,
                nextToken = null,
                hasMore = false,
                phase = InboxLoadPhase.Loading,
                errorMessage = null,
                appendError = null,
                loadingMore = false,
                detailId = null,
                deleted = null,
            ).reduction(InboxEffect.Load(state.filter, PageAnchor.Start, append = false))
        }
        val next = if (event.append) {
            state.copy(
                phase = InboxLoadPhase.Ready,
                appendError = event.message,
                loadingMore = false,
            )
        } else {
            state.copy(phase = InboxLoadPhase.Ready, errorMessage = event.message)
        }
        return next.reduction()
    }

    private fun onCountsLoaded(
        state: InboxState,
        event: InboxEvent.CountsLoaded,
    ): InboxReduction = state.copy(counts = event.counts).reduction()

    private fun onRefresh(state: InboxState): InboxReduction {
        // Keep rows visible; a new generation replaces them when the page lands.
        val next = state.copy(
            phase = if (state.items.isEmpty()) InboxLoadPhase.Loading else InboxLoadPhase.Ready,
            errorMessage = null,
            appendError = null,
            loadingMore = false,
        )
        return next.reduction(
            InboxEffect.Load(next.filter, PageAnchor.Start, append = false),
        )
    }

    private fun onRetry(state: InboxState): InboxReduction =
        if (state.items.isEmpty() || state.errorMessage != null) {
            state.copy(
                phase = InboxLoadPhase.Loading,
                errorMessage = null,
                appendError = null,
            ).reduction(InboxEffect.Load(state.filter, PageAnchor.Start, append = false))
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: InboxState): InboxReduction {
        // Appending continues after the token the previous page returned; retry
        // reuses this exact token.
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != InboxLoadPhase.Ready || state.loadingMore) return state.reduction()
        val next = state.copy(appendError = null, loadingMore = true)
        return next.reduction(
            InboxEffect.Load(next.filter, PageAnchor.After(token), append = true),
        )
    }

    private fun onSelectFilter(
        state: InboxState,
        filter: InboxFilterKind,
    ): InboxReduction {
        if (filter == state.filter) return state.reduction()
        val next = state.copy(
            filter = filter,
            items = emptyList(),
            totalCount = 0,
            nextToken = null,
            hasMore = false,
            phase = InboxLoadPhase.Loading,
            errorMessage = null,
            appendError = null,
            loadingMore = false,
            deleted = null,
            detailId = null,
            readBackup = null,
            markReadBackup = null,
        )
        return next.reduction(InboxEffect.Load(filter, PageAnchor.Start, append = false))
    }

    private fun InboxState.moveFocus(delta: Int): InboxReduction = copy(
        focusedId = threadFocusMove(items.map { it.id }, focusedId, delta),
    ).reduction()

    private fun onItemClicked(state: InboxState, id: String): InboxReduction {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.copy(detailId = id, focusedId = id).reduction()
        val updated = item.copy(read = true)
        return state.copy(
            items = state.items.replaced(updated),
            counts = state.counts.withUnread(state.counts.unread - 1),
            detailId = id,
            focusedId = id,
            markReadBackup = MarkReadBackup(id, item.read, state.counts),
        ).reduction(InboxEffect.PersistRead(id, item.sourceId))
    }

    private fun onOpenFocusedInPane(state: InboxState): InboxReduction {
        val item = state.focusedId?.let(state::item) ?: return state.reduction()
        if (!item.canOpenContent) return onItemClicked(state, item.id)
        return state.copy(detailId = item.id, focusedId = item.id)
            .reduction(InboxEffect.OpenItem(item))
    }

    private fun onOpenContent(state: InboxState): InboxReduction {
        val item = state.detailItem ?: return state.reduction()
        if (!item.canOpenContent) return state.reduction()
        return state.reduction(InboxEffect.OpenItem(item))
    }

    private fun onCopyLink(state: InboxState): InboxReduction {
        val link = state.detailItem?.canonicalUrl ?: return state.reduction()
        // No success notice here: the clipboard may refuse the text, and the store is the
        // only place that knows. It reports 「已复制链接」 or the platform's failure.
        return state.reduction(InboxEffect.CopyLink(link))
    }

    private fun onMarkRead(state: InboxState, id: String): InboxReduction {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.reduction()
        val updated = item.copy(read = true)
        return state.copy(
            items = state.items.replaced(updated),
            counts = state.counts.withUnread(state.counts.unread - 1),
            markReadBackup = MarkReadBackup(id, item.read, state.counts),
        ).reduction(InboxEffect.PersistRead(id, item.sourceId))
    }

    private fun onMarkReadFailed(
        state: InboxState,
        event: InboxEvent.MarkReadFailed,
    ): InboxReduction {
        val item = state.item(event.id) ?: return state.reduction()
        val backup = state.markReadBackup?.takeIf { it.id == event.id }
        val previous = backup?.read ?: item.event.isRead
        val next = state.copy(
            items = state.items.replaced(item.copy(read = previous)),
            counts = backup?.counts ?: state.counts,
            markReadBackup = null,
        )
        return next.reduction(InboxEffect.Notify(event.message ?: "标记已读失败"))
    }

    private fun onMarkAllRead(state: InboxState): InboxReduction {
        // The button is driven by the database unread count, which can exceed the
        // loaded window; gate on the count, not on the rows in memory.
        if (state.counts.unread == 0 && state.items.none { !it.read }) return state.reduction()
        val backup = state.items.associate { it.id to it.read }
        val next = state.copy(
            items = state.items.map { it.copy(read = true) },
            counts = state.counts.withUnread(0),
            readBackup = backup,
        )
        return next.reduction(InboxEffect.PersistAllRead(state.filter))
    }

    private fun onMarkAllReadFailed(
        state: InboxState,
        event: InboxEvent.MarkAllReadFailed,
    ): InboxReduction {
        val backup = state.readBackup
        val restored = if (backup == null) {
            state.items
        } else {
            state.items.map { item -> item.copy(read = backup[item.id] ?: item.read) }
        }
        return state.copy(items = restored, readBackup = null).reduction(
            InboxEffect.LoadCounts,
            InboxEffect.Notify(event.message ?: "全部标为已读失败"),
        )
    }

    private fun onDelete(state: InboxState, id: String): InboxReduction {
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.reduction()
        val item = state.items[index]
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            counts = state.counts.without(item),
            deleted = DeletedInboxItem(index, item, state.counts, state.totalCount),
            detailId = state.detailId?.takeUnless { it == id },
        ).reduction(InboxEffect.DeleteRow(item))
    }

    private fun onDeleteFailed(
        state: InboxState,
        event: InboxEvent.DeleteFailed,
    ): InboxReduction {
        val deleted = state.deleted?.takeIf { it.item.id == event.id }
        val restored = if (deleted != null && state.items.none { it.id == event.id }) {
            state.items.toMutableList().apply {
                add(deleted.index.coerceIn(0, size), deleted.item)
            }
        } else {
            state.items
        }
        return state.copy(
            items = restored,
            counts = deleted?.counts ?: state.counts,
            totalCount = deleted?.totalCount ?: state.totalCount,
            deleted = null,
        ).reduction(InboxEffect.Notify(event.message ?: "删除失败，已恢复"))
    }

    private fun onUndoDelete(state: InboxState): InboxReduction {
        val deleted = state.deleted ?: return state.reduction()
        val restored = if (state.items.none { it.id == deleted.item.id }) {
            state.items.toMutableList().apply {
                add(deleted.index.coerceIn(0, size), deleted.item)
            }
        } else {
            state.items
        }
        return state.copy(
            items = restored,
            counts = deleted.counts,
            totalCount = deleted.totalCount,
            deleted = null,
        ).reduction(
            InboxEffect.RestoreRow(deleted.item.event),
            InboxEffect.Notify("已撤销删除"),
        )
    }

    private fun onRestoreFailed(
        state: InboxState,
        event: InboxEvent.RestoreFailed,
    ): InboxReduction = state.copy(
        items = state.items.filterNot { it.id == event.id },
    ).reduction(InboxEffect.Notify(event.message ?: "撤销删除失败"))

    private fun onSetSourceMuted(
        state: InboxState,
        event: InboxEvent.SetSourceMuted,
    ): InboxReduction {
        val source = state.muteSource(event.sourceId) ?: return state.reduction()
        if (source.muted == event.muted) return state.reduction()
        val updated = state.muteSources.map {
            if (it.sourceId == event.sourceId) it.copy(muted = event.muted) else it
        }
        return state.copy(
            muteSources = updated,
            muteSavingSourceIds = state.muteSavingSourceIds + event.sourceId,
            muteError = null,
        ).reduction(InboxEffect.PersistMute(event.sourceId, event.muted))
    }

    private fun onMuteSettled(
        state: InboxState,
        event: InboxEvent.MuteSettled,
    ): InboxReduction {
        val next = state.copy(
            muteSavingSourceIds = state.muteSavingSourceIds - event.sourceId,
        )
        // Muting is a real repository change: the DB now filters those rows, so
        // the list and the chip counts are re-read instead of hiding rows locally.
        return next.reduction(
            InboxEffect.Load(next.filter, PageAnchor.Start, append = false),
        )
    }

    private fun onMuteFailed(
        state: InboxState,
        event: InboxEvent.MuteFailed,
    ): InboxReduction {
        val updated = state.muteSources.map {
            if (it.sourceId == event.sourceId) it.copy(muted = !it.muted) else it
        }
        return state.copy(
            muteSources = updated,
            muteSavingSourceIds = state.muteSavingSourceIds - event.sourceId,
            muteError = event.message ?: "保存屏蔽设置失败",
        ).reduction(InboxEffect.Notify(event.message ?: "保存屏蔽设置失败"))
    }
}

internal fun InboxState.reduction(vararg effects: InboxEffect): InboxReduction =
    InboxReduction(this, effects.toList())

private fun List<InboxItem>.replaced(item: InboxItem): List<InboxItem> =
    map { if (it.id == item.id) item else it }

private fun InboxFilterCounts.withUnread(unread: Int): InboxFilterCounts =
    copy(unread = unread.coerceAtLeast(0))

private fun InboxFilterCounts.without(item: InboxItem): InboxFilterCounts = copy(
    all = (all - 1).coerceAtLeast(0),
    unread = if (item.read) unread else (unread - 1).coerceAtLeast(0),
    mentions = if (item.mention) (mentions - 1).coerceAtLeast(0) else mentions,
    system = if (item.system) (system - 1).coerceAtLeast(0) else system,
)
