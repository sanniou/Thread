package ai.saniou.forum.workflow.topichub

import ai.saniou.forum.workflow.topichub.TopicHubContract.Effect
import ai.saniou.forum.workflow.topichub.TopicHubContract.Event
import ai.saniou.thread.domain.model.forum.TopicHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val TOPIC_HUB_LOAD_FAILED_MESSAGE = "话题加载失败"

/**
 * The narrow dependency set of the topic hub: one leaf call plus route identity and the
 * capability flag computed by the composition root.
 */
data class TopicHubDependencies(
    val sourceId: String,
    val topicId: String,
    val topicName: String,
    val supportsTopicHub: Boolean,
    val getTopicHub: suspend (
        sourceId: String,
        topicId: String,
        topicName: String,
    ) -> Result<TopicHub>,
)

/**
 * Owns hub loading and retry. Plain Kotlin: no DI, Compose, Voyager or dispatcher.
 */
class TopicHubStateHolder(
    private val dependencies: TopicHubDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        TopicHubUiState(
            topicId = dependencies.topicId,
            topicName = dependencies.topicName,
            isLoading = true,
            isSupported = dependencies.supportsTopicHub,
        ),
    )
    val state: StateFlow<TopicHubUiState> = _state.asStateFlow()

    private val effectChannel = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = effectChannel.receiveAsFlow()

    /** Incremented per load so an older response cannot overwrite a newer retry. */
    private var loadRequestId = 0L

    init {
        load()
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.Retry -> load()
            is Event.OpenThread -> scope.launch {
                effectChannel.send(Effect.NavigateToThread(event.topicId))
            }

            is Event.OpenChannel -> scope.launch {
                effectChannel.send(Effect.NavigateToChannel(event.channel))
            }
        }
    }

    private fun load() {
        val requestId = ++loadRequestId
        if (!state.value.isSupported) {
            dispatch(TopicHubAction.LoadSkippedUnsupported)
            return
        }
        dispatch(TopicHubAction.LoadStarted)
        scope.launch {
            dependencies.getTopicHub(
                dependencies.sourceId,
                dependencies.topicId,
                dependencies.topicName,
            )
                .onSuccess { hub ->
                    if (requestId != loadRequestId) return@onSuccess
                    dispatch(TopicHubAction.Loaded(hub))
                }
                .onFailure { error ->
                    if (requestId != loadRequestId) return@onFailure
                    dispatch(
                        TopicHubAction.LoadFailed(
                            error.message?.takeIf(String::isNotBlank)
                                ?: TOPIC_HUB_LOAD_FAILED_MESSAGE,
                        ),
                    )
                }
        }
    }

    private fun dispatch(action: TopicHubAction) {
        _state.update { TopicHubReducer.reduce(it, action) }
    }
}
