package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Owns topic-screen actions with side effects: channel sign-in, forum rules, cached-mode
 * fallback and action messages.
 */
class TopicActionStateHolder(
    private val dependencies: TopicActionDependencies,
    private val capabilities: SourceCapabilities,
    private val store: TopicStateStore,
    private val scope: CoroutineScope,
) {

    fun signChannel() {
        if (!capabilities.supportsChannelSign || store.state.value.isSigning) return
        scope.launch {
            store.dispatch(TopicAction.SigningChanged(true))
            val current = store.state.value
            val channel = (current.channelDetail as? UiStateWrapper.Success)?.value
                ?: fallbackChannel(current.channelName)
            val message = runCatching {
                dependencies.signChannel(channel)
            }.getOrElse { error ->
                dependencies.text.actionFailed(error.message ?: error.toString())
            }
            store.dispatch(TopicAction.SigningCompleted(message))
        }
    }

    fun loadForumRules() {
        if (!capabilities.supportsForumRules || store.state.value.isLoadingRules) return
        scope.launch {
            store.dispatch(TopicAction.RulesLoading)
            runCatching {
                dependencies.forumRules()
            }.onSuccess { rules ->
                store.dispatch(TopicAction.RulesLoaded(rules))
            }.onFailure { error ->
                store.dispatch(
                    TopicAction.RulesFailed(
                        dependencies.text.actionFailed(error.message ?: error.toString()),
                    ),
                )
            }
        }
    }

    fun showCache() {
        scope.launch { dependencies.setFallbackMode() }
    }

    fun toggleRulesDialog(show: Boolean) {
        store.dispatch(TopicAction.RulesDialogToggled(show))
    }

    fun actionMessageShown() {
        store.dispatch(TopicAction.ActionMessageShown)
    }

    private fun fallbackChannel(channelName: String): Channel {
        val route = dependencies.route
        val name = channelName.ifBlank { route.channelId }
        return Channel(
            id = route.channelId,
            name = name,
            displayName = name,
            description = "",
            descriptionText = null,
            groupId = route.channelCategoryId,
            groupName = "",
            sourceName = route.sourceId,
            sort = null,
            topicCount = null,
            postCount = null,
            autoDelete = null,
            sourceId = route.sourceId,
        )
    }
}