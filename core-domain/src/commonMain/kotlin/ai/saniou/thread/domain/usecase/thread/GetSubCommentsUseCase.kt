package ai.saniou.thread.domain.usecase.thread

import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.repository.TopicRepository

class GetSubCommentsUseCase(
    private val topicRepository: TopicRepository
) {
    suspend operator fun invoke(
        sourceId: String,
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> {
        return topicRepository.getSubComments(sourceId, topicId, commentId, page)
    }
}
