package ai.saniou.forum.workflow.user

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * Shared state/effect store for the member detail holders.
 *
 * The screen has one UI state and one reducer, but three holders by concern (content,
 * relation, self-profile editing). The store is the single place where a holder applies a
 * reducer action, so no holder owns a private copy of the state. Plain Kotlin: no DI,
 * Compose or dispatcher.
 */
class UserDetailStore(
    initialState: UserDetailUiState,
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<UserDetailUiState> = _state.asStateFlow()

    private val _effects = Channel<UserDetailContract.Effect>(Channel.BUFFERED)
    val effects: Flow<UserDetailContract.Effect> = _effects.receiveAsFlow()

    internal fun dispatch(action: UserDetailAction) {
        _state.update { UserDetailReducer.reduce(it, action) }
    }

    internal suspend fun emit(effect: UserDetailContract.Effect) {
        _effects.send(effect)
    }
}
