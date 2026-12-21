package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostBoost
import ai.saniou.thread.domain.model.forum.BoostMutation
import ai.saniou.thread.domain.model.forum.PostExtras
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.paging.SubCommentCursor
import ai.saniou.thread.feature.thread.NestedRepliesPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.feature.thread.PmParticipant
import ai.saniou.thread.feature.thread.ReplyDraft
import ai.saniou.thread.feature.thread.ReportOutcome
import ai.saniou.thread.feature.thread.ReportReason
import ai.saniou.thread.feature.thread.SetLike
import ai.saniou.thread.feature.thread.ThreadBoost
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadNestedDependencies
import ai.saniou.thread.feature.thread.ThreadLiveEvent
import ai.saniou.thread.feature.thread.ThreadLiveKind
import ai.saniou.thread.feature.thread.ThreadLivePoll
import ai.saniou.thread.feature.thread.ThreadPageData
import ai.saniou.thread.feature.thread.ThreadPresence
import ai.saniou.thread.feature.thread.ThreadRevisionField
import ai.saniou.thread.feature.thread.ThreadRevision
import ai.saniou.thread.feature.thread.ThreadSummary
import ai.saniou.thread.feature.thread.ThreadTypingUser
import ai.saniou.thread.feature.thread.ThreadPoll
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadQaComment
import ai.saniou.thread.feature.thread.ThreadQaVoter
import ai.saniou.thread.feature.thread.ThreadQaVoters
import ai.saniou.thread.feature.thread.ThreadReactionUpdate
import ai.saniou.thread.feature.thread.ThreadReactionUser
import ai.saniou.thread.feature.thread.ThreadReactionUsersGroup
import ai.saniou.thread.feature.thread.ThreadReaction
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadSuggestedTopic
import ai.saniou.thread.feature.thread.ThreadTopicVote
import ai.saniou.thread.feature.thread.ThreadVariant
import ai.saniou.thread.feature.thread.ThreadVotedUser
import ai.saniou.thread.feature.thread.ThreadWatchLevel
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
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
class DomainThreadDependencies(
    private val topicRepository: TopicRepository,
    private val sourceRepository: SourceRepository,
    private val postRepository: PostRepository? = null,
    /**
     * Local 发言 store. Tieba/NMB have no server "my replies" tab, so the reader
     * records the reply it just sent; the History 发言 filter reads it back.
     */
    private val historyRepository: ai.saniou.thread.domain.repository.HistoryRepository? = null,
    private val variant: ThreadVariant = ThreadVariant.Discussion,
    /**
     * Fallback reader id used when [currentUserIdFor] is absent (tests, previews).
     *
     * Production passes [currentUserIdFor] instead: one account can be signed in on several
     * sources with different ids, so a single constructor value cannot describe the reader.
     */
    private val currentUserId: String? = null,
    /**
     * Resolves the signed-in reader's id **for the source being read**.
     *
     * `isOwn`/`canEdit`/`canDelete`/`canDelete` all hang off this, and a wrong id silently
     * disables every own-post action instead of failing loudly, so the value is resolved per
     * load rather than captured once at construction.
     */
    private val currentUserIdFor: (suspend (sourceId: String) -> String?)? = null,
    private val setLike: (suspend (SetLike) -> Result<Long?>)? = null,
    private val setSaved: (suspend (topicId: String, postId: String, saved: Boolean) -> Result<Unit>)? = null,
    private val report: (suspend (topicId: String, postId: String) -> Result<Unit>)? = null,
    private val delete: (suspend (topicId: String, postId: String) -> Result<Unit>)? = null,
    private val block: (suspend (sourceId: String, authorId: String) -> Result<Unit>)? = null,
    private val saveDraft: (suspend (topicId: String, text: String) -> Unit)? = null,
    private val postDraftRepository: PostDraftRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    /** Pre-upload image compressor; null uploads the picked bytes unchanged. */
    private val imageCompressor: ai.saniou.thread.feature.media.ImageCompressor? = null,
    /** Local composer phrase file; desktop persists, mobile honestly keeps a session copy. */
    private val phraseStore: ai.saniou.thread.feature.compose.FileComposerPhraseStore =
        ai.saniou.thread.feature.compose.FileComposerPhraseStore(),
    private val onCopy: (String) -> Unit = {},
    /** Platform share sheet; null keeps [share] an honest failure instead of a no-op. */
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    /** True when the host passed a clipboard fallback as [onShare]. */
    private val shareUsesClipboard: Boolean = false,
    private val onOpenExternal: (String) -> Unit = {},
    private val nowMs: () -> Long = { currentTimeMs() },
    private val registry: ConnectorRegistry? = null,
    /** NMB's `GET /Home/Forum/ref` endpoint; null on graphs without it. */
    private val referenceRepository: ai.saniou.thread.domain.repository.ReferenceRepository? = null,
    private val bookmarkRepository: BookmarkRepository? = null,
    /**
     * Shared 收藏 writer. The feed and the reader must use the same instance: a server
     * bookmark id is remembered per writer, so unsaving in the reader a topic saved from
     * the feed would otherwise fail with "no bookmark id".
     */
    bookmarkWriter: PostBookmarkWriter? = null,
    private val contentBlockRepository: ContentBlockRepository? = null,
    /** 树形视图与话题内搜索的插件端口；接线在 [DomainThreadNestedDependencies]。 */
    private val nestedDependencies: ThreadNestedDependencies? = null,
    /** NMB cloud subscription set (`feed`); null on graphs without the binding. */
    private val subscriptionRepository: ai.saniou.thread.domain.repository.SubscriptionRepository? = null,
    /** 稍后读 shelf store; null keeps the writer honest instead of faking a save. */
    private val readLaterRepository: ReadLaterRepository? = null,
) : ThreadDependencies {

    /**
     * The single block-rule reader for this adapter.
     *
     * Every row this adapter emits (floors and 楼中楼) is tested through it, and the rule list is
     * read once per page load instead of once per row. The same matcher decides feed/search/
     * social rows in their own adapters, so a rule means the same thing everywhere.
     */
    private val blockFilter = DomainContentBlockFilter(contentBlockRepository)

    override val nested: ThreadNestedDependencies = nestedDependencies
        ?: DomainThreadNestedDependencies(
            registry = registry,
            sourceIdFor = ::sourceIdFor,
            profileFor = { sourceId, surface ->
                sourceRepository.getSource(sourceId)?.pagingProfile(surface)
            },
            nowMs = nowMs,
        )

    /** Source of the most recently loaded thread; actions carry no source id. */
    private var activeSourceId: String? = null
    private val topicSources = mutableMapOf<String, String>()

    private val bookmarkWriter = bookmarkWriter
        ?: PostBookmarkWriter(
            bookmarkRepository = bookmarkRepository,
            registry = registry,
            nowMs = nowMs,
        )

    /** Topics whose server visit was already tracked, so paging does not re-POST it. */
    private val trackedVisits = mutableSetOf<String>()

    /**
     * 员工身份按来源缓存：一条会话探测就够，分页/窗口重读不应重复打 `/session/current`。
     *
     * 只认本地连接器给出的 true；没有 TagConnector 或探测失败时保持 false。
     */
    private val staffBySource = mutableMapOf<String, Boolean>()

    private suspend fun canWhisperOn(sourceId: String): Boolean = staffBySource[sourceId]
        ?: (registry?.tag(sourceId)?.isCurrentUserStaff()?.getOrNull() == true)
            .also { resolved -> staffBySource[sourceId] = resolved }

    /**
     * Header of the last full topic window per topic.
     *
     * `/t/{id}/posts.json` (earlier/later/floor windows) has no topic payload, and replacing the
     * loaded header with a placeholder is exactly what the reader must not do, so the header
     * from the topic-level window is reused until the next refresh replaces it.
     */
    private val threadHeaders = mutableMapOf<String, ThreadHeader>()

    /** Reaction palette advertised by the last topic window (`valid_reactions`). */
    private val reactionPalettes = mutableMapOf<String, List<String>>()

    /**
     * Post id -> floor of the last loaded thread window.
     *
     * Discourse threads a reply by floor (`reply_to_post_number`), but the composer only knows the
     * post id it was opened on, so the floor is resolved here instead of being guessed.
     */
    private val postFloors = mutableMapOf<String, Map<String, Long>>()

    /**
     * The reader's PO/倒序 mode at the last load of each topic.
     *
     * `markRead` writes the resume position together with these two flags, and the page's
     * MarkRead event does not carry them; keeping them per topic here is what makes a resumed
     * history row reopen in the mode it was left in.
     */
    private val readModes = mutableMapOf<String, Pair<Boolean, Boolean>>()

    /** PM participant management; unsupported for sources without the capability. */
    private val pm = ThreadPmPort(
        registry = registry,
        sourceIdFor = ::sourceIdFor,
    )

    /** Topic-scoped reply drafts; the source id is unknown until the thread loads. */
    private val drafts = ThreadDraftPort(
        repository = postDraftRepository,
        nowMs = nowMs,
        sourceIdFor = ::sourceIdFor,
    )

    override suspend fun loadThread(request: ThreadRequest): Result<ThreadPageData> = try {
        activeSourceId = request.sourceId
        topicSources[request.topicId] = request.sourceId
        // The reader's own PO/倒序 mode at this visit; the history row's resume position is
        // written with the same two flags so reopening lands in the mode it was left in.
        readModes[request.topicId] = request.poOnly to request.reverse
        val readerId = readerIdFor(request.sourceId)
        // Metadata and detail are independent: a detail failure must not hide replies.
        val metadata = try {
            topicRepository.getTopicMetadata(request.sourceId, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val capabilities = resolveThreadCapabilities(
            sourceId = request.sourceId,
            metadata = metadata,
            sourceRepository = sourceRepository,
        )
        // A real post window beats the in-memory slice whenever the source exposes one. The
        // page-slice path below stays for connectors without `TopicStreamConnector` (Tieba/NMB).
        val stream = registry?.topicStream(request.sourceId)
            ?.takeIf { capabilities.supportsTopicWindow }
        if (stream != null) {
            return loadWindow(stream, request, metadata, capabilities, readerId)
        }
        val source = sourceRepository.getSource(request.sourceId)
            ?: return Result.failure(IllegalStateException("未知来源：${request.sourceId}"))
        val jump = request.jump
        if (jump != null) {
            return loadJump(source, request, metadata, capabilities, readerId)
        }
        val profile = source.pagingProfile(PagingSurfaces.COMMENTS)
            ?: return Result.failure(
                UnsupportedOperationException("来源 ${source.name} 未接入令牌分页"),
            )
        val pageRequest = PageRequest(
            anchor = request.token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = pagingQueryFingerprint(
                "thread" to request.topicId,
                "po" to request.poOnly,
                "reverse" to request.reverse,
            ),
        )
        val tokenPage = topicRepository.getTopicCommentsPage(
            sourceId = request.sourceId,
            topicId = request.topicId,
            isPoOnly = request.poOnly,
            isReverse = request.reverse,
            request = pageRequest,
        ).getOrThrow()
        val topic = try {
            topicRepository.getTopicDetail(request.sourceId, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        if (metadata == null && topic == null && tokenPage.items.isEmpty()) {
            return Result.failure(IllegalStateException("帖子不存在或加载失败"))
        }
        recordVisit(request.sourceId, topic)
        Result.success(
            buildTokenPage(
                request = request,
                metadata = metadata,
                topic = topic,
                page = tokenPage,
                capabilities = capabilities,
                jumpCapability = profile.jump,
                readerId = readerId,
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    /**
     * Resolves a jump through the adapter and turns the landing page into a replace,
     * never an append. `focusPostId` is the row the server actually returned, so a
     * NEAREST_PAGE landing that does not contain the requested floor stays honest.
     */
    private suspend fun loadJump(
        source: Source,
        request: ThreadRequest,
        metadata: TopicMetadata?,
        capabilities: SourceCapabilities,
        readerId: String?,
    ): Result<ThreadPageData> {
        val jump = request.jump ?: return Result.failure(IllegalStateException("Missing jump"))
        val page = source.jump(
            threadId = request.topicId,
            request = jump,
            isPoOnly = request.poOnly,
        ).getOrThrow()
        val topic = try {
            topicRepository.getTopicDetail(source.id, request.topicId).first()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val focusId = page.items.firstOrNull { comment ->
            when (jump.target) {
                JumpTarget.POST_NUMBER -> comment.floor == jump.value
                JumpTarget.POST_ID -> comment.id == jump.postId
                JumpTarget.PAGE -> true
            }
        }?.id?.takeIf { jump.target != JumpTarget.PAGE }
        val data = buildTokenPage(
            request = request,
            metadata = metadata,
            topic = topic,
            page = page,
            capabilities = capabilities,
            jumpCapability = source.pagingProfile(PagingSurfaces.TOPIC)?.jump,
            readerId = readerId,
        )
        recordVisit(source.id, topic)
        return Result.success(data.copy(focusPostId = focusId))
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
        request: ThreadRequest,
        metadata: TopicMetadata?,
        capabilities: SourceCapabilities,
        readerId: String?,
    ): Result<ThreadPageData> {
        val topicId = request.topicId
        val targetPostNumber = request.jump
            ?.takeIf { it.target == JumpTarget.POST_NUMBER }
            ?.value
            ?.toInt()
            ?: request.postNumber
        // A view filter (`summary` / `username_filters` / `filter_top_level_replies`) is a
        // property of the topic window: `/t/{id}.json` and `/t/{id}/{n}.json` accept it,
        // `/t/{id}/posts.json` (getPostWindow) does not. So a filtered read always goes
        // through the topic window, carrying the target floor when the reader jumped.
        val filteredView = request.filter != null ||
            request.usernameFilters != null ||
            request.filterTopLevelReplies
        val window = if (!filteredView && request.postIds.isNotEmpty()) {
            stream.getPostWindow(
                topicId = topicId,
                postIds = request.postIds,
                postNumber = targetPostNumber,
                ascending = true,
                // 相关话题 come with the topic window; the page renders them as a footer
                // section and opens each through the normal thread route.
                includeSuggested = true,
            )
        } else {
            stream.getTopicWindow(
                TopicWindowRequest(
                    topicId = topicId,
                    postNumber = targetPostNumber,
                    trackVisit = true,
                    // `filter` also carries the Q&A 排序 switch (`activity` = 最新); every
                    // other source leaves it null and reads the server's default order.
                    filter = request.filter,
                    usernameFilters = request.usernameFilters,
                    filterTopLevelReplies = request.filterTopLevelReplies,
                ),
            )
        }.getOrThrow()

        val now = nowMs()
        recordVisit(request.sourceId, window.topic)
        val header = window.topic?.let { topic ->
            buildThreadHeader(
                request = request,
                metadata = metadata,
                topic = topic,
                comments = window.posts,
                now = now,
                variant = variant,
                assignment = window.assignment,
                watchLevel = window.notificationLevel?.let { level ->
                    ThreadWatchLevel.entries.firstOrNull { it.wire == level.apiValue }
                },
                capabilities = capabilities,
            )
        } ?: threadHeaders[topicId]
        reactionPalettes[topicId] = window.validReactions
        header?.let { threadHeaders[topicId] = it }

        postFloors[topicId] = window.posts.mapNotNull { post ->
            post.floor?.let { floor -> post.id to floor }
        }.toMap()
        val blockedReasons = blockedComments(window.posts, request)
        // Blocked replies stay in the stream as placeholders: a floor that vanishes would read
        // as a missing floor. The OP is never hidden — the reader opened this thread for it.
        val visible = window.posts.filter { it.floor != 1L }
        val byId = visible.associateBy { it.id }
        val posts = buildList {
            val original = window.posts.firstOrNull { it.floor == 1L }
            val originalPost = window.topic?.toOriginalPost(
                metadata = metadata,
                capabilities = capabilities,
                now = now,
                currentUserId = readerId,
                originalPostId = original?.id,
                extras = original?.extras ?: PostExtras(),
                boosts = original?.boosts.orEmpty(),
                canBoost = original?.canBoost == true,
                // The question is not an answer (`PostVoting::TopicExtension#answers` excludes
                // post #1), so the OP keeps no vote row of its own.
            )
            if (originalPost != null) add(originalPost)
            visible.forEach { comment ->
                add(
                    comment.toReplyPost(
                        topic = window.topic,
                        capabilities = capabilities,
                        now = now,
                        byId = byId,
                        currentUserId = readerId,
                        blockedReason = blockedReasons[comment.id],
                        nestedBlockedReasons = nestedBlockedReasons(comment, request),
                    ),
                )
            }
        }
        val resolvedHeader = header ?: buildThreadHeader(
            request = request,
            metadata = metadata,
            topic = null,
            comments = window.posts,
            now = now,
            variant = variant,
            capabilities = capabilities,
        )
        if (header == null) threadHeaders[topicId] = resolvedHeader

        return Result.success(
            ThreadPageData(
                header = resolvedHeader,
                capabilities = capabilities,
                posts = posts,
                hasNext = false,
                hasPrevious = false,
                firstUnreadPostId = metadata?.lastViewedCommentId ?: window.topic?.lastViewedCommentId,
                stream = window.stream,
                highestPostNumber = window.highestPostNumber.toLong(),
                availableReactions = window.validReactions.ifEmpty {
                    reactionPalettes[topicId].orEmpty()
                },
                serverWindows = true,
                jumpCapability = registry?.let {
                    sourceRepository.getSource(request.sourceId)
                        ?.pagingProfile(PagingSurfaces.TOPIC)
                        ?.jump
                },
                focusPostId = targetPostNumber?.let { floor ->
                    posts.firstOrNull { it.floor == floor.toLong() }?.id
                },
                // Only a topic-level window carries `is_post_voting`; a posts window cannot,
                // and the reducer then keeps whatever the previous window reported.
                suggestedTopics = window.suggestedTopics.map { topic ->
                    ThreadSuggestedTopic(
                        topicId = topic.id,
                        title = topic.title.orEmpty(),
                        replyCount = topic.commentCount,
                        channelName = topic.channelName,
                    )
                },
                isQa = window.topic?.voting?.isQa == true,
                blockedCount = blockedReasons.size,
                canWhisper = canWhisperOn(request.sourceId),
            ),
        )
    }

    override suspend fun setPostLiked(request: SetLike): Result<Long?> {
        setLike?.let { callback -> return callback(request) }
        val sourceId = sourceIdFor(request.topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入点赞"))
        val postId = serverPostId(request.topicId, request.postId)
        val result = if (request.liked) {
            actions.like(request.topicId, postId)
        } else {
            actions.unlike(request.topicId, postId)
        }
        // The page keeps its optimistic count; no connector returns an authoritative one.
        return result.map { null }
    }

    /**
     * 楼中楼 点赞: the connector's own sub-post entry point.
     *
     * A source that never overrode `likeNested` returns its honest failure, which the page
     * reports and reverses; the parent floor is never agreed by mistake.
     */
    override suspend fun setNestedReplyLiked(
        topicId: String,
        replyId: String,
        liked: Boolean,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入楼中楼点赞"))
        val postId = serverPostId(topicId, replyId)
        return if (liked) actions.likeNested(topicId, postId) else actions.unlikeNested(topicId, postId)
    }

    override suspend fun setPostSaved(
        topicId: String,
        postId: String,
        saved: Boolean,
    ): Result<Unit> {
        setSaved?.let { callback -> return callback(topicId, postId, saved) }
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        return bookmarkWriter.setSaved(
            sourceId = sourceId,
            topicId = topicId,
            postId = postId,
            saved = saved,
            floor = floorOf(topicId, postId),
        )
    }

    override val supportsSubscription: Boolean
        get() = subscriptionRepository != null && activeSourceId == "nmb"

    override suspend fun isSubscribed(topicId: String): Boolean {
        val repository = subscriptionRepository ?: return false
        if (sourceIdFor(topicId) != "nmb") return false
        val key = repository.getActiveSubscriptionKey()?.takeIf(String::isNotBlank)
            ?: return false
        return runCatching { repository.isSubscribed(key, topicId).first() }.getOrDefault(false)
    }

    override suspend fun saveReadLater(
        sourceId: String,
        topicId: String,
        title: String,
        excerpt: String?,
        url: String?,
    ): Result<Unit> {
        val repository = readLaterRepository
            ?: return Result.failure(UnsupportedOperationException("当前宿主未接入稍后读"))
        if (sourceId.isBlank() || topicId.isBlank() || title.isBlank()) {
            return Result.failure(IllegalArgumentException("稍后读目标缺少来源、ID 或标题"))
        }
        return repository.add(
            ReadLaterItem(
                id = ReadLaterItem.idOf(sourceId, "Topic", topicId),
                sourceId = sourceId,
                sourceType = "Topic",
                targetId = topicId,
                title = title,
                excerpt = excerpt?.takeIf { it.isNotBlank() },
                url = url?.takeIf { it.isNotBlank() },
                createdAt = kotlin.time.Instant.fromEpochMilliseconds(nowMs()),
            ),
        ).map { }
    }

    override suspend fun toggleSubscription(
        topicId: String,
        subscribed: Boolean,
    ): Result<Unit> {
        val repository = subscriptionRepository
            ?: return Result.failure(UnsupportedOperationException("该来源未接入云端订阅"))
        if (sourceIdFor(topicId) != "nmb") {
            return Result.failure(UnsupportedOperationException("只有 NMB 有云端订阅"))
        }
        val key = repository.getActiveSubscriptionKey()?.takeIf(String::isNotBlank)
            ?: return Result.failure(IllegalStateException("尚未设置订阅 ID"))
        return repository.toggleSubscription(
            subscriptionKey = key,
            subscriptionId = topicId,
            isSubscribed = !subscribed,
        ).map { }
    }

    override suspend fun votePoll(
        topicId: String,
        postId: String,
        pollName: String,
        optionIds: List<String>,
    ): Result<ThreadPoll> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val polls = registry?.pollVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入投票"))
        return polls.vote(topicId, serverPostId(topicId, postId), pollName, optionIds)
            .map { it.toThreadPoll() }
    }

    override suspend fun setReaction(
        topicId: String,
        postId: String,
        reaction: String,
    ): Result<ThreadReactionUpdate> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val reactions = registry?.postReactions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入表情回应"))
        return reactions.toggleReaction(topicId, serverPostId(topicId, postId), reaction).map { state ->
            ThreadReactionUpdate(
                reactions = state.reactions.map { ThreadReaction(it.id, it.count) },
                mine = state.currentReaction,
            )
        }
    }

    /**
     * Readers per reaction (`GET /discourse-reactions/posts/{postId}/reactions-users.json`).
     *
     * The plugin's group `count` is the real total; the users array is a page. Both travel to
     * the UI, which prints the count and never claims the rows are everybody.
     */
    override suspend fun reactionUsers(
        topicId: String,
        postId: String,
    ): Result<List<ThreadReactionUsersGroup>> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val reactions = registry?.postReactions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入回应人列表"))
        return reactions.reactionUsers(topicId, serverPostId(topicId, postId)).map { groups ->
            groups.map { group ->
                ThreadReactionUsersGroup(
                    id = group.id,
                    count = group.count,
                    users = group.users.map { user ->
                        ThreadReactionUser(
                            username = user.username,
                            name = user.name,
                            avatarUrl = user.avatarUrl,
                        )
                    },
                )
            }
        }
    }

    /** Tieba 踩 (`opAgree agree_type=5`); the connector has no un-dislike route. */
    override suspend fun setPostDownvoted(
        topicId: String,
        postId: String,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val reactions = registry?.reactions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入点踩"))
        return reactions.downvote(topicId, serverPostId(topicId, postId))
    }

    /**
     * Topic upvote (`discourse-topic-voting`).
     *
     * The plugin's response carries `vote_count`, so the settled state is the server's own
     * aggregate instead of an optimistic number.
     */
    override suspend fun setTopicVoted(topicId: String, voted: Boolean): Result<ThreadTopicVote> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.topicVote(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入话题投票"))
        val result = if (voted) connector.vote(topicId) else connector.unvote(topicId)
        return result.map { state ->
            ThreadTopicVote(
                voteCount = state.voteCount,
                canVote = state.canVote,
                voted = state.voted,
            )
        }
    }

    override suspend fun topicVoters(topicId: String): Result<List<ThreadVotedUser>> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.topicVote(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入话题投票人列表"))
        return connector.voters(topicId).map { voters ->
            voters.map { voter ->
                ThreadVotedUser(
                    id = voter.id,
                    username = voter.username,
                    name = voter.name,
                    avatarUrl = voter.avatarUrl,
                )
            }
        }
    }

    override suspend fun qaVoters(
        topicId: String,
        postId: String,
    ): Result<ThreadQaVoters> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.postVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入问答投票人列表"))
        return connector.voters(serverPostId(topicId, postId)).map { page ->
            ThreadQaVoters(
                voters = page.voters.map { voter ->
                    ThreadQaVoter(
                        id = voter.id,
                        username = voter.username,
                        name = voter.name,
                        avatarUrl = voter.avatarUrl,
                        direction = voter.direction,
                    )
                },
                total = page.total.toLong(),
            )
        }
    }

    override suspend fun qaComments(
        topicId: String,
        postId: String,
        lastCommentId: Long,
    ): Result<List<ThreadQaComment>> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.postVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入问答评论"))
        return connector.comments(serverPostId(topicId, postId), lastCommentId).map { comments ->
            comments.map { it.toThreadQaComment() }
        }
    }

    override suspend fun createQaComment(
        topicId: String,
        postId: String,
        raw: String,
    ): Result<ThreadQaComment> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.postVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入问答评论"))
        return connector.createComment(serverPostId(topicId, postId), raw)
            .map { it.toThreadQaComment() }
    }

    override suspend fun setQaCommentVoted(
        topicId: String,
        postId: String,
        commentId: Long,
        vote: Boolean,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.postVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入问答评论点赞"))
        return connector.voteComment(commentId, vote)
    }

    private fun ai.saniou.thread.domain.source.PostVotingComment.toThreadQaComment() =
        ThreadQaComment(
            id = id,
            username = username,
            name = name,
            avatarUrl = avatarUrl,
            body = raw.ifBlank { cooked },
            timeLabel = createdAt
                ?.let { runCatching { Instant.parse(it) }.getOrNull() }
                ?.let { relativeTimeLabel(nowMs(), it.toEpochMilliseconds()) }
                .orEmpty(),
            voteCount = voteCount,
            userVoted = userVoted,
        )

    override suspend fun claimTopic(topicId: String): Result<String?> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.assign(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入指派"))
        return connector.claimTopic(topicId).map { null }
    }

    override suspend fun releaseTopic(topicId: String): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.assign(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入指派"))
        return connector.unassignTopic(topicId)
    }

    override suspend fun setPolicy(
        topicId: String,
        postId: String,
        accepted: Boolean,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.policy(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入约定"))
        val serverPostId = serverPostId(topicId, postId)
        return if (accepted) connector.accept(serverPostId) else connector.revoke(serverPostId)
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

    override suspend fun updateBookmarkFloor(
        bookmarkId: String,
        topicId: String,
        sourceId: String,
        floor: Long,
        postId: String?,
    ): Result<Unit> {
        val repository = bookmarkRepository
            ?: return Result.failure(UnsupportedOperationException("该来源未接入收藏"))
        return repository.updateBookmarkTarget(
            id = bookmarkId,
            topicId = topicId,
            postId = postId.orEmpty(),
            floor = floor,
        )
    }

    override suspend fun sendReply(draft: ReplyDraft): Result<ThreadPost?> {
        val repository = postRepository ?: return Result.failure(
            UnsupportedOperationException("该来源未接入回复发送"),
        )
        val source = sourceRepository.getSource(draft.sourceId)
        val result = repository.createReply(
            sourceId = draft.sourceId,
            topicId = draft.topicId,
            draft = PostDraft(
                content = draft.text,
                name = draft.authorName.trim().takeIf {
                    it.isNotBlank() && source?.capabilities?.supportsAnonymousAuthor == true
                },
                water = draft.water && source?.capabilities?.supportsWatermark == true,
                original = draft.original && source?.capabilities?.supportsOriginalImage == true,
                // The server owns whisper permission; the client only forwards the reader's
                // choice, and no connector other than Discourse maps this flag.
                whisper = draft.whisper,
                quotePostId = draft.quotePostId?.let { serverPostId(draft.topicId, it) },
                quotePostFloor = floorOf(draft.topicId, draft.quotePostId),
                subPostId = draft.replyToPostId,
                attachments = draft.attachments,
                // Same capability gate as the new-topic composer: a reply poll only exists
                // where the connector can render one.
                poll = draft.poll?.takeIf {
                    source?.capabilities?.supportsPollCreation == true
                },
            ),
        )
        // Record the reply locally for the History 发言 filter. The id is stable per
        // (source, topic, post) so a retry replaces the row instead of duplicating it;
        // a connector that returns no post id falls back to the send time.
        val sentAt = kotlin.time.Clock.System.now()
        runCatching {
            historyRepository?.recordMyReply(
                ai.saniou.thread.domain.model.history.HistoryReply(
                    replyId = listOf(
                        draft.sourceId,
                        draft.topicId,
                        result.postId ?: sentAt.toEpochMilliseconds().toString(),
                    ).joinToString(":"),
                    sourceId = draft.sourceId,
                    topicId = draft.topicId,
                    topicTitle = "",
                    postId = result.postId,
                    floor = null,
                    excerpt = draft.text.take(160),
                    accessTime = sentAt,
                ),
            )
        }
        // The connector returns no presentation post; the store refreshes the tail.
        return Result.success(null)
    }

    override suspend fun reportPost(topicId: String, postId: String): Result<ReportOutcome> =
        submitReport(topicId, postId, reasonId = null, message = null, useCallback = true)

    override suspend fun reportReasons(topicId: String): Result<List<ReportReason>> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        // A source that reports through an official page has no server reason list; an
        // empty list (not a failure) keeps the picker usable for that path.
        val actions = registry?.postActions(sourceId) ?: return Result.success(emptyList())
        return actions.flagReasons().map { reasons ->
            reasons.filter { it.isFlag }.map { reason ->
                ReportReason(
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
    ): Result<ReportOutcome> = submitReport(topicId, postId, reasonId, message, useCallback = false)

    private suspend fun submitReport(
        topicId: String,
        postId: String,
        reasonId: Int?,
        message: String?,
        useCallback: Boolean,
    ): Result<ReportOutcome> {
        if (useCallback) {
            report?.let { callback ->
                return callback(topicId, postId).map { ReportOutcome.Submitted }
            }
        }
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val serverId = serverPostId(topicId, postId)
        // Sources that delegate to an official page (Tieba `checkjubao`) only validate the
        // target and return the URL: claiming success there would be a lie.
        registry?.report(sourceId)?.let { reporter ->
            return reporter.prepareReport(
                ReportTarget(
                    topicId = topicId,
                    postId = serverId,
                    reasonId = reasonId?.toString().orEmpty(),
                ),
            ).map { handle ->
                val url = handle.url?.takeIf(String::isNotBlank)
                if (url != null) ReportOutcome.OpenExternal(url) else ReportOutcome.Submitted
            }
        }
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("举报通道未接入"))
        // Without a picker (2-arg entry point) use the server's first flag reason.
        val resolvedReason = reasonId ?: run {
            val reasons = actions.flagReasons().getOrNull().orEmpty()
            (reasons.firstOrNull { it.isFlag } ?: reasons.firstOrNull())?.id ?: 0
        }
        return actions.report(
            PostReport(
                postId = serverId,
                reasonId = resolvedReason,
                message = message?.trim()?.takeIf { it.isNotBlank() },
                flagTopic = isOriginalPost(topicId, postId),
            ),
        ).map { ReportOutcome.Submitted }
    }

    /**
     * Q&A post voting (`discourse-post-voting`).
     *
     * The connector answers with the post's real aggregate (it re-reads `GET /posts/{id}.json`
     * after the mutation, because the plugin only acknowledges `{success:"OK"}`). A failure —
     * including the 403 the plugin sends outside its undo window — carries the server's own text,
     * which the reader shows verbatim.
     */
    override suspend fun setPostVoted(
        topicId: String,
        postId: String,
        direction: Int?,
    ): Result<PostVoting> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.postVoting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入帖子投票"))
        val serverId = serverPostId(topicId, postId)
        return when (direction) {
            null -> connector.removeVote(serverId)
            1 -> connector.vote(serverId, "up")
            -1 -> connector.vote(serverId, "down")
            else -> Result.failure(IllegalArgumentException("投票方向只能是 1 或 -1，收到 $direction"))
        }
    }

    /**
     * The boost connector for this topic, or the honest "not wired" failure.
     *
     * `createBoost` returns `null` for the bare `{success:"OK"}` acknowledgement, which is a
     * real server answer and not a missing row: the page then says the boost will appear after
     * a refresh instead of printing a boost the server never sent.
     */
    override suspend fun createBoost(
        topicId: String,
        postId: String,
        raw: String,
    ): Result<ThreadBoost?> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.boosts(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入 Boost"))
        return connector.createBoost(serverPostId(topicId, postId), raw).map { mutation ->
            when (mutation) {
                is BoostMutation.Confirmed -> mutation.boost.toThreadBoost()
                BoostMutation.Accepted -> null
            }
        }
    }

    override suspend fun deleteBoost(
        topicId: String,
        postId: String,
        boostId: String,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.boosts(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入 Boost"))
        return connector.deleteBoost(boostId)
    }

    /**
     * Flag one boost, then re-read it so the row shows the server's own `user_flag_status`.
     *
     * The re-read is best-effort: when it fails the caller marks the row with [flagTypeId],
     * which is the only fact the flag call itself confirmed.
     */
    override suspend fun flagBoost(
        topicId: String,
        postId: String,
        boostId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<ThreadBoost?> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.boosts(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入 Boost"))
        return connector.flagBoost(boostId, flagTypeId, message).map {
            connector.getBoost(boostId).getOrNull()?.toThreadBoost()
        }
    }

    override fun supportsPmParticipants(sourceId: String): Boolean = pm.supports(sourceId)
    override suspend fun pmParticipants(topicId: String): Result<List<PmParticipant>> =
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
        val original = isOriginalPost(topicId, postId)
        // The delete endpoints need `fid`/`word`. The cached metadata row carries the id;
        // its `channelName` can be blank (the DB topic row has no name column), so the
        // header of the loaded thread is the fallback for the forum name.
        val metadata = runCatching {
            topicRepository.getTopicMetadata(sourceId, topicId).first()
        }.getOrNull()
        val header = threadHeaders[topicId]
        val channelId = metadata?.channelId?.takeIf(String::isNotBlank) ?: header?.channelId
        val channelName = header?.channelName?.takeIf(String::isNotBlank)
            ?: metadata?.channelName?.takeIf(String::isNotBlank)
        if (channelId.isNullOrBlank() || channelName.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("尚未缓存帖子所在版块，无法删除"),
            )
        }
        val result = actions.deleteOwnPost(
            topicId = topicId,
            postId = serverPostId(topicId, postId),
            isOriginalPost = original,
            channelId = channelId,
            channelName = channelName,
        )
        if (result.isSuccess) bookmarkWriter.forget(sourceId, topicId, postId)
        return result
    }

    override suspend fun recoverPost(topicId: String, postId: String): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("恢复通道未接入"))
        return actions.recoverPost(serverPostId(topicId, postId))
    }

    /**
     * In-place edit through the source's own post-action connector.
     *
     * The connector takes the server post id, so an `op-<topicId>` row is resolved first.
     * A source that advertises no edit endpoint fails with its own message instead of the
     * default `Unit` success: the reader shows that message and keeps the draft.
     */
    override suspend fun editPost(
        topicId: String,
        postId: String,
        text: String,
    ): Result<Unit> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val actions = registry?.postActions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入编辑"))
        return actions.editPost(serverPostId(topicId, postId), text)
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

    /**
     * 屏蔽单楼: one POST-scoped local rule naming this exact post.
     *
     * Post ids are unique per source, so the rule stays exact without a topic column; the
     * scope is source + post id and the matcher compares the very row it hides.
     */
    override suspend fun blockPost(sourceId: String, postId: String): Result<Unit> {
        val blocks = contentBlockRepository
            ?: return Result.failure(UnsupportedOperationException("该来源未接入屏蔽楼层"))
        return try {
            blocks.addPostRule(postId, ContentBlockScope.post(sourceId, postId))
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /**
     * 关注级别：真的调 `TopicTrackingConnector.setNotificationLevel`。
     *
     * A source without the connector keeps the interface default failure, so the sheet says
     * the source does not support it instead of showing a level the server never stored.
     */
    override suspend fun setWatchLevel(
        sourceId: String,
        topicId: String,
        level: ThreadWatchLevel,
    ): Result<Unit> {
        val tracking = registry?.topicTracking(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入关注级别"))
        val domainLevel = TopicNotificationLevel.entries
            .firstOrNull { it.apiValue == level.wire }
            ?: return Result.failure(IllegalArgumentException("未知的关注级别：${level.wire}"))
        return tracking.setNotificationLevel(topicId, domainLevel)
    }

    /**
     * 标记未读：服务器重置已读位置，并清掉本地访问时间。
     *
     * Thread's own lists read the local marker, so both halves must succeed for the action to
     * be true; a server failure is returned as-is rather than clearing the local marker and
     * leaving the two disagreeing.
     */
    override suspend fun markTopicUnread(sourceId: String, topicId: String): Result<Unit> {
        val tracking = registry?.topicTracking(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入标记未读"))
        val server = tracking.markUnread(topicId, all = false)
        if (server.isFailure) return server
        return topicRepository.updateTopicLastAccessTime(sourceId, topicId, null)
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
        // The resume position of the local history row: the floor the reader is looking at,
        // with the PO/倒序 mode it was read in. Best-effort — a missing row (the visit write
        // failed) is left alone by the repository, never invented here.
        val floor = postFloors[topicId]?.get(last)
        val (poOnly, reverse) = readModes[topicId] ?: (false to false)
        historyRepository?.let { history ->
            runCatching {
                history.updateHistoryPosition(sourceId, topicId, floor, poOnly, reverse)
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

    /**
     * Records this visit in the local history.
     *
     * The row is what the Home 继续阅读 / History list read back; without it the reader's
     * topic detail is never persisted anywhere. A failure is swallowed: reading must not
     * fail because history could not be written.
     */
    private suspend fun recordVisit(sourceId: String, topic: Topic?) {
        val repository = historyRepository ?: return
        if (topic == null) return
        runCatching {
            repository.addToHistory(
                ai.saniou.thread.domain.model.history.HistoryPost(
                    post = topic,
                    accessTime = Clock.System.now(),
                ),
            )
        }
    }

    override suspend fun saveDraft(topicId: String, text: String) {
        saveDraft?.let { callback -> return callback(topicId, text) }
        drafts.save(topicId, text)
    }

    override suspend fun loadDraft(topicId: String): String? = drafts.load(topicId)

    override suspend fun discardDraft(topicId: String) = drafts.discard(topicId)

    override suspend fun pickAttachment(): PostAttachment? =
        attachmentPicker?.pickImage()?.let { compressBeforeUpload(it) }

    override suspend fun pickMedia(): PostAttachment? =
        attachmentPicker?.pickMedia()?.let { compressBeforeUpload(it) }

    /**
     * Reply-dock attachments get the same pre-upload treatment as the new-topic page.
     * A compressor failure returns the original; the dock chip then shows the real bytes
     * it will upload.
     */
    private suspend fun compressBeforeUpload(attachment: PostAttachment): PostAttachment {
        val compressor = imageCompressor ?: return attachment
        return runCatching { compressor.compress(attachment).attachment }.getOrDefault(attachment)
    }

    override suspend fun loadComposerPhrases() = phraseStore.load()

    override suspend fun saveComposerPhrases(
        library: ai.saniou.thread.feature.compose.ComposerPhraseLibrary,
    ) {
        phraseStore.save(library)
    }

    /**
     * `@` suggestions from the same grouped search the Search page uses
     * (`type_filter=user`); a source without a search connector answers empty, and the dock
     * only calls this where the dialect declares the mention promise.
     */
    override suspend fun searchComposerPeople(
        sourceId: String,
        query: String,
    ): Result<List<ai.saniou.thread.feature.compose.ComposerPerson>> {
        val connector = registry?.search(sourceId) ?: return Result.success(emptyList())
        if (query.isBlank()) return Result.success(emptyList())
        return connector.search(
            ai.saniou.thread.domain.model.search.ForumSearchRequest(
                query = query,
                typeFilter = ai.saniou.thread.domain.model.search.SearchTypeFilter.USER,
            ),
        ).map { result ->
            result.users
                .map {
                    ai.saniou.thread.feature.compose.ComposerPerson(username = it.name)
                }
                .filter { it.username.isNotBlank() }
                .distinctBy { it.username.lowercase() }
                .take(ai.saniou.thread.feature.compose.ComposerDirectory.SUGGESTION_LIMIT)
        }
    }

    override suspend fun searchComposerTags(sourceId: String, query: String): Result<List<String>> {
        val connector = registry?.search(sourceId) ?: return Result.success(emptyList())
        if (query.isBlank()) return Result.success(emptyList())
        return connector.searchTags(
            query = query,
            limit = ai.saniou.thread.feature.compose.ComposerDirectory.SUGGESTION_LIMIT,
        ).map { tags ->
            tags.filter(String::isNotBlank)
                .distinctBy { it.lowercase() }
                .take(ai.saniou.thread.feature.compose.ComposerDirectory.SUGGESTION_LIMIT)
        }
    }

    // A throwing platform port becomes a reported failure, never a silent success. The
    // lambdas are platform callbacks (AWT clipboard, desktop share, `xdg-open`), so this
    // is the boundary where an exception has to be turned into a `Result`.
    override fun copyText(text: String): Result<Unit> = runCatching { onCopy(text) }

    override fun share(title: String, link: String): Result<Unit> {
        val share = onShare
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        return runCatching { share(title, link) }
    }

    override fun resolvesReferences(sourceId: String): Boolean =
        sourceId == "nmb" && referenceRepository != null

    override suspend fun resolveReference(sourceId: String, id: Long): Result<Comment> {
        if (!resolvesReferences(sourceId)) {
            return Result.failure(UnsupportedOperationException("该来源没有引用接口"))
        }
        val repository = referenceRepository
            ?: return Result.failure(UnsupportedOperationException("该来源没有引用接口"))
        return runCatching { repository.getReference(id).first() }
    }

    override val shareCopiesToClipboard: Boolean get() = shareUsesClipboard

    override fun openExternal(url: String): Result<Unit> = runCatching { onOpenExternal(url) }

    /**
     * Floor of a quoted post in the thread loaded for [topicId], or null when it cannot be
     * resolved — the target is outside the loaded window, or it is the original post, which a
     * reply to the thread addresses without a floor. Null is not a licence to post unthreaded:
     * each connector decides, and Discourse fails instead of publishing an unanchored reply.
     */
    private fun floorOf(topicId: String, postId: String?): Long? {
        val id = postId ?: return null
        return postFloors[topicId]?.get(id)
    }

    /** Original-post rows use `"op-<topicId>"`; every connector wants the real post id. */
    private fun serverPostId(topicId: String, postId: String): String =
        if (isOriginalPost(topicId, postId)) topicId else postId

    private fun isOriginalPost(topicId: String, postId: String): Boolean =
        postId == topicId || postId == "op-$topicId"

    private fun sourceIdFor(topicId: String): String? =
        topicSources[topicId] ?: activeSourceId

    /**
     * The signed-in reader's id on [sourceId], or the constructor fallback.
     *
     * A resolver failure must not fail the read: the thread still renders, only the own-post
     * affordances stay off, which is what a signed-out reader sees anyway.
     */
    private suspend fun readerIdFor(sourceId: String): String? {
        val resolver = currentUserIdFor ?: return currentUserId
        return try {
            resolver(sourceId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            currentUserId
        }
    }

    /**
     * One server page of 楼中楼 for [postId].
     *
     * The connector takes a native page number (`pbFloor.pn`, first page = 1) and the cursor is
     * the only thing the page stores, so the conversion lives in [SubCommentCursor] and the UI
     * never adds or subtracts a page. `hasMore` comes from the connector's own signal
     * (`current_page < total_page`), never from "this page was full".
     *
     * Depth is flat (0) for server pages: a page does not carry the tree shape of the preview,
     * and inventing an indent from row order would be a lie the reader can see.
     */
    override suspend fun loadNestedReplies(
        topicId: String,
        postId: String,
        cursor: String?,
    ): Result<NestedRepliesPage> {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.subComments(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入楼中楼"))
        val requestedPage = SubCommentCursor.decode(cursor)
        val result = connector.getSubComments(
            topicId = topicId,
            commentId = serverPostId(topicId, postId),
            page = requestedPage,
        )
        val request = ThreadRequest(topicId = topicId, sourceId = sourceId)
        val capabilities = resolveThreadCapabilities(sourceId, metadata = null, sourceRepository)
        return result.map { page ->
            val now = nowMs()
            val authors = page.comments.associate {
                it.id to it.author.displayAuthorName(capabilities)
            }
            val blocked = blockedNestedReplies(page.comments, request)
            NestedRepliesPage(
                replies = page.comments.map {
                    it.toNestedReply(
                        now,
                        authors,
                        blockedReason = blocked[it.id],
                        capabilities = capabilities,
                    )
                },
                nextCursor = SubCommentCursor.next(requestedPage, page),
                // No row total is invented here: the page's own server sub-comment count
                // (`Comment.subCommentCount`) is already on the parent post and stays the label.
                total = null,
            )
        }
    }

    /**
     * The rule hiding each of a post's 楼中楼 preview rows.
     *
     * Same matcher, same rule list, same scope as the floors: a 楼中楼 row from a blocked
     * author must not survive because it arrived nested instead of flat. The preview is part of
     * the page payload, so the rule list is not re-read per post — [blockedComments] already
     * refreshed it for this page.
     */
    private fun nestedBlockedReasons(
        comment: Comment,
        request: ThreadRequest,
    ): Map<String, String> {
        if (comment.subCommentsPreview.isEmpty()) return emptyMap()
        return blockedNestedReplies(comment.subCommentsPreview, request)
    }

    private fun blockedNestedReplies(
        replies: List<Comment>,
        request: ThreadRequest,
    ): Map<String, String> {
        if (replies.isEmpty() || blockFilter.rules.isNullOrEmpty()) return emptyMap()
        // Channel scope names a board id (the Settings field asks for 版块 ID); the display
        // name is not an identity — two boards may share one.
        val channelId = threadHeaders[request.topicId]?.channelId?.takeIf { it.isNotBlank() }
        return replies.mapNotNull { reply ->
            val match = blockFilter.hiddenReason(
                ContentBlockTarget(
                    text = listOfNotNull(reply.title, reply.content).joinToString("\n"),
                    userId = reply.author.id,
                    userName = reply.author.name,
                    sourceId = request.sourceId,
                    channelId = channelId,
                    topicId = request.topicId,
                    postId = reply.id,
                ),
            ) ?: return@mapNotNull null
            reply.id to match.reason
        }.toMap()
    }


    // --- reading tools (1.4) ---------------------------------------------------------------------

    override suspend fun postRevision(
        sourceId: String,
        postId: String,
        version: Int?,
    ): Result<ThreadRevision> {
        val connector = registry?.postRevisions(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入编辑历史"))
        val result = if (version == null) {
            connector.latest(postId)
        } else {
            connector.revision(postId, version)
        }
        return result.map { it.toThreadRevision() }
    }

    override suspend fun cachedSummary(sourceId: String, topicId: String): Result<ThreadSummary?> {
        val connector = registry?.topicSummary(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入 AI 摘要"))
        return connector.cached(topicId).map { summary -> summary?.toThreadSummary() }
    }

    override suspend fun generateSummary(
        sourceId: String,
        topicId: String,
        regenerate: Boolean,
    ): Result<ThreadSummary> {
        val connector = registry?.topicSummary(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入 AI 摘要"))
        return connector.generate(topicId, skipAgeCheck = regenerate)
            .map { it.toThreadSummary() }
    }

    override suspend fun pollLive(
        sourceId: String,
        channels: Map<String, Long>,
    ): Result<ThreadLivePoll> {
        val connector = registry?.topicLive(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入实时频道"))
        return connector.poll(channels).map { poll ->
            ThreadLivePoll(
                events = poll.messages.map { message ->
                    ThreadLiveEvent(
                        channel = message.channel,
                        messageId = message.messageId,
                        kind = message.kind.toLiveKind(),
                        postId = message.postId,
                        postNumber = message.postNumber,
                        notificationLevel = message.notificationLevel,
                        entering = message.entering.map { user ->
                            ThreadTypingUser(
                                id = user.id,
                                username = user.username,
                                name = user.name,
                                avatarUrl = user.avatarUrl,
                            )
                        },
                        leavingUserIds = message.leavingUserIds,
                    )
                },
                retryAfterSeconds = poll.retryAfterSeconds,
            )
        }
    }

    override suspend fun typingPresence(
        sourceId: String,
        topicId: String,
    ): Result<ThreadPresence> {
        val connector = registry?.topicLive(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入正在输入"))
        return connector.presence(topicId).map { presence ->
            ThreadPresence(
                users = presence.users.map { user ->
                    ThreadTypingUser(
                        id = user.id,
                        username = user.username,
                        name = user.name,
                        avatarUrl = user.avatarUrl,
                    )
                },
                messageId = presence.messageId,
            )
        }
    }

    override suspend fun reportTyping(sourceId: String, topicId: String): Result<Unit> {
        val connector = registry?.topicLive(sourceId)
            ?: return Result.failure(UnsupportedOperationException("该来源未接入正在输入"))
        return connector.reportTyping(topicId)
    }

    private fun ai.saniou.thread.domain.model.forum.TopicLiveKind.toLiveKind(): ThreadLiveKind =
        when (this) {
            ai.saniou.thread.domain.model.forum.TopicLiveKind.PostCreated -> ThreadLiveKind.PostCreated
            ai.saniou.thread.domain.model.forum.TopicLiveKind.PostChanged -> ThreadLiveKind.PostChanged
            ai.saniou.thread.domain.model.forum.TopicLiveKind.ReloadTopic -> ThreadLiveKind.ReloadTopic
            ai.saniou.thread.domain.model.forum.TopicLiveKind.NotificationLevel ->
                ThreadLiveKind.NotificationLevel

            ai.saniou.thread.domain.model.forum.TopicLiveKind.Reaction -> ThreadLiveKind.Reaction
            ai.saniou.thread.domain.model.forum.TopicLiveKind.Typing -> ThreadLiveKind.Typing
            ai.saniou.thread.domain.model.forum.TopicLiveKind.Other -> ThreadLiveKind.Other
        }

    private fun ai.saniou.thread.domain.model.forum.PostRevision.toThreadRevision() =
        ThreadRevision(
            postId = postId,
            currentRevision = currentRevision,
            firstRevision = firstRevision,
            previousRevision = previousRevision,
            nextRevision = nextRevision,
            lastRevision = lastRevision,
            versionCount = versionCount,
            username = username,
            displayName = displayName,
            actingUserName = actingUserName,
            avatarUrl = avatarUrl,
            timeLabel = createdAt
                ?.let { runCatching { Instant.parse(it) }.getOrNull() }
                ?.let { relativeTimeLabel(nowMs(), it.toEpochMilliseconds()) }
                .orEmpty(),
            editReason = editReason,
            hidden = previousHidden || currentHidden,
            diffError = diffError,
            inlineDiff = inlineDiff,
            sideBySideDiff = sideBySideDiff,
            metaChanges = listOfNotNull(
                titleChange?.let { ThreadRevisionField("标题", it.previous, it.current) },
                tagsChange?.let { ThreadRevisionField("标签", it.previous, it.current) },
                categoryChange?.let { ThreadRevisionField("分类", it.previous, it.current) },
                replyToPostNumberChange?.let {
                    ThreadRevisionField("回复楼层", it.previous, it.current)
                },
                wikiChange?.let { ThreadRevisionField("Wiki", it.previous, it.current) },
                localeChange?.let { ThreadRevisionField("语言", it.previous, it.current) },
            ),
        )

    private fun ai.saniou.thread.domain.model.forum.TopicSummary.toThreadSummary() =
        ThreadSummary(
            text = text,
            algorithm = algorithm,
            outdated = outdated,
            canRegenerate = canRegenerate,
            newPostsSinceSummary = newPostsSinceSummary,
            done = done,
        )

    /**
     * The rule hiding each of [comments], keyed by comment id.
     *
     * Both rule kinds and every scope apply through the one matcher: a `USER` rule hides one
     * author, a `KEYWORD` rule hides any body containing all of its keywords, and a scoped rule
     * only fires inside its source/channel/topic. The map is what lets a hidden floor stay in
     * the stream as a 已屏蔽 placeholder instead of leaving a silent gap.
     *
     * The rule list is refreshed once here (per page load), not once per row.
     */
    private suspend fun blockedComments(
        comments: List<Comment>,
        request: ThreadRequest,
    ): Map<String, String> {
        if (comments.isEmpty()) return emptyMap()
        if (!blockFilter.refresh()) return emptyMap()
        // Channel scope names a board id (the Settings field asks for 版块 ID); the display
        // name is not an identity — two boards may share one.
        val channelId = threadHeaders[request.topicId]?.channelId?.takeIf { it.isNotBlank() }
        return comments.mapNotNull { comment ->
            val match = blockFilter.hiddenReason(
                ContentBlockTarget(
                    text = listOfNotNull(comment.title, comment.content).joinToString("\n"),
                    userId = comment.author.id,
                    userName = comment.author.name,
                    sourceId = request.sourceId,
                    channelId = channelId,
                    topicId = request.topicId,
                    postId = comment.id,
                ),
            ) ?: return@mapNotNull null
            comment.id to match.reason
        }.toMap()
    }

    @OptIn(ExperimentalTime::class)
    private suspend fun buildTokenPage(
        request: ThreadRequest,
        metadata: TopicMetadata?,
        topic: Topic?,
        page: Page<Comment>,
        capabilities: SourceCapabilities,
        jumpCapability: ai.saniou.thread.domain.paging.JumpCapability?,
        readerId: String?,
    ): ThreadPageData {
        val now = nowMs()
        // The adapter already returned exactly one bounded page. Never re-slice an
        // in-memory list here: that is what made memory grow with the whole thread.
        postFloors[request.topicId] = page.items.mapNotNull { post ->
            post.floor?.let { floor -> post.id to floor }
        }.toMap()
        // The header is the only place that knows the board id (a channel-scoped block rule
        // names it), so it must be built and cached before the filter runs.
        val header = buildThreadHeader(
            request,
            metadata,
            topic,
            page.items,
            now,
            variant,
            capabilities = capabilities,
        )
        threadHeaders[request.topicId] = header
        val blockedReasons = blockedComments(page.items, request)
        val replies = page.items
            .filter { it.floor != 1L }
            .let { if (request.reverse) it.sortedByDescending { it.floor } else it.sortedBy { it.floor } }
        val byId = page.items.associateBy { it.id }
        val posts = buildList {
            // Post #1 of the page carries the same plugin payload as a window read, so the
            // OP's boosts are mapped here too instead of being dropped on this path.
            val original = page.items.firstOrNull { it.floor == 1L }
            if (topic != null) {
                add(
                    topic.toOriginalPost(
                        metadata = metadata,
                        capabilities = capabilities,
                        now = now,
                        currentUserId = readerId,
                        originalPostId = original?.id,
                        boosts = original?.boosts.orEmpty(),
                        canBoost = original?.canBoost == true,
                        // Same reason as the window path: post #1 is not an answer.
                    ),
                )
            }
            replies.forEach { comment ->
                add(
                    comment.toReplyPost(
                        topic = topic,
                        capabilities = capabilities,
                        now = now,
                        byId = byId,
                        currentUserId = readerId,
                        blockedReason = blockedReasons[comment.id],
                        nestedBlockedReasons = nestedBlockedReasons(comment, request),
                    ),
                )
            }
        }
        return ThreadPageData(
            header = header,
            capabilities = capabilities,
            posts = posts,
            nextToken = page.next,
            previousToken = page.previous,
            totalItems = page.totalItems,
            totalPages = page.totalPages?.toInt(),
            pageIndex = page.pageIndex,
            hasNext = page.next != null,
            hasPrevious = page.previous != null,
            firstUnreadPostId = metadata?.lastViewedCommentId ?: topic?.lastViewedCommentId,
            jumpCapability = jumpCapability,
            blockedCount = blockedReasons.size,
            canWhisper = canWhisperOn(request.sourceId),
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
