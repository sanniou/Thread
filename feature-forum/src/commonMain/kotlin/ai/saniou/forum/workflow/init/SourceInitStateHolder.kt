package ai.saniou.forum.workflow.init

import ai.saniou.coreui.state.toAppError
import ai.saniou.forum.workflow.init.SourceInitContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of source initialization. The subscription key bootstrap and the
 * initialized-flag write are the only side effects this screen performs.
 */
data class SourceInitDependencies(
    val sourceName: String,
    val getActiveSubscriptionKey: suspend () -> String?,
    val addSubscriptionKey: suspend (key: String) -> Unit,
    val generateRandomSubscriptionId: () -> String,
    val markInitialized: suspend () -> Unit,
)

/**
 * Owns the one-time initialization action: ensure a subscription key exists, persist the
 * initialized flag and expose Loading/Success/Error. Plain Kotlin: no DI, Compose, Voyager
 * or hard-coded dispatcher.
 */
class SourceInitStateHolder(
    private val dependencies: SourceInitDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SourceInitUiState(sourceName = dependencies.sourceName))
    val state: StateFlow<SourceInitUiState> = _state.asStateFlow()

    fun onEvent(event: Event) {
        when (event) {
            Event.CompleteInitialization -> completeInitialization()
        }
    }

    private fun completeInitialization() {
        scope.launch {
            dispatch(SourceInitAction.InitializationStarted)
            try {
                if (dependencies.getActiveSubscriptionKey() == null) {
                    dependencies.addSubscriptionKey(dependencies.generateRandomSubscriptionId())
                }
                dependencies.markInitialized()
                dispatch(SourceInitAction.InitializationSucceeded)
            } catch (error: Exception) {
                dispatch(SourceInitAction.InitializationFailed(error.toAppError()))
            }
        }
    }

    private fun dispatch(action: SourceInitAction) {
        _state.update { SourceInitReducer.reduce(it, action) }
    }
}
