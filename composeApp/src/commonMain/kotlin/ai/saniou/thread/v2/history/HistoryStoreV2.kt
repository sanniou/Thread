package ai.saniou.thread.v2.history

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [HistoryEffectV2]s and owns History state.
 *
 * The reducer stays pure; this holder only performs I/O. A generation counter
 * guards against a stale page landing after the user changed the filter: an
 * append in flight for the previous filter must not merge into the new one.
 *
 * Every page is one keyset read whose anchor is the previous page's token. A
 * remove/clear write is not followed by an implicit reload, because the reducer
 * already applied the row change and a reload would fight the undo affordance.
 */
class HistoryStoreV2(
    private val dependencies: HistoryDependenciesV2,
    private val scope: CoroutineScope,
    initialState: HistoryStateV2 = HistoryStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<HistoryStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != HistoryPhaseV2.Loading) return
        // The host owns whether 稍后读 exists; the state must know before the first
        // render, because the row action is only shown when a writer is bound.
        mutableState.value = mutableState.value.copy(
            readLaterAvailable = dependencies.supportsReadLater,
        )
        loadChannels()
        dispatch(HistoryEventV2.Refresh)
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == HistoryPhaseV2.Loading) return
        dispatch(HistoryEventV2.Refresh)
    }

    fun dispatch(event: HistoryEventV2) {
        val reduction = HistoryReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: HistoryEffectV2) {
        when (effect) {
            is HistoryEffectV2.Load -> load(effect)
            is HistoryEffectV2.OpenRow -> dependencies.openRow(effect.row)
            is HistoryEffectV2.RemoveRow -> scope.launch {
                // A 发言 row is a MyReply record, not a History row: deleting it by
                // its history id would address the wrong table.
                val removal = (effect.row.item as? ai.saniou.thread.domain.model.history.HistoryReply)
                    ?.let { dependencies.removeReply(it.replyId) }
                    ?: dependencies.remove(effect.row.historyId)
                removal
                    .onFailure { error ->
                        dispatch(
                            HistoryEventV2.RemoveFailed(
                                id = effect.row.id,
                                message = error.message,
                            ),
                        )
                    }
            }

            HistoryEffectV2.ClearHistory -> scope.launch {
                dependencies.clear()
                    .onSuccess { dispatch(HistoryEventV2.Cleared) }
                    .onFailure { dispatch(HistoryEventV2.ClearFailed(it.message)) }
            }

            is HistoryEffectV2.SaveForLater -> scope.launch {
                dependencies.saveForLater(effect.row)
                    .onSuccess { dispatch(HistoryEventV2.SavedForLater(effect.row.id)) }
                    .onFailure {
                        dispatch(
                            HistoryEventV2.SaveForLaterFailed(effect.row.id, it.message),
                        )
                    }
            }

            is HistoryEffectV2.Export -> scope.launch {
                dependencies.exportMarkdown(effect.rows)
                    .onSuccess { dispatch(HistoryEventV2.Exported(it)) }
                    .onFailure { dispatch(HistoryEventV2.ExportFailed(it.message)) }
            }

            is HistoryEffectV2.OpenChannel -> dependencies.openChannel(effect.channel)
            is HistoryEffectV2.Notify -> Unit
        }
    }

    /** Loads the recently visited forums (a local read; failure means none shown). */
    fun loadChannels() {
        scope.launch {
            val channels = runCatching { dependencies.recentChannels() }.getOrDefault(emptyList())
            dispatch(HistoryEventV2.ChannelsLoaded(channels))
        }
    }

    private fun load(effect: HistoryEffectV2.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(effect.query)
            // A refresh/filter change bumps the generation; an append that was in
            // flight for the previous filter must not merge into the new one.
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        HistoryEventV2.Loaded(
                            items = page.items,
                            nextToken = page.nextToken,
                            hasMore = page.hasMore,
                            append = effect.append,
                            totalItems = page.totalItems,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        HistoryEventV2.LoadFailed(
                            message = error.message ?: "加载历史失败",
                            append = effect.append,
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }
}
