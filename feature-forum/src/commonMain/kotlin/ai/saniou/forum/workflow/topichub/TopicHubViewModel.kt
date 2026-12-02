package ai.saniou.forum.workflow.topichub

import ai.saniou.forum.workflow.topichub.TopicHubContract.Effect
import ai.saniou.forum.workflow.topichub.TopicHubContract.Event
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.thread.GetTopicHubUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class TopicHubViewModelParams(
    val sourceId: String,
    val topicId: String,
    val topicName: String = "",
)

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [TopicHubStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class TopicHubViewModel(
    sourceId: String,
    topicId: String,
    topicName: String,
    getTopicHub: GetTopicHubUseCase,
    sourceRepository: SourceRepository,
) : ScreenModel {

    private val holder = TopicHubStateHolder(
        dependencies = TopicHubDependencies(
            sourceId = sourceId,
            topicId = topicId,
            topicName = topicName,
            supportsTopicHub = sourceRepository.getSource(sourceId)
                ?.capabilities?.supportsTopicHub == true,
            getTopicHub = { source, topic, name -> getTopicHub(source, topic, name) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<TopicHubUiState> = holder.state
    val effect: Flow<Effect> = holder.effect

    fun onEvent(event: Event) = holder.onEvent(event)
}
