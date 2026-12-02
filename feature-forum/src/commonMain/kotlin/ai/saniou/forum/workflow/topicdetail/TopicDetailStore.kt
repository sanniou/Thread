package ai.saniou.forum.workflow.topicdetail

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/**
 * Shared state/effect store for the TopicDetail holders.
 *
 * The screen has one UI state and one reducer, but four holders by concern. The store is the
 * single place where a holder applies a reducer action, so no holder owns a private copy of
 * the state. It is plain Kotlin: no DI, Compose or dispatcher.
 */
class TopicDetailStore(
    initialState: TopicDetailUiState = TopicDetailUiState(),
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<TopicDetailUiState> = _state.asStateFlow()

    private val _effects = Channel<TopicDetailEffect>(Channel.BUFFERED)
    internal val effects: Flow<TopicDetailEffect> = _effects.receiveAsFlow()

    internal fun dispatch(action: TopicDetailAction) {
        _state.update { TopicDetailReducer.reduce(it, action) }
    }

    internal suspend fun emit(effect: TopicDetailEffect) {
        _effects.send(effect)
    }
}