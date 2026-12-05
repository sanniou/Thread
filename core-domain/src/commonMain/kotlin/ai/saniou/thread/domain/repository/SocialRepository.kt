package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialCapabilities
import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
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

    /**
     * One bounded page of the local social cache, in the timeline's stable order
     * (`createdAt DESC, sourceId ASC, id DESC`).
     *
     * The request anchor is the opaque token returned by the previous page; the
     * repository maps it to a keyset position and reads `limit + 1` rows, so a
     * next token exists only when another row really does. A full page is not
     * proof and never fabricates a token. `previous` stays null: the local cache
     * timeline is forward-only (older rows), because the connector's `max_id`/
     * `min_id` cursor is internal to [refresh] and is not this token.
     *
     * [query] is the same body/author search text as [getCachedPosts]; the
     * request fingerprint must come from `LocalPagingQueries.social(sourceId,
     * query)` so the adapter and this repository cannot disagree about the scope.
     * [totalItems] is the separate count query for the same scope.
     *
     * The scope is either every enabled source (`sourceIds == null`) or one
     * selected source; a multi-source set has no single token identity and is
     * rejected rather than folded into a colliding fingerprint.
     */
    suspend fun getCachedPostsPage(
        sourceIds: Set<String>? = null,
        query: String = "",
        request: PageRequest,
    ): Result<Page<SocialPost>> = Result.failure(
        UnsupportedOperationException("社交缓存分页未接入"),
    )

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
     * Publishes a reply through the source's connector and persists the status the
     * server returned, plus its `REPLY_TO` edge to [postId].
     *
     * Nothing is written on failure: the connector call happens before the write
     * transaction, so a rejected reply leaves the cache exactly as it was. Like
     * [conversation], a reply is not a timeline sync and never advances a cursor or
     * `lastSyncAt`.
     */
    suspend fun reply(
        sourceId: String,
        postId: String,
        body: String,
        contentWarning: String? = null,
    ): Result<SocialPost> = Result.failure(
        UnsupportedOperationException("社交来源 $sourceId 不支持发布回复"),
    )

    /**
     * The connector's declared capabilities for [sourceId] (`interactions`,
     * content warnings, media limits).
     *
     * Local by construction: the implementation builds the adapter from the stored
     * token and reads its declaration. It performs no network call, so a surface may
     * ask before it decides to render a composer.
     */
    suspend fun capabilities(sourceId: String): Result<SocialCapabilities> = Result.failure(
        UnsupportedOperationException("社交来源 $sourceId 不支持能力查询"),
    )

    /**
     * Cached direct replies to a post, oldest first.
     *
     * This is a cache read only: it never performs a network call and never
     * invents a reply. A repository without reply storage answers with an empty
     * list because it truly holds no cached reply rows.
     */
    suspend fun getReplies(sourceId: String, parentId: String): List<SocialPost> = emptyList()
}
