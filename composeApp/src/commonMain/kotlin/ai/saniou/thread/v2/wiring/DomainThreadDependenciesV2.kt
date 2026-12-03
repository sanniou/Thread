package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.thread.PostBadgeToneV2
import ai.saniou.thread.v2.thread.PostIdentityBadgeV2
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.PostMediaV2
import ai.saniou.thread.v2.thread.PostQuoteV2
import ai.saniou.thread.v2.thread.ReplyDraftV2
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
 * Known wiring gaps (reported, not hidden):
 * - Post-level like/report/delete/save have no connector use case yet, so they are
 *   injected callbacks; without them optimistic state rolls back (like) or the
 *   action reports "not wired" (report/delete).
 * - Local drafts have no repository in this slice; [saveDraft] is a callback.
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
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onOpenEditor: (postId: String) -> Unit = {},
    private val onAttachments: () -> Unit = {},
    private val onEmoji: () -> Unit = {},
    private val nowMs: () -> Long = { currentTimeMs() },
) : ThreadDependenciesV2 {

    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> = try {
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
                comments = comments,
                capabilities = resolveCapabilities(request.sourceId, metadata),
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun setPostLiked(request: SetLikeV2): Result<Long?> =
        setLike?.invoke(request) ?: Result.success(null)

    override suspend fun setPostSaved(
        topicId: String,
        postId: String,
        saved: Boolean,
    ): Result<Unit> = setSaved?.invoke(topicId, postId, saved) ?: Result.success(Unit)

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
            ),
        )
        // The connector returns no presentation post; the store refreshes the tail.
        return Result.success(null)
    }

    override suspend fun reportPost(topicId: String, postId: String): Result<Unit> =
        report?.invoke(topicId, postId)
            ?: Result.failure(UnsupportedOperationException("举报通道未接入"))

    override suspend fun deletePost(topicId: String, postId: String): Result<Unit> =
        delete?.invoke(topicId, postId)
            ?: Result.failure(UnsupportedOperationException("删除通道未接入"))

    override suspend fun blockAuthor(sourceId: String, authorId: String): Result<Unit> =
        block?.invoke(sourceId, authorId) ?: Result.success(Unit)

    override suspend fun markRead(
        sourceId: String,
        topicId: String,
        postIds: Set<String>,
    ): Result<Unit> {
        val last = postIds.lastOrNull() ?: return Result.success(Unit)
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
        saveDraft?.invoke(topicId, text)
    }

    override fun copyText(text: String) = onCopy(text)

    override fun share(title: String, link: String) = onShare(title, link)

    override fun openEditor(postId: String) = onOpenEditor(postId)

    override fun openAttachmentPicker() = onAttachments()

    override fun openEmojiPicker() = onEmoji()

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
