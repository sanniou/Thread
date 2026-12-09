package ai.saniou.thread.feature.history

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [HistoryEffect]s and owns History state.
 *
 * The reducer stays pure; this holder only performs I/O. A generation counter
 * guards against a stale page landing after the user changed the filter: an
 * append in flight for the previous filter must not merge into the new one.
 *
 * Every page is one keyset read whose anchor is the previous page's token. A
 * remove/clear write is not followed by an implicit reload, because the reducer
 * already applied the row change and a reload would fight the undo affordance.
 */
class HistoryStore(
    private val dependencies: HistoryDependencies,
    private val scope: CoroutineScope,
    initialState: HistoryState = HistoryState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<HistoryState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != HistoryPhase.Loading) return
        // The host owns whether 稍后读 exists; the state must know before the first
        // render, because the row action is only shown when a writer is bound.
        mutableState.value = mutableState.value.copy(
            readLaterAvailable = dependencies.supportsReadLater,
        )
        loadChannels()
        dispatch(HistoryEvent.Refresh)
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == HistoryPhase.Loading) return
        dispatch(HistoryEvent.Refresh)
    }

    fun dispatch(event: HistoryEvent) {
        val reduction = HistoryReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: HistoryEffect) {
        when (effect) {
            is HistoryEffect.Load -> load(effect)
            is HistoryEffect.OpenRow -> dependencies.openRow(effect.row)
            is HistoryEffect.RemoveRow -> scope.launch {
                // A 发言 row is a MyReply record, not a History row: deleting it by
                // its history id would address the wrong table.
                val removal = (effect.row.item as? ai.saniou.thread.domain.model.history.HistoryReply)
                    ?.let { dependencies.removeReply(it.replyId) }
                    ?: dependencies.remove(effect.row.historyId)
                removal
                    .onFailure { error ->
                        dispatch(
                            HistoryEvent.RemoveFailed(
                                id = effect.row.id,
                                message = error.message,
                            ),
                        )
                    }
            }

            HistoryEffect.ClearHistory -> scope.launch {
                dependencies.clear()
                    .onSuccess { dispatch(HistoryEvent.Cleared) }
                    .onFailure { dispatch(HistoryEvent.ClearFailed(it.message)) }
            }

            is HistoryEffect.SaveForLater -> scope.launch {
                dependencies.saveForLater(effect.row)
                    .onSuccess { dispatch(HistoryEvent.SavedForLater(effect.row.id)) }
                    .onFailure {
                        dispatch(
                            HistoryEvent.SaveForLaterFailed(effect.row.id, it.message),
                        )
                    }
            }

            is HistoryEffect.Export -> scope.launch {
                dependencies.exportMarkdown(effect.rows)
                    .onSuccess { dispatch(HistoryEvent.Exported(it)) }
                    .onFailure { dispatch(HistoryEvent.ExportFailed(it.message)) }
            }

            is HistoryEffect.OpenChannel -> dependencies.openChannel(effect.channel)
            is HistoryEffect.Notify -> Unit
        }
    }

    /** Loads the recently visited forums (a local read; failure means none shown). */
    fun loadChannels() {
        scope.launch {
            val channels = runCatching { dependencies.recentChannels() }.getOrDefault(emptyList())
            dispatch(HistoryEvent.ChannelsLoaded(channels))
        }
    }

    private fun load(effect: HistoryEffect.Load) {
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
                        HistoryEvent.Loaded(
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
                        HistoryEvent.LoadFailed(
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
