package ai.saniou.thread.v2.library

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
 * stale page landing after the user changed a filter (generation token).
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
            is LibraryEffectV2.RemoveBookmark -> scope.launch {
                dependencies.remove(effect.item.id)
                    .onSuccess { dispatch(LibraryEventV2.Removed(effect.item.id)) }
                    .onFailure {
                        dispatch(LibraryEventV2.RemoveFailed(effect.item.id, it.message))
                    }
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
            if (!effect.append && token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        LibraryEventV2.Loaded(
                            items = page.items,
                            nextOffset = page.nextOffset,
                            offset = effect.query.offset,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        LibraryEventV2.LoadFailed(
                            message = error.message ?: "加载收藏失败",
                            offset = effect.query.offset,
                        ),
                    )
                },
            )
        }
    }
}
