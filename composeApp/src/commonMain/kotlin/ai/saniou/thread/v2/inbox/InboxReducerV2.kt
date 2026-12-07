package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure Inbox reducer: filter/paging merges, optimistic mark-read/delete,
 * detail and mute-sheet transitions. I/O is returned as [InboxEffectV2] so
 * tests assert state and effects separately.
 */
object InboxReducerV2 {

    fun reduce(state: InboxStateV2, event: InboxEventV2): InboxReductionV2 = when (event) {
        is InboxEventV2.Loaded -> onLoaded(state, event)
        is InboxEventV2.LoadFailed -> onLoadFailed(state, event)
        is InboxEventV2.CountsLoaded -> onCountsLoaded(state, event)
        InboxEventV2.Refresh -> onRefresh(state)
        InboxEventV2.Retry -> onRetry(state)
        InboxEventV2.LoadMore -> onLoadMore(state)
        is InboxEventV2.SelectFilter -> onSelectFilter(state, event.filter)
        is InboxEventV2.ItemClicked -> onItemClicked(state, event.id)
        InboxEventV2.FocusNext -> state.moveFocus(1)
        InboxEventV2.FocusPrevious -> state.moveFocus(-1)
        InboxEventV2.FocusFirst -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = false),
        ).reduction()
        InboxEventV2.FocusLast -> state.copy(
            focusedId = threadFocusEdgeV2(state.items.map { it.id }, last = true),
        ).reduction()
        InboxEventV2.OpenFocused -> state.focusedId
            ?.let { onItemClicked(state, it) }
            ?: state.reduction()

        InboxEventV2.OpenFocusedInPane -> onOpenFocusedInPane(state)
        InboxEventV2.CloseDetail -> state.copy(detailId = null).reduction()
        InboxEventV2.OpenContent -> onOpenContent(state)
        InboxEventV2.CopyLink -> onCopyLink(state)
        is InboxEventV2.MarkRead -> onMarkRead(state, event.id)
        is InboxEventV2.MarkReadSettled -> state.copy(markReadBackup = null).reduction()
        is InboxEventV2.MarkReadFailed -> onMarkReadFailed(state, event)
        InboxEventV2.MarkAllRead -> onMarkAllRead(state)
        InboxEventV2.MarkAllReadSettled -> state.copy(readBackup = null).reduction()
        is InboxEventV2.MarkAllReadFailed -> onMarkAllReadFailed(state, event)
        is InboxEventV2.ServerReadFailed -> state.onServerReadFailed(event.failures)
        is InboxEventV2.RetryServerRead -> state.onRetryServerRead(event.failure)
        is InboxEventV2.ServerReadRetrySettled -> state.onServerReadRetrySettled(event.failure)
        is InboxEventV2.ServerReadRetryFailed -> state.onServerReadRetryFailed(event.failure)
        is InboxEventV2.DismissServerReadFailure ->
            state.dismissServerReadFailure(event.sourceId)

        is InboxEventV2.NoticeLoaded -> state.copy(
            notice = event.notice,
            noticeError = null,
        ).reduction()

        InboxEventV2.DismissNotice -> state.onDismissNotice()
        is InboxEventV2.NoticeDismissed -> state.copy(
            notice = state.notice?.let { notice ->
                if (notice.id == event.id) notice.copy(read = true) else notice
            },
            noticeDismissing = false,
            noticeError = null,
        ).reduction()

        is InboxEventV2.NoticeDismissFailed -> state.copy(
            noticeDismissing = false,
            noticeError = event.message ?: "标记公告已读失败",
        ).reduction(InboxEffectV2.Notify(event.message ?: "标记公告已读失败"))
        is InboxEventV2.Delete -> onDelete(state, event.id)
        is InboxEventV2.DeleteFailed -> onDeleteFailed(state, event)
        InboxEventV2.UndoDelete -> onUndoDelete(state)
        is InboxEventV2.RestoreFailed -> onRestoreFailed(state, event)
        InboxEventV2.DismissUndo -> state.copy(deleted = null).reduction()
        InboxEventV2.OpenMutes -> state.copy(
            muteSheetOpen = true,
            muteSourcesLoading = state.muteSources.isEmpty(),
            muteError = null,
        ).reduction(
            InboxEffectV2.LoadMutes,
        )

        InboxEventV2.CloseMutes -> state.copy(muteSheetOpen = false).reduction()
        InboxEventV2.RetryMutes -> state.copy(muteSourcesLoading = true, muteError = null)
            .reduction(InboxEffectV2.LoadMutes)

        is InboxEventV2.MutesLoaded -> state.copy(
            muteSources = event.sources,
            muteSourcesLoading = false,
            muteError = null,
        ).reduction()

        is InboxEventV2.MutesFailed -> state.copy(
            muteSourcesLoading = false,
            muteError = event.message,
        ).reduction()

        is InboxEventV2.SetSourceMuted -> onSetSourceMuted(state, event)
        is InboxEventV2.MuteSettled -> onMuteSettled(state, event)
        is InboxEventV2.MuteFailed -> onMuteFailed(state, event)
        InboxEventV2.SyncNow -> onSyncNow(state)
        is InboxEventV2.SyncStatusChanged -> onSyncStatusChanged(state, event.status)
    }

    /** No local "running" flag: the manual pass is only shown once the sync reports it. */
    private fun onSyncNow(state: InboxStateV2): InboxReductionV2 =
        if (state.sync == null) state.reduction() else state.reduction(InboxEffectV2.RunSync)

    private fun onSyncStatusChanged(
        state: InboxStateV2,
        status: InboxSyncStatusV2,
    ): InboxReductionV2 {
        val wasRunning = state.sync?.running == true
        val next = state.copy(sync = status)
        // A finished pass that wrote rows changed the database behind the loaded
        // window, so the first page and the chip counts are re-read. Nothing is
        // re-read for a pass that wrote nothing (e.g. all sources skipped).
        val wroteRows = wasRunning && !status.running && status.upserted > 0
        return if (wroteRows && state.phase == InboxLoadPhaseV2.Ready) {
            next.reduction(
                InboxEffectV2.Load(next.filter, PageAnchor.Start, append = false),
                InboxEffectV2.LoadCounts,
            )
        } else {
            next.reduction()
        }
    }

    private fun onLoaded(state: InboxStateV2, event: InboxEventV2.Loaded): InboxReductionV2 {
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
            focusedId = threadFocusReconcileV2(
                merged.map { it.id },
                state.focusedId,
                state.items.indexOfFirst { it.id == state.focusedId },
            ),
            counts = event.counts,
            totalCount = event.totalCount.coerceAtLeast(merged.size),
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            loadingMore = false,
            phase = InboxLoadPhaseV2.Ready,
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
        state: InboxStateV2,
        event: InboxEventV2.LoadFailed,
    ): InboxReductionV2 {
        if (event.staleToken) {
            // The token does not describe this filter any more: restart the first
            // page and drop it instead of reusing it.
            return state.copy(
                items = emptyList(),
                totalCount = 0,
                nextToken = null,
                hasMore = false,
                phase = InboxLoadPhaseV2.Loading,
                errorMessage = null,
                appendError = null,
                loadingMore = false,
                detailId = null,
                deleted = null,
            ).reduction(InboxEffectV2.Load(state.filter, PageAnchor.Start, append = false))
        }
        val next = if (event.append) {
            state.copy(
                phase = InboxLoadPhaseV2.Ready,
                appendError = event.message,
                loadingMore = false,
            )
        } else {
            state.copy(phase = InboxLoadPhaseV2.Ready, errorMessage = event.message)
        }
        return next.reduction()
    }

    private fun onCountsLoaded(
        state: InboxStateV2,
        event: InboxEventV2.CountsLoaded,
    ): InboxReductionV2 = state.copy(counts = event.counts).reduction()

    private fun onRefresh(state: InboxStateV2): InboxReductionV2 {
        // Keep rows visible; a new generation replaces them when the page lands.
        val next = state.copy(
            phase = if (state.items.isEmpty()) InboxLoadPhaseV2.Loading else InboxLoadPhaseV2.Ready,
            errorMessage = null,
            appendError = null,
            loadingMore = false,
        )
        return next.reduction(
            InboxEffectV2.Load(next.filter, PageAnchor.Start, append = false),
        )
    }

    private fun onRetry(state: InboxStateV2): InboxReductionV2 =
        if (state.items.isEmpty() || state.errorMessage != null) {
            state.copy(
                phase = InboxLoadPhaseV2.Loading,
                errorMessage = null,
                appendError = null,
            ).reduction(InboxEffectV2.Load(state.filter, PageAnchor.Start, append = false))
        } else {
            onLoadMore(state.copy(appendError = null))
        }

    private fun onLoadMore(state: InboxStateV2): InboxReductionV2 {
        // Appending continues after the token the previous page returned; retry
        // reuses this exact token.
        val token = state.nextToken ?: return state.reduction()
        if (state.phase != InboxLoadPhaseV2.Ready || state.loadingMore) return state.reduction()
        val next = state.copy(appendError = null, loadingMore = true)
        return next.reduction(
            InboxEffectV2.Load(next.filter, PageAnchor.After(token), append = true),
        )
    }

    private fun onSelectFilter(
        state: InboxStateV2,
        filter: InboxFilterKindV2,
    ): InboxReductionV2 {
        if (filter == state.filter) return state.reduction()
        val next = state.copy(
            filter = filter,
            items = emptyList(),
            totalCount = 0,
            nextToken = null,
            hasMore = false,
            phase = InboxLoadPhaseV2.Loading,
            errorMessage = null,
            appendError = null,
            loadingMore = false,
            deleted = null,
            detailId = null,
            readBackup = null,
            markReadBackup = null,
        )
        return next.reduction(InboxEffectV2.Load(filter, PageAnchor.Start, append = false))
    }

    private fun InboxStateV2.moveFocus(delta: Int): InboxReductionV2 = copy(
        focusedId = threadFocusMoveV2(items.map { it.id }, focusedId, delta),
    ).reduction()

    private fun onItemClicked(state: InboxStateV2, id: String): InboxReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.copy(detailId = id, focusedId = id).reduction()
        val updated = item.copy(read = true)
        return state.copy(
            items = state.items.replaced(updated),
            counts = state.counts.withUnread(state.counts.unread - 1),
            detailId = id,
            focusedId = id,
            markReadBackup = MarkReadBackupV2(id, item.read, state.counts),
        ).reduction(InboxEffectV2.PersistRead(id, item.sourceId))
    }

    private fun onOpenFocusedInPane(state: InboxStateV2): InboxReductionV2 {
        val item = state.focusedId?.let(state::item) ?: return state.reduction()
        if (!item.canOpenContent) return onItemClicked(state, item.id)
        return state.copy(detailId = item.id, focusedId = item.id)
            .reduction(InboxEffectV2.OpenItem(item))
    }

    private fun onOpenContent(state: InboxStateV2): InboxReductionV2 {
        val item = state.detailItem ?: return state.reduction()
        if (!item.canOpenContent) return state.reduction()
        return state.reduction(InboxEffectV2.OpenItem(item))
    }

    private fun onCopyLink(state: InboxStateV2): InboxReductionV2 {
        val link = state.detailItem?.canonicalUrl ?: return state.reduction()
        // No success notice here: the clipboard may refuse the text, and the store is the
        // only place that knows. It reports 「已复制链接」 or the platform's failure.
        return state.reduction(InboxEffectV2.CopyLink(link))
    }

    private fun onMarkRead(state: InboxStateV2, id: String): InboxReductionV2 {
        val item = state.item(id) ?: return state.reduction()
        if (item.read) return state.reduction()
        val updated = item.copy(read = true)
        return state.copy(
            items = state.items.replaced(updated),
            counts = state.counts.withUnread(state.counts.unread - 1),
            markReadBackup = MarkReadBackupV2(id, item.read, state.counts),
        ).reduction(InboxEffectV2.PersistRead(id, item.sourceId))
    }

    private fun onMarkReadFailed(
        state: InboxStateV2,
        event: InboxEventV2.MarkReadFailed,
    ): InboxReductionV2 {
        val item = state.item(event.id) ?: return state.reduction()
        val backup = state.markReadBackup?.takeIf { it.id == event.id }
        val previous = backup?.read ?: item.event.isRead
        val next = state.copy(
            items = state.items.replaced(item.copy(read = previous)),
            counts = backup?.counts ?: state.counts,
            markReadBackup = null,
        )
        return next.reduction(InboxEffectV2.Notify(event.message ?: "标记已读失败"))
    }

    private fun onMarkAllRead(state: InboxStateV2): InboxReductionV2 {
        // The button is driven by the database unread count, which can exceed the
        // loaded window; gate on the count, not on the rows in memory.
        if (state.counts.unread == 0 && state.items.none { !it.read }) return state.reduction()
        val backup = state.items.associate { it.id to it.read }
        val next = state.copy(
            items = state.items.map { it.copy(read = true) },
            counts = state.counts.withUnread(0),
            readBackup = backup,
        )
        return next.reduction(InboxEffectV2.PersistAllRead(state.filter))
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
            InboxEffectV2.LoadCounts,
            InboxEffectV2.Notify(event.message ?: "全部标为已读失败"),
        )
    }

    private fun onDelete(state: InboxStateV2, id: String): InboxReductionV2 {
        val index = state.items.indexOfFirst { it.id == id }
        if (index < 0) return state.reduction()
        val item = state.items[index]
        return state.copy(
            items = state.items.filterNot { it.id == id },
            totalCount = (state.totalCount - 1).coerceAtLeast(0),
            counts = state.counts.without(item),
            deleted = DeletedInboxItemV2(index, item, state.counts, state.totalCount),
            detailId = state.detailId?.takeUnless { it == id },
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
        return state.copy(
            items = restored,
            counts = deleted?.counts ?: state.counts,
            totalCount = deleted?.totalCount ?: state.totalCount,
            deleted = null,
        ).reduction(InboxEffectV2.Notify(event.message ?: "删除失败，已恢复"))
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
        return state.copy(
            items = restored,
            counts = deleted.counts,
            totalCount = deleted.totalCount,
            deleted = null,
        ).reduction(
            InboxEffectV2.RestoreRow(deleted.item.event),
            InboxEffectV2.Notify("已撤销删除"),
        )
    }

    private fun onRestoreFailed(
        state: InboxStateV2,
        event: InboxEventV2.RestoreFailed,
    ): InboxReductionV2 = state.copy(
        items = state.items.filterNot { it.id == event.id },
    ).reduction(InboxEffectV2.Notify(event.message ?: "撤销删除失败"))

    private fun onSetSourceMuted(
        state: InboxStateV2,
        event: InboxEventV2.SetSourceMuted,
    ): InboxReductionV2 {
        val source = state.muteSource(event.sourceId) ?: return state.reduction()
        if (source.muted == event.muted) return state.reduction()
        val updated = state.muteSources.map {
            if (it.sourceId == event.sourceId) it.copy(muted = event.muted) else it
        }
        return state.copy(
            muteSources = updated,
            muteSavingSourceIds = state.muteSavingSourceIds + event.sourceId,
            muteError = null,
        ).reduction(InboxEffectV2.PersistMute(event.sourceId, event.muted))
    }

    private fun onMuteSettled(
        state: InboxStateV2,
        event: InboxEventV2.MuteSettled,
    ): InboxReductionV2 {
        val next = state.copy(
            muteSavingSourceIds = state.muteSavingSourceIds - event.sourceId,
        )
        // Muting is a real repository change: the DB now filters those rows, so
        // the list and the chip counts are re-read instead of hiding rows locally.
        return next.reduction(
            InboxEffectV2.Load(next.filter, PageAnchor.Start, append = false),
        )
    }

    private fun onMuteFailed(
        state: InboxStateV2,
        event: InboxEventV2.MuteFailed,
    ): InboxReductionV2 {
        val updated = state.muteSources.map {
            if (it.sourceId == event.sourceId) it.copy(muted = !it.muted) else it
        }
        return state.copy(
            muteSources = updated,
            muteSavingSourceIds = state.muteSavingSourceIds - event.sourceId,
            muteError = event.message ?: "保存屏蔽设置失败",
        ).reduction(InboxEffectV2.Notify(event.message ?: "保存屏蔽设置失败"))
    }
}

internal fun InboxStateV2.reduction(vararg effects: InboxEffectV2): InboxReductionV2 =
    InboxReductionV2(this, effects.toList())

private fun List<InboxItemV2>.replaced(item: InboxItemV2): List<InboxItemV2> =
    map { if (it.id == item.id) item else it }

private fun InboxFilterCounts.withUnread(unread: Int): InboxFilterCounts =
    copy(unread = unread.coerceAtLeast(0))

private fun InboxFilterCounts.without(item: InboxItemV2): InboxFilterCounts = copy(
    all = (all - 1).coerceAtLeast(0),
    unread = if (item.read) unread else (unread - 1).coerceAtLeast(0),
    mentions = if (item.mention) (mentions - 1).coerceAtLeast(0) else mentions,
    system = if (item.system) (system - 1).coerceAtLeast(0) else system,
)
