package ai.saniou.forum.workflow.reference

import ai.saniou.thread.domain.usecase.post.GetReferenceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of the reference sheet.
 *
 * [failureMessage] formats the localized failure copy. It is a small port instead of a
 * Compose resource call so the holder stays a plain JVM class; the composition root wires the
 * real implementation.
 */
data class ReferenceDependencies(
    val getReference: GetReferenceUseCase,
    val failureMessage: suspend (String?) -> String,
)

/**
 * Owns reference loading orchestration. A new request (or [ReferenceContract.Event.Clear])
 * cancels the previous one, so a slow stale response can never overwrite the newer state.
 */
class ReferenceStateHolder(
    private val dependencies: ReferenceDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ReferenceUiState())
    val state: StateFlow<ReferenceUiState> = _state.asStateFlow()

    private var requestJob: Job? = null

    fun onEvent(event: ReferenceContract.Event) {
        when (event) {
            is ReferenceContract.Event.GetReference -> load(event.refId)
            ReferenceContract.Event.Clear -> clear()
        }
    }

    private fun load(refId: Long) {
        requestJob?.cancel()
        requestJob = scope.launch {
            dependencies.getReference(refId)
                .onStart { dispatch(ReferenceAction.Loading) }
                .onEach { dispatch(ReferenceAction.Loaded(it)) }
                .catch { error ->
                    dispatch(ReferenceAction.LoadFailed(dependencies.failureMessage(error.message)))
                }
                .collect { }
        }
    }

    private fun clear() {
        requestJob?.cancel()
        requestJob = null
        dispatch(ReferenceAction.Cleared)
    }

    private fun dispatch(action: ReferenceAction) {
        _state.update { ReferenceReducer.reduce(it, action) }
    }
}
