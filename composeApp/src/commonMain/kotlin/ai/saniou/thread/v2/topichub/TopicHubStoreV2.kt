package ai.saniou.thread.v2.topichub

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Executes [TopicHubEffectV2]s and owns the topic-hub state. */
class TopicHubStoreV2(
    private val dependencies: TopicHubDependenciesV2,
    private val scope: CoroutineScope,
    initialState: TopicHubStateV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<TopicHubStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        dispatch(TopicHubEventV2.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: TopicHubEventV2) {
        val reduction = TopicHubReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: TopicHubEffectV2) {
        when (effect) {
            is TopicHubEffectV2.Load -> load(effect)
            is TopicHubEffectV2.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is TopicHubEffectV2.OpenForum -> dependencies.openForum(effect.sourceId, effect.channelId)
        }
    }

    private fun load(effect: TopicHubEffectV2.Load) {
        loadJob?.cancel()
        loadJob = scope.launch {
            dependencies.load(effect.sourceId, effect.topicId, effect.topicName).fold(
                onSuccess = { hub -> dispatch(TopicHubEventV2.Loaded(hub)) },
                onFailure = { error ->
                    dispatch(
                        if (error is TopicHubUnsupportedExceptionV2) {
                            TopicHubEventV2.Unsupported
                        } else {
                            TopicHubEventV2.Failed(error.message ?: "加载话题聚合失败")
                        },
                    )
                },
            )
        }
    }
}
