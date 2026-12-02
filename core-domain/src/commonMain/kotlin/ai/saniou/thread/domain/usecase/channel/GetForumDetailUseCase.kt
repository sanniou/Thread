package ai.saniou.thread.domain.usecase.channel

import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.repository.ForumDetailRepository

class GetForumDetailUseCase(
    private val repository: ForumDetailRepository,
) {
    suspend operator fun invoke(sourceId: String, channelId: String): Result<ForumDetail> =
        repository.getForumDetail(sourceId, channelId)
}
