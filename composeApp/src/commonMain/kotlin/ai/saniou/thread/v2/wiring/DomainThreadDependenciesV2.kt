package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.thread.PostBadgeToneV2
import ai.saniou.thread.v2.thread.PostIdentityBadgeV2
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.PostMediaV2
import ai.saniou.thread.v2.thread.PmParticipantV2
import ai.saniou.thread.v2.thread.PostQuoteV2
import ai.saniou.thread.v2.thread.ReplyDraftV2
import ai.saniou.thread.v2.thread.ReportReasonV2
import ai.saniou.thread.v2.thread.SetLikeV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadNestedReplyV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadPostV2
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
        val topic = try {
            topicRepository.getTopicDetail(request.sourceId, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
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
        if (metadata == null && topic == null) {
            return Result.failure(IllegalStateException("帖子不存在或加载失败"))
        }
        Result.success(
            buildPage(
                request = request,
                metadata = metadata,
                topic = topic,
                comments = commentsWithoutBlockedAuthors(comments),
                capabilities = resolveCapabilities(request.sourceId, metadata),
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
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

    override fun supportsPmParticipants(sourceId: String): Boolean =
        registry?.privateMessages(sourceId)?.supportsParticipantManagement == true

    override suspend fun pmParticipants(topicId: String): Result<List<PmParticipantV2>> {
        val connector = pmConnector(topicId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入私信参与者"))
        return connector.participants(topicId).map { participants ->
            participants.map { participant ->
                PmParticipantV2(
                    userId = participant.userId,
                    username = participant.username,
                    name = participant.name,
                )
            }
        }
    }

    override suspend fun addPmParticipant(
        topicId: String,
        username: String,
    ): Result<Unit> {
        val connector = pmConnector(topicId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入私信参与者"))
        return connector.addParticipant(topicId, username)
    }

    override suspend fun removePmParticipant(
        topicId: String,
        username: String,
    ): Result<Unit> {
        val connector = pmConnector(topicId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入私信参与者"))
        return connector.removeParticipant(topicId, username)
    }

    private fun pmConnector(topicId: String) =
        sourceIdFor(topicId)?.let { registry?.privateMessages(it) }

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
        val repository = postDraftRepository ?: return
        val sourceId = sourceIdFor(topicId) ?: return
        repository.save(
            SavedPostDraft(
                key = PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, topicId),
                draft = PostDraft(content = text),
                updatedAtEpochMillis = nowMs(),
            ),
        )
    }

    override suspend fun loadDraft(topicId: String): String? {
        val repository = postDraftRepository ?: return null
        // Runs before the thread load, so the source id is not known yet; the draft
        // index is keyed by topic id and a topic id is unique within a source.
        val match = runCatching { repository.observeAll().first() }.getOrDefault(emptyList())
            .firstOrNull { entry ->
                entry.key.targetKind == PostDraftTargetKind.TOPIC &&
                    entry.key.targetId == topicId
            }
            ?: return null
        return match.draft.content.takeIf { it.isNotBlank() }
    }

    override suspend fun discardDraft(topicId: String) {
        val repository = postDraftRepository ?: return
        val sourceId = sourceIdFor(topicId)
        if (sourceId != null) {
            repository.discard(PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, topicId))
            return
        }
        val match = runCatching { repository.observeAll().first() }.getOrDefault(emptyList())
            .firstOrNull { entry ->
                entry.key.targetKind == PostDraftTargetKind.TOPIC &&
                    entry.key.targetId == topicId
            }
        if (match != null) repository.discard(match.key)
    }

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

    private fun resolveCapabilities(
        sourceId: String,
        metadata: TopicMetadata?,
    ): SourceCapabilities {
        val fromMetadata = metadata?.capabilities
        if (fromMetadata != null && fromMetadata != SourceCapabilities.Default) return fromMetadata
        return sourceRepository.getSource(sourceId)?.capabilities ?: SourceCapabilities.Default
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
        val ordered = if (request.reverse) comments.sortedByDescending { it.floor } else comments.sortedBy { it.floor }
        val totalPages = ceil(ordered.size.toDouble() / pageSize).toInt().coerceAtLeast(1)
        val page = request.page.coerceIn(1, totalPages)
        val slice = ordered.drop((page - 1) * pageSize).take(pageSize)
        val byId = comments.associateBy { it.id }
        val header = buildHeader(request, metadata, topic, comments, now)

        val posts = buildList {
            if (topic != null) add(topic.toOriginalPost(metadata, capabilities, now))
            slice.forEach { comment ->
                add(comment.toPost(topic, capabilities, now, byId))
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

    @OptIn(ExperimentalTime::class)
    private fun buildHeader(
        request: ThreadRequestV2,
        metadata: TopicMetadata?,
        topic: Topic?,
        comments: List<Comment>,
        now: Long,
    ): ThreadHeaderV2 {
        val sourceName = topic?.sourceName ?: metadata?.sourceName ?: request.sourceId
        val createdAt = topic?.createdAt
        return ThreadHeaderV2(
            topicId = request.topicId,
            sourceId = request.sourceId,
            sourceName = sourceName,
            accent = SourceIdentityTableV2.accentFor(request.sourceId),
            channelName = topic?.channelName ?: metadata?.channelName.orEmpty(),
            title = metadata?.title ?: topic?.title.orEmpty(),
            authorName = topic?.author?.name ?: metadata?.author?.name.orEmpty(),
            replyCount = metadata?.commentCount ?: topic?.commentCount ?: comments.size.toLong(),
            lastReplyLabel = comments.maxByOrNull { it.floor }
                ?.let { relativeTimeLabelV2(now, it.createdAt.toEpochMilliseconds()) }
                ?: createdAt?.let { relativeTimeLabelV2(now, it.toEpochMilliseconds()) },
            tags = (metadata?.tags ?: topic?.tags).orEmpty().map { it.name },
            subscribed = metadata?.isCollected == true,
            variant = variant,
            link = topic?.sourceUrl ?: metadata?.sourceUrl.orEmpty(),
            privateMessage = request.privateMessage,
        )
    }

    @OptIn(ExperimentalTime::class)
    private fun Topic.toOriginalPost(
        metadata: TopicMetadata?,
        capabilities: SourceCapabilities,
        now: Long,
    ): ThreadPostV2 {
        val badges = buildList {
            add(PostIdentityBadgeV2("楼主", PostBadgeToneV2.Accent))
            tags.firstOrNull { it.name.isNotBlank() }?.let {
                add(PostIdentityBadgeV2(it.name, PostBadgeToneV2.Neutral))
            }
        }
        val poll = metadata?.poll?.let { poll ->
            ai.saniou.thread.v2.thread.ThreadPollV2(
                question = poll.title ?: "投票",
                options = poll.options.map { option ->
                    ai.saniou.thread.v2.thread.ThreadPollOptionV2(
                        id = option.id,
                        label = option.text,
                        percent = option.percent / 100f,
                        votes = option.votes,
                    )
                },
                totalVotes = poll.totalVotes,
                closed = poll.isExpired,
                multiSelect = poll.isMultiSelect,
                voted = poll.userVotedOptions.isNotEmpty(),
            )
        }
        return ThreadPostV2(
            id = "op-${id}",
            topicId = id,
            kind = PostKindV2.Original,
            floor = 1,
            authorId = author.id,
            authorName = author.name,
            identityBadges = badges,
            timeLabel = relativeTimeLabelV2(now, createdAt.toEpochMilliseconds()),
            body = content,
            images = images.mapIndexed { index, image ->
                PostMediaV2(
                    id = "$id-$index",
                    url = image.originalUrl,
                    thumbnailUrl = image.thumbnailUrl,
                    width = image.width,
                    height = image.height,
                )
            },
            poll = if (capabilities.hasPoll) poll else null,
            likeCount = agreeCount ?: 0,
            saved = isCollected == true,
            isOwn = currentUserId != null && currentUserId == author.id,
            canReport = capabilities.supportsReport,
            canEdit = currentUserId != null && currentUserId == author.id && capabilities.supportsPostActions,
            canDelete = currentUserId != null && currentUserId == author.id && capabilities.supportsPostActions,
            link = sourceUrl,
        )
    }

    private fun Comment.toPost(
        topic: Topic?,
        capabilities: SourceCapabilities,
        now: Long,
        byId: Map<String, Comment>,
    ): ThreadPostV2 {
        val badges = buildList {
            if (isPo) add(PostIdentityBadgeV2("楼主", PostBadgeToneV2.Accent))
            if (isAdmin) add(PostIdentityBadgeV2("吧务", PostBadgeToneV2.Warn))
            authorLevel?.let { add(PostIdentityBadgeV2("LV$it", PostBadgeToneV2.Neutral)) }
        }
        val quote = replyToId?.let { targetId -> byId[targetId] }?.let { target ->
            PostQuoteV2(
                postId = target.id,
                authorName = target.author.name,
                excerpt = target.content.take(160),
                refLabel = "#${target.floor}",
                floor = target.floor,
            )
        }
        val nested = subCommentsPreview.mapIndexed { index, reply ->
            ThreadNestedReplyV2(
                id = reply.id,
                authorName = reply.author.name,
                body = reply.content,
                floor = reply.floor,
                timeLabel = relativeTimeLabelV2(now, reply.createdAt.toEpochMilliseconds()),
                depth = index.coerceAtMost(1),
                refLabel = reply.replyToId?.let { byId[it]?.floor }?.let { ">>#$it" },
            )
        }
        return ThreadPostV2(
            id = id,
            topicId = topicId,
            kind = PostKindV2.Reply,
            floor = floor,
            authorId = author.id,
            authorName = author.name,
            identityBadges = badges,
            timeLabel = relativeTimeLabelV2(now, createdAt.toEpochMilliseconds()),
            body = content,
            images = images.mapIndexed { index, image ->
                PostMediaV2(
                    id = "$id-$index",
                    url = image.originalUrl,
                    thumbnailUrl = image.thumbnailUrl,
                    width = image.width,
                    height = image.height,
                )
            },
            quote = quote,
            likeCount = agreeCount ?: 0,
            nestedReplies = nested,
            nestedTotal = maxOf(subCommentCount, nested.size),
            isOwn = currentUserId != null && currentUserId == author.id,
            canReport = capabilities.supportsReport,
            canEdit = currentUserId != null && currentUserId == author.id && capabilities.supportsPostActions,
            canDelete = currentUserId != null && currentUserId == author.id && capabilities.supportsPostActions,
            link = topic?.sourceUrl?.let { "$it#floor-$floor" }.orEmpty(),
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
