package ai.saniou.thread.feature.readlater

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ReadLaterEffect]s and owns 稍后读 state.
 *
 * Same shape as [ai.saniou.thread.feature.history.HistoryStore]: the reducer stays
 * pure, this holder only performs I/O, and a generation counter drops a stale page
 * that lands after a reload.
 */
class ReadLaterStore(
    private val dependencies: ReadLaterDependencies,
    private val scope: CoroutineScope,
    initialState: ReadLaterState = ReadLaterState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ReadLaterState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != ReadLaterPhase.Loading) return
        dispatch(ReadLaterEvent.Refresh)
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == ReadLaterPhase.Loading) return
        dispatch(ReadLaterEvent.Refresh)
    }

    fun dispatch(event: ReadLaterEvent) {
        val reduction = ReadLaterReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ReadLaterEffect) {
        when (effect) {
            is ReadLaterEffect.Load -> load(effect)
            is ReadLaterEffect.OpenRow -> {
                val row = effect.row
                if (row.opensLink) {
                    dependencies.openLink(row.item.url.orEmpty())
                } else {
                    dependencies.openRow(row)
                }
            }

            is ReadLaterEffect.RemoveRow -> scope.launch {
                dependencies.remove(effect.row.id)
                    .onSuccess { dispatch(ReadLaterEvent.Removed(effect.row.id)) }
                    .onFailure { dispatch(ReadLaterEvent.RemoveFailed(effect.row.id, it.message)) }
            }

            is ReadLaterEffect.RemoveRows -> scope.launch {
                val failed = mutableListOf<String>()
                effect.rows.forEach { row ->
                    dependencies.remove(row.id).onFailure { failed += row.id }
                }
                if (failed.isEmpty()) {
                    dispatch(ReadLaterEvent.BulkRemoved(effect.rows.map { it.id }))
                } else {
                    dispatch(
                        ReadLaterEvent.BulkRemoveFailed(
                            ids = failed,
                            message = "有 ${failed.size} 条稍后读未能移除",
                        ),
                    )
                }
            }

            is ReadLaterEffect.Notify -> Unit
        }
    }

    private fun load(effect: ReadLaterEffect.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(effect.query)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ReadLaterEvent.Loaded(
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
                        ReadLaterEvent.LoadFailed(
                            message = error.message ?: "加载稍后读失败",
                            append = effect.append,
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }
}
