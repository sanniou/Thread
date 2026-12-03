package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.UploadProgress

data class PostResult(
    val sourceId: String,
    val postId: String? = null,
    val topicId: String? = null,
    val message: String? = null,
)

interface PostRepository {
    suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult

    /**
     * Same as [createThread] but forwards real attachment upload progress when the
     * source's posting connector can measure it. The default implementation reports
     * nothing, which keeps every existing repository honest and source-agnostic.
     */
    suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult = createThread(sourceId, channelId, draft)

    suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult
}
