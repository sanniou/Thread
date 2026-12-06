package ai.saniou.thread.v2.readlater

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [ReadLaterEffectV2]s and owns 稍后读 state.
 *
 * Same shape as [ai.saniou.thread.v2.history.HistoryStoreV2]: the reducer stays
 * pure, this holder only performs I/O, and a generation counter drops a stale page
 * that lands after a reload.
 */
class ReadLaterStoreV2(
    private val dependencies: ReadLaterDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ReadLaterStateV2 = ReadLaterStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ReadLaterStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var generation: Int = 0

    fun start() {
        if (mutableState.value.phase != ReadLaterPhaseV2.Loading) return
        dispatch(ReadLaterEventV2.Refresh)
    }

    /** Reloads the first page, keeping the current rows on screen meanwhile. */
    fun refresh() {
        if (mutableState.value.phase == ReadLaterPhaseV2.Loading) return
        dispatch(ReadLaterEventV2.Refresh)
    }

    fun dispatch(event: ReadLaterEventV2) {
        val reduction = ReadLaterReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ReadLaterEffectV2) {
        when (effect) {
            is ReadLaterEffectV2.Load -> load(effect)
            is ReadLaterEffectV2.OpenRow -> {
                val row = effect.row
                if (row.opensLink) {
                    dependencies.openLink(row.item.url.orEmpty())
                } else {
                    dependencies.openRow(row)
                }
            }

            is ReadLaterEffectV2.RemoveRow -> scope.launch {
                dependencies.remove(effect.row.id)
                    .onSuccess { dispatch(ReadLaterEventV2.Removed(effect.row.id)) }
                    .onFailure { dispatch(ReadLaterEventV2.RemoveFailed(effect.row.id, it.message)) }
            }

            is ReadLaterEffectV2.RemoveRows -> scope.launch {
                val failed = mutableListOf<String>()
                effect.rows.forEach { row ->
                    dependencies.remove(row.id).onFailure { failed += row.id }
                }
                if (failed.isEmpty()) {
                    dispatch(ReadLaterEventV2.BulkRemoved(effect.rows.map { it.id }))
                } else {
                    dispatch(
                        ReadLaterEventV2.BulkRemoveFailed(
                            ids = failed,
                            message = "有 ${failed.size} 条稍后读未能移除",
                        ),
                    )
                }
            }

            is ReadLaterEffectV2.Notify -> Unit
        }
    }

    private fun load(effect: ReadLaterEffectV2.Load) {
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
                        ReadLaterEventV2.Loaded(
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
                        ReadLaterEventV2.LoadFailed(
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
