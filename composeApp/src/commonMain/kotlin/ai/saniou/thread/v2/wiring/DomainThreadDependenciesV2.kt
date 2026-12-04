package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostExtras
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.v2.thread.PmParticipantV2
import ai.saniou.thread.v2.thread.ReplyDraftV2
import ai.saniou.thread.v2.thread.ReportReasonV2
import ai.saniou.thread.v2.thread.SetLikeV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadPollV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadReactionUpdateV2
import ai.saniou.thread.v2.thread.ThreadReactionV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import ai.saniou.thread.v2.thread.ThreadVariantV2
import kotlin.math.ceil
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Production adapter from `TopicRepository` / `PostRepository` to the thread port.
 *
 * The read path pages an in-memory comment list (page size from
 * `SourceCapabilities.commentPageSize`). Connectors that expose server windows
 * should replace [loadThread] with their window request instead of loading all
 * comments; the page does not care which strategy is used.
 *
 * Per-post actions are real connector calls when [registry] is supplied:
 * - like/unlike → `PostActionConnector.like/unlike`
 * - save/unsave → `BookmarkConnector.createBookmark/updateBookmark/deleteBookmark`
 *   (the created bookmark id is remembered per post for the lifetime of this adapter)
 * - report → `PostActionConnector.flagReasons` feeds the page's reason picker;
 *   `report(PostReport(...))` submits the chosen reason (the 2-arg entry point
 *   falls back to the server's first flag reason); the original post is reported
 *   with `flagTopic`
 * - delete → `PostActionConnector.deletePost`
 * - block author → the app's local content-block rule ([ContentBlockRepository]);
 *   no source connector exposes a server-side block. [loadThread] hides replies
 *   from blocked authors, so the rule is visible on the next read.
 * - markRead → best-effort `TopicTrackingConnector.trackVisit` plus the local
 *   last-read marker (the local marker is authoritative for the list).
 *
 * Reply drafts use the real `PostDraftRepository` under a `TOPIC` key when supplied; a
 * picked attachment travels into `PostDraft.attachment` and is uploaded by the
 * connector. `loadDraft` reads the index because it runs before the source is known.
 *
 * Honesty rules: an action whose connector is missing returns a failure so the
 * page rolls back / toasts; nothing reports success without a completed call.
 * Explicit lambdas ([setLike], [setSaved], [report], [delete], [block]) still win
 * over the registry for their 2-arg/legacy entry points; the reason-carrying
 * report overload always uses the connector (the callback has no reason slot).
 */
class DomainThreadDependenciesV2(
    private val topicRepository: TopicRepository,
    private val sourceRepository: SourceRepository,
    private val postRepository: PostRepository? = null,
    private val variant: ThreadVariantV2 = ThreadVariantV2.Discussion,
    private val currentUserId: String? = null,
    private val setLike: (suspend (SetLikeV2) -> Result<Long?>)? = null,
    private val setSaved: (suspend (topicId: String, postId: String, saved: Boolean) -> Result<Unit>)? = null,
    private val report: (suspend (topicId: String, postId: String) -> Result<Unit>)? = null,
    private val delete: (suspend (topicId: String, postId: String) -> Result<Unit>)? = null,
    private val block: (suspend (sourceId: String, authorId: String) -> Result<Unit>)? = null,
    private val saveDraft: (suspend (topicId: String, text: String) -> Unit)? = null,
    private val postDraftRepository: PostDraftRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onOpenEditor: (postId: String) -> Unit = {},
    private val onEmoji: () -> Unit = {},
    private val nowMs: () -> Long = { currentTimeMs() },
    private val registry: ConnectorRegistry? = null,
    private val contentBlockRepository: ContentBlockRepository? = null,
) : ThreadDependenciesV2 {

    /** Source of the most recently loaded thread; actions carry no source id. */
    private var activeSourceId: String? = null
    private val topicSources = mutableMapOf<String, String>()

    /** Bookmark entry ids created by this adapter, keyed by target identity. */
    private val bookmarkIds = mutableMapOf<String, String>()

    /** Topics whose server visit was already tracked, so paging does not re-POST it. */
    private val trackedVisits = mutableSetOf<String>()

    /**
     * Header of the last full topic window per topic.
     *
     * `/t/{id}/posts.json` (earlier/later/floor windows) has no topic payload, and replacing the
     * loaded header with a placeholder is exactly what the reader must not do, so the header
     * from the topic-level window is reused until the next refresh replaces it.
     */
    private val threadHeaders = mutableMapOf<String, ThreadHeaderV2>()

    /** Reaction palette advertised by the last topic window (`valid_reactions`). */
    private val reactionPalettes = mutableMapOf<String, List<String>>()

    /** PM participant management; unsupported for sources without the capability. */
    private val pm = ThreadPmPortV2(
        registry = registry,
        sourceIdFor = ::sourceIdFor,
    )

    /** Topic-scoped reply drafts; the source id is unknown until the thread loads. */
    private val drafts = ThreadDraftPortV2(
        repository = postDraftRepository,
        nowMs = nowMs,
        sourceIdFor = ::sourceIdFor,
    )

    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> = try {
        activeSourceId = request.sourceId
        topicSources[request.topicId] = request.sourceId
        // Metadata and detail are independent: a detail failure must not hide replies.
        val metadata = try {
            topicRepository.getTopicMetadata(request.sourceId, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val capabilities = resolveThreadCapabilitiesV2(
            sourceId = request.sourceId,
            metadata = metadata,
            sourceRepository = sourceRepository,
        )
        // A real post window beats the in-memory slice whenever the source exposes one. The
        // page-slice path below stays for connectors without `TopicStreamConnector` (Tieba/NMB).
        val stream = registry?.topicStream(request.sourceId)
            ?.takeIf { capabilities.supportsTopicWindow }
        if (stream != null) {
            return loadWindow(stream, request, metadata, capabilities)
        }
        val topic = try {
            topicRepository.getTopicDetail(request.sourceId, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        // Tieba/NMB page by offset and the v2 reader reads the cached flow, so the page
        // must be fetched explicitly. Without this, the reader only ever sees whatever
        // happened to be cached and reports an empty thread even though the server has replies.
        val commentFetch = runCatching {
            topicRepository.ensureTopicComments(
                sourceId = request.sourceId,
                topicId = request.topicId,
                page = request.page,
                isPoOnly = request.poOnly,
                isReverse = request.reverse,
            )
        }
        val comments = try {
            topicRepository.getTopicComments(
                sourceId = request.sourceId,
                topicId = request.topicId,
                isPoOnly = request.poOnly,
            ).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            topic?.comments.orEmpty()
        }
        if (comments.isEmpty() && commentFetch.isFailure) {
            return Result.failure(
                commentFetch.exceptionOrNull()
                    ?: IllegalStateException("回复加载失败"),
            )
        }
        if (metadata == null && topic == null) {
            return Result.failure(IllegalStateException("帖子不存在或加载失败"))
        }
        Result.success(
            buildPage(
                request = request,
                metadata = metadata,
                topic = topic,
                comments = commentsWithoutBlockedAuthors(comments),
                capabilities = capabilities,
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    /**
     * Reads a real post window through `TopicStreamConnector`.
     *
     * - no `postIds` and no `postNumber`: topic-level window (`GET /t/{id}.json`), which is the
     *   only call that also carries the topic header and `valid_reactions`,
     * - `postIds`: earlier/later edges name the exact posts, never an offset,
     * - `postNumber`: floor jump (`GET /t/{id}/{n}.json`), the server picks the window.
     *
     * Post #1 is presented as the OP and replies are everything else; the OP survives a floor
     * jump because the reducer keeps it when the window does not include it.
     */
    private suspend fun loadWindow(
        stream: TopicStreamConnector,
        request: ThreadRequestV2,
        metadata: TopicMetadata?,
        capabilities: SourceCapabilities,
    ): Result<ThreadPageDataV2> {
        val topicId = request.topicId
        val window = if (request.postIds.isNotEmpty() || request.postNumber != null) {
            stream.getPostWindow(
                topicId = topicId,
                postIds = request.postIds,
                postNumber = request.postNumber,
                ascending = true,
                includeSuggested = false,
            )
        } else {
            stream.getTopicWindow(
                TopicWindowRequest(topicId = topicId, trackVisit = true),
            )
        }.getOrThrow()

        val now = nowMs()
        val header = window.topic?.let { topic ->
            buildThreadHeaderV2(request, metadata, topic, window.posts, now, variant)
        } ?: threadHeaders[topicId]
        reactionPalettes[topicId] = window.validReactions
        header?.let { threadHeaders[topicId] = it }

        val blocked = commentsWithoutBlockedAuthors(window.posts).filter { it.floor != 1L }
        val byId = blocked.associateBy { it.id }
        val posts = buildList {
            val original = window.topic?.toOriginalPostV2(
                metadata = metadata,
                capabilities = capabilities,
                now = now,
                currentUserId = currentUserId,
                extras = window.posts.firstOrNull { it.floor == 1L }?.extras ?: PostExtras(),
            )
            if (original != null) add(original)
            blocked.forEach { comment ->
                add(comment.toReplyPostV2(window.topic, capabilities, now, byId, currentUserId))
            }
        }
        val resolvedHeader = header ?: buildThreadHeaderV2(
            request = request,
            metadata = metadata,
            topic = null,
            comments = window.posts,
            now = now,
            variant = variant,
        )
        if (header == null) threadHeaders[topicId] = resolvedHeader

        return Result.success(
            ThreadPageDataV2(
                header = resolvedHeader,
                capabilities = capabilities,
                posts = posts,
                page = 1,
                totalPages = 1,
                hasNext = false,
                hasPrevious = false,
                firstUnreadPostId = metadata?.lastViewedCommentId ?: window.topic?.lastViewedCommentId,
                stream = window.stream,
                highestPostNumber = window.highestPostNumber.toLong(),
                availableReactions = window.validReactions.ifEmpty {
                    reactionPalettes[topicId].orEmpty()
                },
                serverWindows = true,
                focusPostId = request.postNumber?.let { floor ->
                    posts.firstOrNull { it.floor == floor.toLong() }?.id
                },
            ),
        )
    }

    override suspend fun setPostLiked(request: SetLikeV2): Result<Long?> {
        setLike?.let { callback -> return callback(request) }
        val sourceId = sourceIdFor(request.topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入点赞"))
        val postId = serverPostId(request.topicId, request.postId)
        val result = if (request.liked) actions.like(postId) else actions.unlike(postId)
        // The page keeps its optimistic count; no connector returns an authoritative one.
        return result.map { null }
    }

    override suspend fun setPostSaved(
        topicId: String,
        postId: String,
        saved: Boolean,
    ): Result<Unit> {
        setSaved?.let { callback -> return callback(topicId, postId, saved) }
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val bookmarks = registry?.bookmarks(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入收藏"))
        val key = bookmarkKey(sourceId, topicId, postId)
        val known = bookmarkIds[key]

        if (saved) {
            // Re-saving a post we already bookmarked updates the existing entry; a
            // stale id falls back to creating a new bookmark instead of failing.
            if (known != null) {
                val updated = bookmarks.updateBookmark(known, BookmarkMutation())
                if (updated.isSuccess) return Result.success(Unit)
                bookmarkIds.remove(key)
            }
            val target = if (isOriginalPost(topicId, postId)) {
                BookmarkTarget(BookmarkableType.TOPIC, topicId)
            } else {
                BookmarkTarget(BookmarkableType.POST, postId)
            }
            return bookmarks.createBookmark(target).map { entry ->
                bookmarkIds[key] = entry.id
            }
        }

        val id = known ?: return Result.failure(
            UnsupportedOperationException("未取得收藏记录 ID，无法取消收藏"),
        )
        return bookmarks.deleteBookmark(id).map { bookmarkIds.remove(key) }
    }

    override suspend fun votePoll(
        topicId: String,
        postId: String,
        pollName: String,
        optionIds: List<String>,
    ): Result<ThreadPollV2> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val polls = registry?.pollVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入投票"))
        return polls.vote(topicId, serverPostId(topicId, postId), pollName, optionIds)
            .map { it.toThreadPollV2() }
    }

    override suspend fun setReaction(
        topicId: String,
        postId: String,
        reaction: String,
    ): Result<ThreadReactionUpdateV2> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val reactions = registry?.postReactions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入表情回应"))
        return reactions.toggleReaction(topicId, serverPostId(topicId, postId), reaction).map { state ->
            ThreadReactionUpdateV2(
                reactions = state.reactions.map { ThreadReactionV2(it.id, it.count) },
                mine = state.currentReaction,
            )
        }
    }

    override suspend fun setAcceptedAnswer(
        topicId: String,
        postId: String,
        accepted: Boolean,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val solved = registry?.solved(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入采纳答案"))
        val serverId = serverPostId(topicId, postId)
        return if (accepted) solved.acceptAnswer(topicId, serverId) else solved.unacceptAnswer(topicId, serverId)
    }

    override suspend fun sendReply(draft: ReplyDraftV2): Result<ThreadPostV2?> {
        val repository = postRepository ?: return Result.failure(
            UnsupportedOperationException("该来源未接入回复发送"),
        )
        repository.createReply(
            sourceId = draft.sourceId,
            topicId = draft.topicId,
            draft = PostDraft(
                content = draft.text,
                quotePostId = draft.quotePostId,
                subPostId = draft.replyToPostId,
                attachment = draft.attachment,
            ),
        )
        // The connector returns no presentation post; the store refreshes the tail.
        return Result.success(null)
    }

    override suspend fun reportPost(topicId: String, postId: String): Result<Unit> =
        submitReport(topicId, postId, reasonId = null, message = null, useCallback = true)

    override suspend fun reportReasons(topicId: String): Result<List<ReportReasonV2>> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("举报通道未接入"))
        return actions.flagReasons().map { reasons ->
            reasons.filter { it.isFlag }.map { reason ->
                ReportReasonV2(
                    id = reason.id,
                    label = reason.name.ifBlank { "举报" },
                    requiresMessage = reason.requireMessage,
                )
            }
        }
    }

    override suspend fun reportPost(
        topicId: String,
        postId: String,
        reasonId: Int?,
        message: String?,
    ): Result<Unit> = submitReport(topicId, postId, reasonId, message, useCallback = false)

    private suspend fun submitReport(
        topicId: String,
        postId: String,
        reasonId: Int?,
        message: String?,
        useCallback: Boolean,
    ): Result<Unit> {
        if (useCallback) {
            report?.let { callback -> return callback(topicId, postId) }
        }
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("举报通道未接入"))
        // Without a picker (2-arg entry point) use the server's first flag reason.
        val resolvedReason = reasonId ?: run {
            val reasons = actions.flagReasons().getOrNull().orEmpty()
            (reasons.firstOrNull { it.isFlag } ?: reasons.firstOrNull())?.id ?: 0
        }
        return actions.report(
            PostReport(
                postId = serverPostId(topicId, postId),
                reasonId = resolvedReason,
                message = message?.trim()?.takeIf { it.isNotBlank() },
                flagTopic = isOriginalPost(topicId, postId),
            ),
        )
    }

    override fun supportsPmParticipants(sourceId: String): Boolean = pm.supports(sourceId)

    override suspend fun pmParticipants(topicId: String): Result<List<PmParticipantV2>> =
        pm.participants(topicId)

    override suspend fun addPmParticipant(
        topicId: String,
        username: String,
    ): Result<Unit> = pm.addParticipant(topicId, username)

    override suspend fun removePmParticipant(
        topicId: String,
        username: String,
    ): Result<Unit> = pm.removeParticipant(topicId, username)

    override suspend fun deletePost(topicId: String, postId: String): Result<Unit> {
        delete?.let { callback -> return callback(topicId, postId) }
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("删除通道未接入"))
        val result = actions.deletePost(serverPostId(topicId, postId))
        if (result.isSuccess) bookmarkIds.remove(bookmarkKey(sourceId, topicId, postId))
        return result
    }

    override suspend fun blockAuthor(sourceId: String, authorId: String): Result<Unit> {
        block?.let { callback -> return callback(sourceId, authorId) }
        val blocks = contentBlockRepository
            ?: return Result.failure(UnsupportedOperationException("该来源未接入屏蔽作者"))
        return try {
            blocks.addUserRule(userId = authorId, userName = null)
            // The rule is persisted; the reader sees it applied on the next load.
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun markRead(
        sourceId: String,
        topicId: String,
        postIds: Set<String>,
    ): Result<Unit> {
        val last = postIds.lastOrNull() ?: return Result.success(Unit)
        // Server visit tracking is best-effort and idempotent: the page emits MarkRead
        // per visible post, so track one visit per topic and keep the local marker
        // authoritative. A failed visit is retried on the next MarkRead.
        val visitKey = "$sourceId:$topicId"
        val tracking = registry?.topicTracking(sourceId)
        if (tracking != null && visitKey !in trackedVisits) {
            try {
                if (tracking.trackVisit(topicId).isSuccess) trackedVisits += visitKey
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Retried on the next MarkRead.
            }
        }
        return try {
            topicRepository.updateTopicLastReadCommentId(sourceId, topicId, last)
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun saveDraft(topicId: String, text: String) {
        saveDraft?.let { callback -> return callback(topicId, text) }
        drafts.save(topicId, text)
    }

    override suspend fun loadDraft(topicId: String): String? = drafts.load(topicId)

    override suspend fun discardDraft(topicId: String) = drafts.discard(topicId)

    override suspend fun pickAttachment(): PostAttachment? = attachmentPicker?.pickImage()

    override fun copyText(text: String) = onCopy(text)

    override fun share(title: String, link: String) = onShare(title, link)

    override fun openEditor(postId: String) = onOpenEditor(postId)

    override fun openEmojiPicker() = onEmoji()

    /** Original-post rows use `"op-<topicId>"`; every connector wants the real post id. */
    private fun serverPostId(topicId: String, postId: String): String =
        if (isOriginalPost(topicId, postId)) topicId else postId

    private fun isOriginalPost(topicId: String, postId: String): Boolean =
        postId == topicId || postId == "op-$topicId"

    private fun sourceIdFor(topicId: String): String? =
        topicSources[topicId] ?: activeSourceId

    private fun bookmarkKey(sourceId: String, topicId: String, postId: String): String =
        if (isOriginalPost(topicId, postId)) {
            "$sourceId:topic:$topicId"
        } else {
            "$sourceId:post:$postId"
        }

    private suspend fun commentsWithoutBlockedAuthors(comments: List<Comment>): List<Comment> {
        val repository = contentBlockRepository ?: return comments
        val blocks = runCatching { repository.getBlocks() }.getOrDefault(emptyList())
        if (blocks.isEmpty()) return comments
        return comments.filterNot { comment ->
            ContentBlockMatcher.shouldBlockUser(comment.author.id, comment.author.name, blocks)
        }
    }

    @OptIn(ExperimentalTime::class)
    private fun buildPage(
        request: ThreadRequestV2,
        metadata: TopicMetadata?,
        topic: Topic?,
        comments: List<Comment>,
        capabilities: SourceCapabilities,
    ): ThreadPageDataV2 {
        val now = nowMs()
        val pageSize = (capabilities.commentPageSize ?: 20).coerceAtLeast(1)
        // The OP is rendered from the topic header, not from the reply list. Tieba's page 1
        // includes floor 1 in post_list, so filtering here also prevents a duplicate OP.
        val replies = comments.filter { it.floor != 1L }
        val ordered = if (request.reverse) replies.sortedByDescending { it.floor } else replies.sortedBy { it.floor }
        val totalCount = (metadata?.commentCount ?: topic?.commentCount ?: 0L)
            .coerceAtLeast(replies.size.toLong())
        val totalPages = ceil(totalCount.toDouble() / pageSize).toInt().coerceAtLeast(1)
        val page = request.page.coerceIn(1, totalPages)
        val slice = ordered.drop((page - 1) * pageSize).take(pageSize)
        val byId = comments.associateBy { it.id }
        val header = buildThreadHeaderV2(request, metadata, topic, comments, now, variant)

        val posts = buildList {
            if (topic != null) add(topic.toOriginalPostV2(metadata, capabilities, now, currentUserId))
            slice.forEach { comment ->
                add(comment.toReplyPostV2(topic, capabilities, now, byId, currentUserId))
            }
        }
        return ThreadPageDataV2(
            header = header,
            capabilities = capabilities,
            posts = posts,
            page = page,
            totalPages = totalPages,
            hasNext = page < totalPages,
            hasPrevious = page > 1,
            firstUnreadPostId = metadata?.lastViewedCommentId ?: topic?.lastViewedCommentId,
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
