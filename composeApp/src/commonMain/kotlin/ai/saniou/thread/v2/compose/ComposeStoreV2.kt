package ai.saniou.thread.v2.compose

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Executes [ComposeEffectV2]s and owns the Compose state.
 *
 * The reducer stays pure; this holder performs the sources/channels reads and the
 * single create-thread call. A submit is never retried automatically and never
 * double-fired: the reducer refuses a second [ComposeEventV2.Submit] while one is in
 * flight, and [stop] cancels the coroutine when the route leaves.
 */
class ComposeStoreV2(
    private val dependencies: ComposeDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ComposeStateV2 = ComposeStateV2(),
    private val initialChannelId: String? = null,
) {
    private val startSourceId: String? = initialState.selectedSourceId

    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ComposeStateV2> = mutableState.asStateFlow()

    private val effectChannel = Channel<ComposeEffectV2>(Channel.BUFFERED)
    val effects: Flow<ComposeEffectV2> = effectChannel.receiveAsFlow()

    private var channelsJob: Job? = null
    private var submitJob: Job? = null
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        loadSources()
    }

    private fun loadSources(applyPreselection: Boolean = true) {
        scope.launch {
            runCatching { dependencies.sources() }.fold(
                onSuccess = { sources ->
                    dispatch(
                        ComposeEventV2.SourcesLoaded(
                            sources = sources,
                            preferredSourceId = startSourceId.takeIf { applyPreselection },
                            preferredChannelId = initialChannelId.takeIf { applyPreselection },
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.SourcesFailed(error.message ?: "来源读取失败"),
                    )
                },
            )
        }
    }

    fun stop() {
        channelsJob?.cancel()
        submitJob?.cancel()
    }

    fun dispatch(event: ComposeEventV2) {
        val reduction = ComposeReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ComposeEffectV2) {
        when (effect) {
            ComposeEffectV2.LoadSources -> loadSources(applyPreselection = false)
            is ComposeEffectV2.LoadChannels -> loadChannels(effect.sourceId)
            is ComposeEffectV2.RefreshChannels -> refreshChannels(effect.sourceId)
            is ComposeEffectV2.Submit -> submit(effect)
            is ComposeEffectV2.Finished -> effectChannel.trySend(effect)
            ComposeEffectV2.Cancelled -> effectChannel.trySend(ComposeEffectV2.Cancelled)
        }
    }

    private fun loadChannels(sourceId: String) {
        channelsJob?.cancel()
        channelsJob = scope.launch {
            dependencies.channels(sourceId).fold(
                onSuccess = { groups ->
                    dispatch(ComposeEventV2.ChannelsLoaded(sourceId, groups))
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.ChannelsFailed(
                            sourceId = sourceId,
                            message = error.message ?: "板块读取失败",
                        ),
                    )
                },
            )
        }
    }

    private fun refreshChannels(sourceId: String) {
        channelsJob?.cancel()
        channelsJob = scope.launch {
            dependencies.refreshChannels(sourceId).fold(
                onSuccess = { loadChannels(sourceId) },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.ChannelsFailed(
                            sourceId = sourceId,
                            message = error.message ?: "刷新板块失败",
                        ),
                    )
                },
            )
        }
    }

    private fun submit(effect: ComposeEffectV2.Submit) {
        submitJob?.cancel()
        submitJob = scope.launch {
            dependencies.submit(
                sourceId = effect.sourceId,
                channelId = effect.channelId,
                title = effect.title,
                body = effect.body,
            ).fold(
                onSuccess = { result ->
                    dispatch(
                        ComposeEventV2.SubmitSucceeded(
                            result.copy(
                                sourceId = result.sourceId.ifBlank { effect.sourceId },
                            ),
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ComposeEventV2.SubmitFailed(error.message ?: "发布失败"),
                    )
                },
            )
        }
    }
}
