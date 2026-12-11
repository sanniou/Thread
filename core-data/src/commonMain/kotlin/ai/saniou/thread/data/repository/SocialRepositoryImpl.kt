package ai.saniou.thread.data.repository

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.SocialCursorPosition
import ai.saniou.thread.data.paging.SocialCursorTokens
import ai.saniou.thread.data.source.social.ActivityPubSocialConnector
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.SocialPostEntity
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.ContentRelationKind
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialCapabilities
import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialCursor
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialReplyDraft
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.SocialRepository
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.map
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.paging3.QueryPagingSource
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlin.time.Clock

class SocialRepositoryImpl(
    private val db: Database,
    private val client: HttpClient,
) : SocialRepository {
    override fun observeSources(): Flow<List<SocialSourceDescriptor>> =
        db.socialQueries.getSocialSources().asFlow().mapToList(ioDispatcher).map { rows ->
            rows.map { SocialSourceDescriptor(it.id, it.displayName, it.baseUrl, it.enabled != 0L) }
        }

    override suspend fun getSources(): List<SocialSourceDescriptor> = withContext(ioDispatcher) {
        db.socialQueries.getSocialSources().executeAsList().map {
            SocialSourceDescriptor(it.id, it.displayName, it.baseUrl, it.enabled != 0L)
        }
    }

    override fun getTimeline(sourceIds: Set<String>?, query: String): Flow<PagingData<SocialPost>> {
        val ids = sourceIds ?: db.socialQueries.getEnabledSocialSources().executeAsList().mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) return flowOf(PagingData.empty())
        return Pager(
            config = threadPagingConfig(pageSize = 30),
            pagingSourceFactory = {
                QueryPagingSource(
                    transacter = db.socialQueries,
                    context = Dispatchers.Default,
                    countQuery = db.socialQueries.countSocialTimeline(ids, query.trim()),
                    queryProvider = { limit, offset ->
                        db.socialQueries.getSocialTimelinePaging(ids, query.trim(), limit, offset)
                    },
                )
            },
        ).flow.map { data -> data.map(SocialPostEntity::toDomain) }
    }

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> = withContext(ioDispatcher) {
        val ids = sourceIds ?: db.socialQueries.getEnabledSocialSources()
            .executeAsList()
            .mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) emptyList()
        else db.socialQueries.getSocialTimelinePaging(ids, "", limit, offset)
            .executeAsList()
            .map(SocialPostEntity::toDomain)
    }

    /**
     * One keyset page of the local social cache.
     *
     * The token is the `(createdAt, sourceId, id)` position of the previous page's
     * last row; the SQL predicate is the strict "after" position in the same
     * `createdAt DESC, sourceId ASC, id DESC` order as the legacy offset query.
     * One extra row is read so `next` only exists when another row really does.
     * The connector's `max_id`/`min_id` cursor is not part of this token: it stays
     * inside [refresh], which is the only method that talks to the network.
     */
    override suspend fun getCachedPostsPage(
        sourceIds: Set<String>?,
        query: String,
        request: PageRequest,
    ): Result<Page<SocialPost>> = withContext(ioDispatcher) {
        runCatching {
            require(sourceIds == null || sourceIds.size <= 1) {
                "A social cache page is scoped to all enabled sources or one selected source; " +
                    "got ${sourceIds?.size ?: 0} sources"
            }
            val normalizedQuery = query.trim()
            val scopeSourceId = sourceIds?.singleOrNull()
            val tokens = SocialCursorTokens(
                query = LocalPagingQueries.social(scopeSourceId, normalizedQuery),
            )
            val cursor = tokens.cursorOf(request)
            val ids = sourceIds ?: db.socialQueries.getEnabledSocialSources()
                .executeAsList()
                .mapTo(mutableSetOf()) { it.id }
            if (ids.isEmpty()) {
                return@runCatching tokens.page(
                    items = emptyList<SocialPost>(),
                    nextToken = null,
                    totalItems = 0L,
                )
            }

            val rows = db.socialQueries.getSocialTimelineKeyset(
                sourceIds = ids,
                query = normalizedQuery,
                cursorCreatedAt = cursor?.createdAt,
                cursorSourceId = cursor?.sourceId,
                cursorId = cursor?.id,
                limit = request.limit.toLong() + 1,
            ).executeAsList()
            val items = rows.take(request.limit).map(SocialPostEntity::toDomain)
            val nextToken = if (rows.size > request.limit && items.isNotEmpty()) {
                val last = items.last()
                tokens.encode(
                    SocialCursorPosition(
                        createdAt = last.createdAtEpochMillis,
                        sourceId = last.sourceId,
                        id = last.id,
                    )
                )
            } else {
                null
            }
            tokens.page(
                items = items,
                nextToken = nextToken,
                totalItems = db.socialQueries.countSocialTimeline(ids, normalizedQuery).executeAsOne(),
            )
        }
    }

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? = withContext(ioDispatcher) {
        db.socialQueries.getSocialPost(sourceId, postId).executeAsOneOrNull()?.toDomain()
    }

    override suspend fun getReplies(sourceId: String, parentId: String): List<SocialPost> =
        withContext(ioDispatcher) {
            db.socialQueries.getSocialReplies(sourceId, parentId)
                .executeAsList()
                .map(SocialPostEntity::toDomain)
        }

    override suspend fun upsertSource(
        descriptor: SocialSourceDescriptor,
        accessToken: String?,
    ) = withContext(ioDispatcher) {
        val existing = db.socialQueries.getSocialSource(descriptor.id).executeAsOneOrNull()
        db.transaction {
            db.socialQueries.upsertSocialSource(
                id = descriptor.id,
                displayName = descriptor.displayName,
                baseUrl = descriptor.baseUrl.trimEnd('/'),
                enabled = descriptor.enabled.asLong(),
                lastSyncAt = existing?.lastSyncAt,
            )
            if (accessToken != null) {
                if (accessToken.isBlank()) db.keyValueQueries.deleteKeyValue(tokenKey(descriptor.id))
                else db.keyValueQueries.insertKeyValue(tokenKey(descriptor.id), accessToken)
            }
            // A new credential or base URL must not keep a cached adapter (and its
            // memoized account preferences) alive.
            connectors.remove(descriptor.id)
            if (existing != null && existing.baseUrl.trimEnd('/') != descriptor.baseUrl.trimEnd('/')) {
                db.socialQueries.deleteSocialPostsBySource(descriptor.id)
            }
        }
    }

    override suspend fun removeSource(sourceId: String) = withContext(ioDispatcher) {
        connectors.remove(sourceId)
        db.transaction {
            db.socialQueries.deleteSocialSource(sourceId)
            db.keyValueQueries.deleteKeyValue(tokenKey(sourceId))
        }
    }

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport = supervisorScope {
        val sources = withContext(ioDispatcher) {
            db.socialQueries.getEnabledSocialSources().executeAsList()
                .filter { sourceIds == null || it.id in sourceIds }
        }
        val results = sources.map { source ->
            async {
                source.id to runCatching {
                    val connector = connector(source.id, source.baseUrl)
                    val storedCursor = withContext(ioDispatcher) {
                        db.socialQueries.getSocialCursor(source.id).executeAsOneOrNull()?.let { cursor ->
                            if (direction == CursorDirection.NEWER) cursor.newerCursor else cursor.olderCursor
                        }
                    }
                    val page = connector.timeline(
                        storedCursor?.let { SocialCursor(it, direction) },
                    ).getOrThrow()
                    persistPage(source.id, page.items, page.newerCursor, page.olderCursor)
                }
            }
        }.awaitAll()
        SocialRefreshReport(
            refreshedSourceIds = results.mapNotNullTo(mutableSetOf()) { (id, result) -> id.takeIf { result.isSuccess } },
            failures = results.mapNotNull { (id, result) ->
                result.exceptionOrNull()?.let { id to (it.message ?: it::class.simpleName ?: "Unknown error") }
            }.toMap(),
        )
    }

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> = runCatching {
        val source = withContext(ioDispatcher) {
            db.socialQueries.getSocialSource(sourceId).executeAsOneOrNull()
                ?: error("Social source not found: $sourceId")
        }
        val updated = connector(source.id, source.baseUrl)
            .interact(postId, interaction, enabled).getOrThrow()
        withContext(ioDispatcher) { db.socialQueries.upsert(updated) }
        updated
    }

    /**
     * One real conversation read for one post of one source. The connector's answer
     * is written into the cache as plain posts plus their reply edges, so the
     * timeline/detail reads and [getReplies] see the same rows. Timeline cursors and
     * the source's last-sync stamp are deliberately not touched: a conversation read
     * is not a timeline sync and must not advance either.
     */
    override suspend fun conversation(sourceId: String, postId: String): Result<SocialConversation> =
        runCatching {
            val source = withContext(ioDispatcher) {
                db.socialQueries.getSocialSource(sourceId).executeAsOneOrNull()
                    ?: error("Social source not found: $sourceId")
            }
            val conversation = connector(source.id, source.baseUrl)
                .conversation(postId).getOrThrow()
            persistConversation(source.id, conversation)
            conversation
        }

    private suspend fun persistConversation(
        sourceId: String,
        conversation: SocialConversation,
    ) = withContext(ioDispatcher) {
        val now = Clock.System.now().toEpochMilliseconds()
        db.transaction {
            (conversation.ancestors + conversation.descendants)
                .distinctBy { it.id }
                .forEach { post ->
                    db.socialQueries.upsert(post.copy(sourceId = sourceId))
                    post.replyToId?.takeIf { it != post.id }?.let { targetId ->
                        db.contentGraphQueries.upsertSocialEdge(
                            post.copy(sourceId = sourceId),
                            targetId,
                            ContentRelationKind.REPLY_TO,
                            now,
                        )
                    }
                }
        }
    }

    /**
     * One real reply: the connector publishes first, then the returned status and its
     * `REPLY_TO` edge are written in one transaction.
     *
     * The write happens after the network call on purpose: a 422 leaves the cache
     * untouched instead of storing a reply the server never accepted. No inbox event
     * is emitted for the author's own reply, and no cursor or `lastSyncAt` is touched
     * — this is authoring, not a timeline sync.
     */
    override suspend fun reply(
        sourceId: String,
        postId: String,
        body: String,
        contentWarning: String?,
    ): Result<SocialPost> = runCatching {
        val draft = SocialReplyDraft(postId = postId, body = body, contentWarning = contentWarning)
        require(draft.isSendable) { "A reply needs a post id and a non-empty body" }
        val source = withContext(ioDispatcher) {
            db.socialQueries.getSocialSource(sourceId).executeAsOneOrNull()
                ?: error("Social source not found: $sourceId")
        }
        val published = connector(source.id, source.baseUrl)
            .reply(
                postId = draft.postId,
                body = draft.body,
                contentWarning = draft.contentWarning,
            )
            .getOrThrow()
            .copy(
                sourceId = sourceId,
                // The reply we asked for is the parent even if the server's answer
                // omits `in_reply_to_id`; the edge must exist, not be inferred later.
                replyToId = postId,
            )
        withContext(ioDispatcher) { persistReply(published) }
        published
    }

    private suspend fun persistReply(post: SocialPost) =
        withContext(ioDispatcher) {
            val now = Clock.System.now().toEpochMilliseconds()
            db.transaction {
                db.socialQueries.upsert(post)
                post.replyToId?.takeIf { it != post.id }?.let { targetId ->
                    db.contentGraphQueries.upsertSocialEdge(
                        post,
                        targetId,
                        ContentRelationKind.REPLY_TO,
                        now,
                    )
                }
            }
        }

    /**
     * The adapter's declared capabilities. Building the connector reads the stored
     * token and nothing else, so this is a local answer; a source without a token is
     * a real failure instead of a silent "no capabilities".
     */
    override suspend fun capabilities(sourceId: String): Result<SocialCapabilities> = runCatching {
        val source = withContext(ioDispatcher) {
            db.socialQueries.getSocialSource(sourceId).executeAsOneOrNull()
                ?: error("Social source not found: $sourceId")
        }
        connector(source.id, source.baseUrl).capabilities
    }

    /**
     * One adapter instance per (source, base URL, token).
     *
     * The adapter memoizes what must not be re-read per call — today the account's
     * default visibility (`verify_credentials`), which a reply needs and which must
     * cost one request per account, not one per reply. A token or base-URL change
     * drops the instance so a re-registered source never reuses a stale credential.
     */
    private suspend fun connector(sourceId: String, baseUrl: String): ActivityPubSocialConnector {
        val token = withContext(ioDispatcher) {
            db.keyValueQueries.getKeyValue(tokenKey(sourceId)).executeAsOneOrNull()?.content
        } ?: error("Social source '$sourceId' requires an access token")
        val normalized = baseUrl.trimEnd('/')
        return connectorMutex.withLock {
            val cached = connectors[sourceId]
            if (cached != null && cached.baseUrl == normalized && cached.token == token) {
                cached.connector
            } else {
                ActivityPubSocialConnector(sourceId, normalized, token, client).also { created ->
                    connectors[sourceId] = CachedConnector(normalized, token, created)
                }
            }
        }
    }

    private data class CachedConnector(
        val baseUrl: String,
        val token: String,
        val connector: ActivityPubSocialConnector,
    )

    private val connectors = mutableMapOf<String, CachedConnector>()
    private val connectorMutex = Mutex()

    private suspend fun persistPage(
        sourceId: String,
        posts: List<SocialPost>,
        newerCursor: SocialCursor?,
        olderCursor: SocialCursor?,
    ) = withContext(ioDispatcher) {
        val now = Clock.System.now().toEpochMilliseconds()
        db.transaction {
            posts.forEach { post ->
                val existing = db.socialQueries.getSocialPost(sourceId, post.id).executeAsOneOrNull()
                val duplicate = post.canonicalUrl?.let {
                    db.socialQueries.getSocialPostByCanonicalUrl(it).executeAsOneOrNull()
                }
                db.socialQueries.upsert(post)
                if (existing == null) {
                    val muted = db.inboxEventQueries.getInboxSourcePreference(sourceId)
                        .executeAsOneOrNull()?.muted ?: 0L
                    db.inboxEventQueries.upsertInboxEvent(
                        id = "social:$sourceId:${post.id}",
                        kind = InboxKind.SUBSCRIPTION_UPDATE.name,
                        sourceId = sourceId,
                        title = post.author.displayName,
                        summary = post.body.stripHtml().take(320),
                        contentKind = ContentReferenceKind.SOCIAL_POST.name,
                        contentId = post.id,
                        contentSourceId = sourceId,
                        parentId = null,
                        canonicalUrl = post.canonicalUrl,
                        occurredAt = post.createdAtEpochMillis,
                        readAt = null,
                        muted = muted,
                        priority = 0,
                        actorName = post.author.displayName.takeIf { it.isNotBlank() },
                    )
                }
                post.replyToId?.takeIf { it != post.id }?.let { targetId ->
                    db.contentGraphQueries.upsertSocialEdge(post, targetId, ContentRelationKind.REPLY_TO, now)
                }
                post.repostOfId?.takeIf { it != post.id }?.let { targetId ->
                    db.contentGraphQueries.upsertSocialEdge(post, targetId, ContentRelationKind.REPOST_OF, now)
                }
                duplicate?.takeIf { it.id != post.id || it.sourceId != post.sourceId }?.let { target ->
                    db.contentGraphQueries.upsertContentEdge(
                        fromKind = ContentReferenceKind.SOCIAL_POST.name,
                        fromId = post.id,
                        fromSourceId = post.sourceId,
                        fromParentId = "",
                        toKind = ContentReferenceKind.SOCIAL_POST.name,
                        toId = target.id,
                        toSourceId = target.sourceId,
                        toParentId = "",
                        relation = ContentRelationKind.CANONICAL_DUPLICATE.name,
                        weight = 1.0,
                        createdAt = now,
                    )
                }
                post.canonicalUrl?.let { url ->
                    db.articleQueries.getArticleByLink(url).executeAsOneOrNull()?.let { article ->
                        db.contentGraphQueries.upsertContentEdge(
                            fromKind = ContentReferenceKind.SOCIAL_POST.name,
                            fromId = post.id,
                            fromSourceId = post.sourceId,
                            fromParentId = "",
                            toKind = ContentReferenceKind.ARTICLE.name,
                            toId = article.id,
                            toSourceId = article.feedSourceId,
                            toParentId = "",
                            relation = ContentRelationKind.CANONICAL_DUPLICATE.name,
                            weight = 1.0,
                            createdAt = now,
                        )
                    }
                }
            }
            db.socialQueries.upsertSocialCursor(
                sourceId = sourceId,
                newerCursor = newerCursor?.value,
                olderCursor = olderCursor?.value,
                updatedAt = now,
            )
            db.socialQueries.updateSocialSourceSync(now, sourceId)
        }
    }

    private fun tokenKey(sourceId: String) = "social_access_token_$sourceId"
}

