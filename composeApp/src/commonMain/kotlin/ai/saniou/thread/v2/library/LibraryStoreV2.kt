package ai.saniou.thread.v2.library

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [LibraryEffectV2]s and owns Library state.
 *
 * The reducer stays pure; this holder only performs I/O and guards against a
 * stale page landing after the user changed a filter (generation token). Every
 * page is one keyset read whose anchor is the previous page's token; a
 * remove/restore write is followed by no implicit reload, because the reducer
 * already applied the row change and a reload would fight the undo bar.
 */
class LibraryStoreV2(
    private val dependencies: LibraryDependenciesV2,
    private val scope: CoroutineScope,
    initialState: LibraryStateV2 = LibraryStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<LibraryStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != LibraryLoadPhaseV2.Loading) return
        refreshDueReminders()
        scope.launch {
            dispatch(LibraryEventV2.SyncKeyLoaded(runCatching { dependencies.syncKey() }.getOrNull()))
        }
        dispatch(LibraryEventV2.Refresh)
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
            dispatch(LibraryEventV2.DueRemindersLoaded(count))
        }
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == LibraryLoadPhaseV2.Loading) return
        dispatch(LibraryEventV2.Refresh)
    }

    fun dispatch(event: LibraryEventV2) {
        val reduction = LibraryReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: LibraryEffectV2) {
        when (effect) {
            is LibraryEffectV2.Load -> load(effect)
            is LibraryEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is LibraryEffectV2.CopyLink -> dependencies.copyLink(effect.link)
            is LibraryEffectV2.OpenLink -> dependencies.openLink(effect.link)
            is LibraryEffectV2.RemoveBookmark -> scope.launch {
                dependencies.remove(effect.item)
                    .onSuccess { dispatch(LibraryEventV2.Removed(effect.item.id)) }
                    .onFailure {
                        dispatch(LibraryEventV2.RemoveFailed(effect.item.id, it.message))
                    }
            }

            is LibraryEffectV2.RestoreBookmark -> scope.launch {
                dependencies.restore(effect.bookmark)
                    .onFailure {
                        dispatch(LibraryEventV2.RestoreFailed(effect.bookmark.id, it.message))
                    }
            }

            is LibraryEffectV2.RemoveBookmarks -> scope.launch {
                dependencies.removeMany(effect.items)
                    .fold(
                        onSuccess = { result ->
                            if (result.allRemoved) {
                                dispatch(LibraryEventV2.BulkRemoved(effect.items.map { it.id }))
                            } else {
                                dispatch(
                                    LibraryEventV2.BulkRemoveFailed(
                                        ids = result.failedIds,
                                        message = "有 ${result.failedIds.size} 条收藏未能移除，已恢复",
                                    ),
                                )
                            }
                        },
                        onFailure = { error ->
                            dispatch(
                                LibraryEventV2.BulkRemoveFailed(
                                    ids = effect.items.map { it.id },
                                    message = error.message ?: "批量移除失败，已恢复",
                                ),
                            )
                        },
                    )
            }

            is LibraryEffectV2.RestoreBookmarks -> scope.launch {
                dependencies.restoreMany(effect.bookmarks)
                    .onFailure { error ->
                        dispatch(
                            LibraryEventV2.RestoreFailed(
                                id = effect.bookmarks.firstOrNull()?.id.orEmpty(),
                                message = error.message ?: "撤销失败",
                            ),
                        )
                    }
            }

            is LibraryEffectV2.SaveMeta -> scope.launch {
                dependencies.saveMeta(effect.item, effect.name, effect.reminderAtMs)
                    .onSuccess {
                        dispatch(LibraryEventV2.MetaSaved)
                        refreshDueReminders()
                    }
                    .onFailure {
                        dispatch(LibraryEventV2.MetaSaveFailed(it.message))
                    }
            }

            LibraryEffectV2.ClearDueReminders -> scope.launch {
                dependencies.clearDueReminders()
                    .onSuccess { dispatch(LibraryEventV2.DueRemindersCleared) }
                    .onFailure {
                        dispatch(LibraryEventV2.DueRemindersClearFailed(it.message))
                    }
            }

            LibraryEffectV2.SyncPush -> scope.launch {
                dependencies.syncPush()
                    .onSuccess { dispatch(LibraryEventV2.SyncSucceeded(it)) }
                    .onFailure { dispatch(LibraryEventV2.SyncFailed(it.message)) }
            }

            LibraryEffectV2.SyncPull -> scope.launch {
                dependencies.syncPull()
                    .onSuccess { dispatch(LibraryEventV2.SyncSucceeded(it)) }
                    .onFailure { dispatch(LibraryEventV2.SyncFailed(it.message)) }
            }

            is LibraryEffectV2.Notify -> Unit
        }
    }

    private fun load(effect: LibraryEffectV2.Load) {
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
                        LibraryEventV2.Loaded(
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
                        LibraryEventV2.LoadFailed(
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
