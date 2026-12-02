package ai.saniou.forum.workflow.forumdetail

import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Effect
import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Event
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val FORUM_DETAIL_LOAD_FAILED_MESSAGE = "吧资料加载失败"

/** Source capabilities that gate the profile and its rules button. */
data class ForumDetailCapabilities(
    val supportsForumDetail: Boolean,
    val supportsForumRules: Boolean,
)

/**
 * The narrow dependency set of the forum profile: the two leaf calls this screen makes.
 */
data class ForumDetailDependencies(
    val sourceId: String,
    val channelId: String,
    val forumName: String,
    val capabilities: ForumDetailCapabilities,
    val getForumDetail: suspend (
        sourceId: String,
        channelId: String,
    ) -> Result<ForumDetail>,
    val getForumRules: suspend (
        sourceId: String,
        channelId: String,
    ) -> ForumRuleDetail,
)

/**
 * Owns forum-profile loading and the lazy rules sheet. Plain Kotlin: no DI, Compose,
 * Voyager or hard-coded dispatcher.
 */
class ForumDetailStateHolder(
    private val dependencies: ForumDetailDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        ForumDetailUiState(
            channelId = dependencies.channelId,
            forumName = dependencies.forumName,
            isLoading = true,
            isSupported = dependencies.capabilities.supportsForumDetail,
            supportsRules = dependencies.capabilities.supportsForumRules,
        ),
    )
    val state: StateFlow<ForumDetailUiState> = _state.asStateFlow()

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
            Event.LoadRules -> loadRules()
            Event.HideRules -> dispatch(ForumDetailAction.RulesDismissed)
            is Event.OpenThread -> scope.launch {
                effectChannel.send(Effect.NavigateToThread(event.topicId))
            }
        }
    }

    private fun load() {
        val requestId = ++loadRequestId
        if (!state.value.isSupported) {
            dispatch(ForumDetailAction.LoadSkippedUnsupported)
            return
        }
        dispatch(ForumDetailAction.LoadStarted)
        scope.launch {
            dependencies.getForumDetail(dependencies.sourceId, dependencies.channelId)
                .onSuccess { detail ->
                    if (requestId != loadRequestId) return@onSuccess
                    dispatch(ForumDetailAction.Loaded(detail))
                }
                .onFailure { error ->
                    if (requestId != loadRequestId) return@onFailure
                    dispatch(
                        ForumDetailAction.LoadFailed(
                            error.message?.takeIf(String::isNotBlank)
                                ?: FORUM_DETAIL_LOAD_FAILED_MESSAGE,
                        ),
                    )
                }
        }
    }

    private fun loadRules() {
        if (!state.value.supportsRules) return
        if (state.value.isLoadingRules) return
        dispatch(ForumDetailAction.RulesLoadStarted)
        scope.launch {
            val rules: ForumRuleDetail? = runCatching {
                dependencies.getForumRules(dependencies.sourceId, dependencies.channelId)
            }.getOrNull()
            dispatch(ForumDetailAction.RulesLoadFinished(rules))
        }
    }

    private fun dispatch(action: ForumDetailAction) {
        _state.update { ForumDetailReducer.reduce(it, action) }
    }
}
