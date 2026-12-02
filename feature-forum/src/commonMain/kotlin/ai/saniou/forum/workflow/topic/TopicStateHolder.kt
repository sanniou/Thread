package ai.saniou.forum.workflow.topic

import ai.saniou.forum.workflow.topic.TopicContract.Effect
import ai.saniou.forum.workflow.topic.TopicContract.Event
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Composition root of the Topic presentation logic: one state store, two narrow holders and
 * event routing. The ViewModel only constructs this class and delegates.
 */
class TopicStateHolder(
    dependencies: TopicDependencies,
    scope: CoroutineScope,
) {
    private val store = TopicStateStore(
        TopicUiState(capabilities = dependencies.capabilities),
    )

    private val metadata = TopicMetadataStateHolder(
        dependencies = dependencies.metadata,
        store = store,
        scope = scope,
    )

    private val actions = TopicActionStateHolder(
        dependencies = dependencies.actions,
        capabilities = dependencies.capabilities,
        store = store,
        scope = scope,
    )

    val state: StateFlow<TopicUiState> = store.state
    val effects: Flow<Effect> = store.effects
    val topics: Flow<PagingData<Topic>> = metadata.topics

    fun onEvent(event: Event) {
        when (event) {
            Event.Refresh -> Unit
            Event.ScrollToTop -> metadata.scrollToTop()
            is Event.JumpToPage -> metadata.jumpToPage(event.page)
            is Event.ToggleInfoDialog -> metadata.toggleInfoDialog(event.show)
            Event.ShowCache -> actions.showCache()
            Event.SignChannel -> actions.signChannel()
            Event.LoadForumRules -> actions.loadForumRules()
            is Event.ToggleRulesDialog -> actions.toggleRulesDialog(event.show)
            Event.ActionMessageShown -> actions.actionMessageShown()
        }
    }
}