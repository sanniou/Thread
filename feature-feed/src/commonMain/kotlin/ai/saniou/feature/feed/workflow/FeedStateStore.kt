package ai.saniou.feature.feed.workflow

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Single source of truth for [FeedUiState].
 *
 * Both feed holders share one store so the screen still exposes exactly one state object.
 * State is only replaced through [FeedReducer].
 */
class FeedStateStore(initial: FeedUiState = FeedUiState()) {

    private val _state = MutableStateFlow(initial)
    val state: StateFlow<FeedUiState> = _state.asStateFlow()

    fun dispatch(action: FeedAction) {
        _state.update { FeedReducer.reduce(it, action) }
    }
}
