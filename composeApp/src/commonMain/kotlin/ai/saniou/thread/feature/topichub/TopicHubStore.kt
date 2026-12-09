package ai.saniou.thread.feature.topichub

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Executes [TopicHubEffect]s and owns the topic-hub state. */
class TopicHubStore(
    private val dependencies: TopicHubDependencies,
    private val scope: CoroutineScope,
    initialState: TopicHubState,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<TopicHubState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        dispatch(TopicHubEvent.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: TopicHubEvent) {
        val reduction = TopicHubReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: TopicHubEffect) {
        when (effect) {
            is TopicHubEffect.Load -> load(effect)
            is TopicHubEffect.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is TopicHubEffect.OpenForum -> dependencies.openForum(effect.sourceId, effect.channelId)
        }
    }

    private fun load(effect: TopicHubEffect.Load) {
        loadJob?.cancel()
        loadJob = scope.launch {
            dependencies.load(effect.sourceId, effect.topicId, effect.topicName).fold(
                onSuccess = { hub -> dispatch(TopicHubEvent.Loaded(hub)) },
                onFailure = { error ->
                    dispatch(
                        if (error is TopicHubUnsupportedException) {
                            TopicHubEvent.Unsupported
                        } else {
                            TopicHubEvent.Failed(error.message ?: "加载话题聚合失败")
                        },
                    )
                },
            )
        }
    }
}
