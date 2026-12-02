package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/** Everything that can happen to the Topic screen, including async completions. */
sealed interface TopicAction {
    data class ChannelNameLoaded(val name: String) : TopicAction
    data class ChannelDetailLoaded(val channel: Channel) : TopicAction
    data class ChannelDetailFailed(val error: AppError) : TopicAction
    data class TopicsReplaced(val topics: Flow<PagingData<Topic>>) : TopicAction
    data class PageRequested(val page: Int) : TopicAction
    data class InfoDialogToggled(val show: Boolean) : TopicAction
    data class SigningChanged(val isSigning: Boolean) : TopicAction
    data class SigningCompleted(val message: String) : TopicAction
    data class ActionMessageRaised(val message: String) : TopicAction
    data object ActionMessageShown : TopicAction
    data object RulesLoading : TopicAction
    data class RulesLoaded(val rules: ForumRuleDetail) : TopicAction
    data class RulesFailed(val message: String) : TopicAction
    data class RulesDialogToggled(val show: Boolean) : TopicAction
}

/**
 * Pure, synchronous transitions for the Topic screen. No coroutines, repositories, Compose or
 * logging: the reducer is the only place where [TopicUiState] changes.
 */
object TopicReducer {
    fun reduce(state: TopicUiState, action: TopicAction): TopicUiState = when (action) {
        is TopicAction.ChannelNameLoaded -> state.copy(channelName = action.name)
        is TopicAction.ChannelDetailLoaded -> state.copy(
            channelDetail = UiStateWrapper.Success(action.channel),
        )

        is TopicAction.ChannelDetailFailed -> state.copy(
            channelDetail = UiStateWrapper.Error(action.error),
        )

        is TopicAction.TopicsReplaced -> state.copy(topics = action.topics)
        is TopicAction.PageRequested -> state.copy(page = action.page)
        is TopicAction.InfoDialogToggled -> state.copy(showInfoDialog = action.show)
        is TopicAction.SigningChanged -> state.copy(isSigning = action.isSigning)
        is TopicAction.SigningCompleted -> state.copy(
            actionMessage = action.message,
            isSigning = false,
        )

        is TopicAction.ActionMessageRaised -> state.copy(actionMessage = action.message)
        TopicAction.ActionMessageShown -> state.copy(actionMessage = null)
        TopicAction.RulesLoading -> state.copy(
            isLoadingRules = true,
            showRulesDialog = true,
        )

        is TopicAction.RulesLoaded -> state.copy(
            forumRules = action.rules,
            isLoadingRules = false,
            showRulesDialog = true,
        )

        is TopicAction.RulesFailed -> state.copy(
            actionMessage = action.message,
            isLoadingRules = false,
            showRulesDialog = false,
        )

        is TopicAction.RulesDialogToggled -> state.copy(showRulesDialog = action.show)
    }
}

/**
 * Shared state holder for the Topic sub-holders. It owns the only mutable state flow and the
 * one-shot effect channel; holders only dispatch actions or send effects.
 */
class TopicStateStore(initial: TopicUiState = TopicUiState()) {
    private val mutableState = MutableStateFlow(initial)
    val state: StateFlow<TopicUiState> = mutableState.asStateFlow()

    private val effectChannel = EventChannel<TopicContract.Effect>(EventChannel.BUFFERED)
    val effects: Flow<TopicContract.Effect> = effectChannel.receiveAsFlow()

    fun dispatch(action: TopicAction) {
        mutableState.update { TopicReducer.reduce(it, action) }
    }

    fun sendEffect(effect: TopicContract.Effect) {
        effectChannel.trySend(effect)
    }
}