private suspend fun ai.saniou.thread.db.table.SocialQueries.upsert(post: SocialPost) {
    upsertSocialPost(
        id = post.id,
        sourceId = post.sourceId,
        authorId = post.author.id,
        authorName = post.author.displayName,
        authorHandle = post.author.handle,
        authorAvatarUrl = post.author.avatarUrl,
        authorVerified = post.author.verified.asLong(),
        body = post.body,
        createdAt = post.createdAtEpochMillis,
        contentWarning = post.contentWarning,
        mediaJson = socialJson.encodeToString<List<SocialMedia>>(post.media),
        interactionCountsJson = socialJson.encodeToString<Map<SocialInteraction, Long>>(post.interactionCounts),
        permittedInteractionsJson = socialJson.encodeToString<Set<SocialInteraction>>(post.permittedInteractions),
        activeInteractionsJson = socialJson.encodeToString<Set<SocialInteraction>>(post.activeInteractions),
        canonicalUrl = post.canonicalUrl,
        replyToId = post.replyToId,
        repostOfId = post.repostOfId,
    )
}

private suspend fun ai.saniou.thread.db.table.ContentGraphQueries.upsertSocialEdge(
    post: SocialPost,
    targetId: String,
    relation: ContentRelationKind,
    now: Long,
) = upsertContentEdge(
    fromKind = ContentReferenceKind.SOCIAL_POST.name,
    fromId = post.id,
    fromSourceId = post.sourceId,
    fromParentId = "",
    toKind = ContentReferenceKind.SOCIAL_POST.name,
    toId = targetId,
    toSourceId = post.sourceId,
    toParentId = "",
    relation = relation.name,
    weight = 1.0,
    createdAt = now,
)

private fun SocialPostEntity.toDomain() = SocialPost(
    id = id,
    sourceId = sourceId,
    author = SocialIdentity(authorId, authorName, authorHandle, authorAvatarUrl, authorVerified != 0L),
    body = body,
    createdAtEpochMillis = createdAt,
    contentWarning = contentWarning,
    media = socialJson.decodeFromString(mediaJson),
    interactionCounts = socialJson.decodeFromString(interactionCountsJson),
    permittedInteractions = socialJson.decodeFromString(permittedInteractionsJson),
    activeInteractions = socialJson.decodeFromString(activeInteractionsJson),
    canonicalUrl = canonicalUrl,
    replyToId = replyToId,
    repostOfId = repostOfId,
)

private val socialJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private fun Boolean.asLong() = if (this) 1L else 0L
private fun String.stripHtml() = replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
