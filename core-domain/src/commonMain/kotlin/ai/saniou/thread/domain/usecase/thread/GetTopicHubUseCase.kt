package ai.saniou.thread.domain.usecase.thread

import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.repository.TopicHubRepository

class GetTopicHubUseCase(
    private val repository: TopicHubRepository,
) {
    suspend operator fun invoke(
        sourceId: String,
        topicId: String,
        topicName: String = "",
    ): Result<TopicHub> =
        repository.getTopicHub(sourceId, topicId, topicName)
}
