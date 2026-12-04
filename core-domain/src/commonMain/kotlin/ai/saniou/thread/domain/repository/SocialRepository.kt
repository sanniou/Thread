package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.social.CursorDirection
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

interface SocialRepository {
    fun observeSources(): Flow<List<SocialSourceDescriptor>>
    suspend fun getSources(): List<SocialSourceDescriptor>
    fun getTimeline(sourceIds: Set<String>? = null, query: String = ""): Flow<PagingData<SocialPost>>
    suspend fun getCachedPosts(
        sourceIds: Set<String>? = null,
        limit: Long = 30,
        offset: Long = 0,
    ): List<SocialPost>
    suspend fun getPost(sourceId: String, postId: String): SocialPost?
    suspend fun upsertSource(descriptor: SocialSourceDescriptor, accessToken: String? = null)
    suspend fun removeSource(sourceId: String)
    suspend fun refresh(
        sourceIds: Set<String>? = null,
        direction: CursorDirection = CursorDirection.NEWER,
    ): SocialRefreshReport
    suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost>

    /**
     * Reads the post's conversation from the connector and persists every returned
     * post (ancestors and descendants) into the social cache.
     *
     * A source whose connector has no conversation endpoint fails; the default is a
     * real failure rather than an empty [SocialConversation], so callers can tell
     * "no endpoint" from "no replies".
     */
    suspend fun conversation(sourceId: String, postId: String): Result<SocialConversation> =
        Result.failure(UnsupportedOperationException("社交来源 $sourceId 不支持会话读取"))

    /**
     * Cached direct replies to a post, oldest first.
     *
     * This is a cache read only: it never performs a network call and never
     * invents a reply. A repository without reply storage answers with an empty
     * list because it truly holds no cached reply rows.
     */
    suspend fun getReplies(sourceId: String, parentId: String): List<SocialPost> = emptyList()
}
