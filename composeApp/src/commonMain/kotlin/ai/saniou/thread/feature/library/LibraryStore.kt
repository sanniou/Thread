package ai.saniou.thread.feature.library

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [LibraryEffect]s and owns Library state.
 *
 * The reducer stays pure; this holder only performs I/O and guards against a
 * stale page landing after the user changed a filter (generation token). Every
 * page is one keyset read whose anchor is the previous page's token; a
 * remove/restore write is followed by no implicit reload, because the reducer
 * already applied the row change and a reload would fight the undo bar.
 */
class LibraryStore(
    private val dependencies: LibraryDependencies,
    private val scope: CoroutineScope,
    initialState: LibraryState = LibraryState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<LibraryState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != LibraryLoadPhase.Loading) return
        refreshDueReminders()
        scope.launch {
            dispatch(LibraryEvent.SyncKeyLoaded(runCatching { dependencies.syncKey() }.getOrNull()))
        }
        dispatch(LibraryEvent.Refresh)
    }

    /**
     * Re-reads the due-reminder count.
     *
     * A reminder is local metadata, so the count is one SQL read; a failure keeps
     * the last count instead of claiming there are none.
     */
    private fun refreshDueReminders() {
        scope.launch {
            val count = runCatching { dependencies.dueReminderCount() }.getOrDefault(0)
            dispatch(LibraryEvent.DueRemindersLoaded(count))
        }
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == LibraryLoadPhase.Loading) return
        dispatch(LibraryEvent.Refresh)
    }

    fun dispatch(event: LibraryEvent) {
        val reduction = LibraryReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: LibraryEffect) {
        when (effect) {
            is LibraryEffect.Load -> load(effect)
            is LibraryEffect.OpenItem -> dependencies.openItem(effect.item)
            is LibraryEffect.CopyLink -> dependencies.copyLink(effect.link)
            is LibraryEffect.OpenLink -> dependencies.openLink(effect.link)
            is LibraryEffect.RemoveBookmark -> scope.launch {
                dependencies.remove(effect.item)
                    .onSuccess { dispatch(LibraryEvent.Removed(effect.item.id)) }
                    .onFailure {
                        dispatch(LibraryEvent.RemoveFailed(effect.item.id, it.message))
                    }
            }

            is LibraryEffect.RestoreBookmark -> scope.launch {
                dependencies.restore(effect.bookmark)
                    .onFailure {
                        dispatch(LibraryEvent.RestoreFailed(effect.bookmark.id, it.message))
                    }
            }

            is LibraryEffect.RemoveBookmarks -> scope.launch {
                dependencies.removeMany(effect.items)
                    .fold(
                        onSuccess = { result ->
                            if (result.allRemoved) {
                                dispatch(LibraryEvent.BulkRemoved(effect.items.map { it.id }))
                            } else {
                                dispatch(
                                    LibraryEvent.BulkRemoveFailed(
                                        ids = result.failedIds,
                                        message = "有 ${result.failedIds.size} 条收藏未能移除，已恢复",
                                    ),
                                )
                            }
                        },
                        onFailure = { error ->
                            dispatch(
                                LibraryEvent.BulkRemoveFailed(
                                    ids = effect.items.map { it.id },
                                    message = error.message ?: "批量移除失败，已恢复",
                                ),
                            )
                        },
                    )
            }

            is LibraryEffect.RestoreBookmarks -> scope.launch {
                dependencies.restoreMany(effect.bookmarks)
                    .onFailure { error ->
                        dispatch(
                            LibraryEvent.RestoreFailed(
                                id = effect.bookmarks.firstOrNull()?.id.orEmpty(),
                                message = error.message ?: "撤销失败",
                            ),
                        )
                    }
            }

            is LibraryEffect.SaveMeta -> scope.launch {
                dependencies.saveMeta(effect.item, effect.name, effect.reminderAtMs)
                    .onSuccess {
                        dispatch(LibraryEvent.MetaSaved)
                        refreshDueReminders()
                    }
                    .onFailure {
                        dispatch(LibraryEvent.MetaSaveFailed(it.message))
                    }
            }

            LibraryEffect.ClearDueReminders -> scope.launch {
                dependencies.clearDueReminders()
                    .onSuccess { dispatch(LibraryEvent.DueRemindersCleared) }
                    .onFailure {
                        dispatch(LibraryEvent.DueRemindersClearFailed(it.message))
                    }
            }

            LibraryEffect.SyncPush -> scope.launch {
                dependencies.syncPush()
                    .onSuccess { dispatch(LibraryEvent.SyncSucceeded(it)) }
                    .onFailure { dispatch(LibraryEvent.SyncFailed(it.message)) }
            }

            LibraryEffect.SyncPull -> scope.launch {
                dependencies.syncPull()
                    .onSuccess { dispatch(LibraryEvent.SyncSucceeded(it)) }
                    .onFailure { dispatch(LibraryEvent.SyncFailed(it.message)) }
            }

            is LibraryEffect.Notify -> Unit
        }
    }

    private fun load(effect: LibraryEffect.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(effect.query)
            // A refresh/filter change bumps the generation; an append that was in
            // flight for the previous query must not merge into the new one.
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    refreshDueReminders()
                    dispatch(
                        LibraryEvent.Loaded(
                            items = page.items,
                            nextToken = page.nextToken,
                            hasMore = page.hasMore,
                            append = effect.append,
                            totalCount = page.totalCount,
                            typeCounts = page.typeCounts,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        LibraryEvent.LoadFailed(
                            message = error.message ?: "加载收藏失败",
                            append = effect.append,
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }
}
