package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One thread read request.
 *
 * [token] is the opaque page-slice continuation token. [window] selects the server post
 * window path (`TopicStreamConnector`): [jump]/[postNumber] target a floor and [postIds]
 * names the exact posts at a window edge, so earlier/later loads never re-slice an
 * in-memory list.
 */
@Immutable
data class ThreadRequest(
    val topicId: String,
    val sourceId: String,
    val token: PageToken? = null,
    val poOnly: Boolean = false,
    val reverse: Boolean = false,
    /** The route was opened from a PM folder; the page keeps the flag on reloads. */
    val privateMessage: Boolean = false,
    val window: Boolean = false,
    val postNumber: Int? = null,
    val postIds: List<String> = emptyList(),
    val jump: JumpRequest? = null,
    /** Server-side post filter for a Q&A order switch; null keeps the server default. */
    val filter: String? = null,
    /** `username_filters` — 只看某人; only sent when the reader picked a real user. */
    val usernameFilters: String? = null,
    /** `filter_top_level_replies=true` — 只看顶层回复. */
    val filterTopLevelReplies: Boolean = false,
)

/**
 * One report reason the server offers, in presentation form.
 *
 * [requiresMessage] marks reasons whose server entry asks for an explanation;
 * the picker still allows an empty message because the connector decides.
 */
@Immutable
data class ReportReason(
    val id: Int,
    val label: String,
    val requiresMessage: Boolean = false,
)

/**
 * What happened to a report.
 *
 * Discourse flags the post server-side, so the reader is done ([Submitted]).
 * Tieba's `checkjubao` only validates the target and returns the official report
 * page, where the reason is chosen and submitted; the reader must open that page
 * instead of claiming the report went through.
 */
sealed interface ReportOutcome {
    data object Submitted : ReportOutcome

    data class OpenExternal(val url: String) : ReportOutcome
}

/**
 * The narrow port the thread page needs. Wiring adapts `TopicRepository` /
 * `PostRepository` to this; previews and tests use fakes.
 */
interface ThreadDependencies : ComposerDependencies, ThreadReferencePort {
    suspend fun loadThread(request: ThreadRequest): Result<ThreadPageData>

    /** True when a cloud subscription set is bound (NMB's `feed`). */
    val supportsSubscription: Boolean get() = false

    /**
     * Reads the cloud membership of [topicId]. False on an unbound graph so the menu never
     * promises a subscription it cannot write.
     */
    suspend fun isSubscribed(topicId: String): Boolean = false

    /** Adds/removes [topicId] in the active subscription set; failures carry the site message. */
    suspend fun toggleSubscription(topicId: String, subscribed: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入云端订阅"))

    /**
     * One page of 楼中楼 (nested replies) for [postId].
     *
     * [cursor] is opaque and adapter-owned: the page never stores a native page number, so a
     * source whose sub-comment pages are one-based (Tieba `pn`) cannot be off by one. `null`
     * starts at the first page. A page that reports no next cursor ends the list; nothing is
     * fabricated from a full page.
     */
    suspend fun loadNestedReplies(
        topicId: String,
        postId: String,
        cursor: String? = null,
    ): Result<NestedRepliesPage> = Result.failure(
        UnsupportedOperationException("该来源未接入楼中楼"),
    )

    /**
     * 树形视图与话题内搜索的插件端口。
     *
     * 接线层只替换这个属性（`DomainThreadNestedDependencies`）；未接入的来源保留
     * [ThreadNestedDependencies.Unsupported]，下面三个方法随之诚实失败。
     */
    val nested: ThreadNestedDependencies get() = ThreadNestedDependencies.Unsupported

    /** 树形视图的根节点页；[token] 是不透明的下一页令牌，null 从第一页开始。 */
    suspend fun loadNestedRoots(
        topicId: String,
        sort: String,
        token: PageToken? = null,
    ): Result<NestedRootsPage> = nested.loadNestedRoots(topicId, sort, token)

    /**
     * 一个节点的直接子回复页。
     *
     * [depth] 是插件自己的相对深度（`1` = 直接子回复），不是客户端的缩进层级；
     * [postNumber] 是父楼层的楼层号，[token] 仍是适配器私有的不透明令牌。
     */
    suspend fun loadNestedChildren(
        topicId: String,
        postNumber: Long,
        depth: Int,
        sort: String,
        token: PageToken? = null,
    ): Result<NestedChildrenPage> = nested.loadNestedChildren(
        topicId = topicId,
        postNumber = postNumber,
        depth = depth,
        sort = sort,
        token = token,
    )

    /** 本主题内的关键词搜索；结果只包含该话题的楼层。 */
    suspend fun searchInTopic(
        topicId: String,
        term: String,
        token: PageToken? = null,
    ): Result<TopicSearchPage> = nested.searchInTopic(topicId, term, token)

    /** Vote in a server poll; the result is the server's fresh aggregate. */
    suspend fun votePoll(
        topicId: String,
        postId: String,
        pollName: String,
        optionIds: List<String>,
    ): Result<ThreadPoll> = Result.failure(UnsupportedOperationException("该来源未接入投票"))

    /** Toggle one emoji reaction; returns the server's aggregate for that post. */
    suspend fun setReaction(
        topicId: String,
        postId: String,
        reaction: String,
    ): Result<ThreadReactionUpdate> =
        Result.failure(UnsupportedOperationException("该来源未接入表情回应"))

    /** Who gave each reaction on [postId], loaded on demand by the who-reacted panel. */
    suspend fun reactionUsers(
        topicId: String,
        postId: String,
    ): Result<List<ThreadReactionUsersGroup>> =
        Result.failure(UnsupportedOperationException("该来源未接入回应人列表"))

    /** Tieba 踩 on one floor; a source without the endpoint fails instead of pretending. */
    suspend fun setPostDownvoted(topicId: String, postId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入点踩"))

    /** Upvote / withdraw the topic (`discourse-topic-voting`); the result is the server count. */
    suspend fun setTopicVoted(topicId: String, voted: Boolean): Result<ThreadTopicVote> =
        Result.failure(UnsupportedOperationException("该来源未接入话题投票"))

    /** Readers who voted on the topic (`GET /voting/who`). */
    suspend fun topicVoters(topicId: String): Result<List<ThreadVotedUser>> =
        Result.failure(UnsupportedOperationException("该来源未接入话题投票人列表"))

    /** Voters of one Q&A answer (`GET /post_voting/voters`). */
    suspend fun qaVoters(topicId: String, postId: String): Result<ThreadQaVoters> =
        Result.failure(UnsupportedOperationException("该来源未接入问答投票人列表"))

    /** One page of comments under a Q&A answer; [lastCommentId] 0 starts at the first page. */
    suspend fun qaComments(
        topicId: String,
        postId: String,
        lastCommentId: Long,
    ): Result<List<ThreadQaComment>> =
        Result.failure(UnsupportedOperationException("该来源未接入问答评论"))

    /** Create one comment under a Q&A answer. */
    suspend fun createQaComment(
        topicId: String,
        postId: String,
        raw: String,
    ): Result<ThreadQaComment> =
        Result.failure(UnsupportedOperationException("该来源未接入问答评论"))

    /** Like / unlike one Q&A comment. */
    suspend fun setQaCommentVoted(
        topicId: String,
        postId: String,
        commentId: Long,
        vote: Boolean,
    ): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入问答评论点赞"))

    /** Accept or unaccept this post as the topic's answer. */
    suspend fun setAcceptedAnswer(topicId: String, postId: String, accepted: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入采纳答案"))

    /**
     * 认领话题（`discourse-assign` `PUT /assign/claim/{topic_id}`）。
     *
     * Only reachable when the topic payload's `can_assign` is true; a source without the plugin
     * keeps the default failure, which the caller renders as a banner rather than a toast lie.
     */
    suspend fun claimTopic(topicId: String): Result<String?> =
        Result.failure(UnsupportedOperationException("该来源未接入指派"))

    /** 取消指派（`PUT /assign/unassign`）。 */
    suspend fun releaseTopic(topicId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入指派"))

    /** 接受/撤销楼层的约定（`discourse-policy`）。 */
    suspend fun setPolicy(topicId: String, postId: String, accepted: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入约定"))

    /** Returns the authoritative like count when the source reports one. */
    suspend fun setPostLiked(request: SetLike): Result<Long?> = Result.success(null)

    /**
     * Like/unlike one 楼中楼 (sub-post).
     *
     * Kept apart from [setPostLiked] because only some connectors address a sub-post
     * separately (Tieba `obj_type=2`). The default fails so a source that never wired it
     * keeps its 赞 control hidden instead of agreeing the parent floor.
     */
    suspend fun setNestedReplyLiked(
        topicId: String,
        replyId: String,
        liked: Boolean,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("该来源未接入楼中楼点赞"))

    /**
     * Cast ([direction] `1`/`-1`) or withdraw (`null`) one Q&A post vote.
     *
     * The result is the server's own aggregate after the mutation, never a locally computed
     * count: `discourse-post-voting` acknowledges with `{success:"OK"}` and the connector
     * re-reads the post for the real `qa_vote_count`.
     */
    suspend fun setPostVoted(
        topicId: String,
        postId: String,
        direction: Int?,
    ): Result<PostVoting> = Result.failure(UnsupportedOperationException("该来源未接入帖子投票"))

    suspend fun setPostSaved(topicId: String, postId: String, saved: Boolean): Result<Unit> =
        Result.success(Unit)

    /** 稍后读: stores a topic pointer the Library shelf can open again. */
    suspend fun saveReadLater(
        sourceId: String,
        topicId: String,
        title: String,
        excerpt: String?,
        url: String?,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("该来源未接入稍后读"))

    suspend fun sendReply(draft: ReplyDraft): Result<ThreadPost?> = Result.success(null)

    /**
     * 更新收藏: moves a stored bookmark to the floor the reader just reached.
     *
     * Only a bookmark that belongs to this thread can be updated; the default
     * fails rather than writing to a row this host does not own.
     */
    suspend fun updateBookmarkFloor(
        bookmarkId: String,
        topicId: String,
        sourceId: String,
        floor: Long,
        postId: String?,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("该来源不支持更新收藏"),
    )

    suspend fun reportPost(topicId: String, postId: String): Result<ReportOutcome> =
        Result.failure(UnsupportedOperationException("该来源未接入举报"))

    /** Server flag/report reasons for the picker; empty when the source exposes none. */
    suspend fun reportReasons(topicId: String): Result<List<ReportReason>> =
        Result.success(emptyList())

    /** Report with a reader-chosen reason and optional message. */
    suspend fun reportPost(
        topicId: String,
        postId: String,
        reasonId: Int?,
        message: String?,
    ): Result<ReportOutcome> = reportPost(topicId, postId)

    suspend fun deletePost(topicId: String, postId: String): Result<Unit> = Result.success(Unit)

    /**
     * Restore a floor the server flagged as deleted (`PostActionConnector.recoverPost`).
     *
     * A source whose connector has no recover endpoint keeps this failure: the reader only
     * offers 恢复 for a floor the payload marked `can_recover`, and a success here would claim
     * the server restored something it never received.
     */
    suspend fun recoverPost(topicId: String, postId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源不支持恢复楼层"))

    /**
     * Replace one post's body with [text] (composer syntax).
     *
     * The page keeps the old body until the server accepts: a failure returns the server's
     * message, keeps the draft in the composer and leaves the row untouched. A source without
     * an edit endpoint fails honestly instead of reporting a save that never happened.
     */
    suspend fun editPost(topicId: String, postId: String, text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入编辑"))

    /**
     * 写入话题关注级别（`TopicTrackingConnector.setNotificationLevel`）。
     *
     * A source without the tracking connector fails here rather than reporting a saved
     * level: the 关注 sheet stays open with the server's own message.
     */
    suspend fun setWatchLevel(
        sourceId: String,
        topicId: String,
        level: ThreadWatchLevel,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("该来源未接入关注级别"))

    /**
     * 标记话题未读：服务器侧重置已读位置，并清掉本地访问时间。
     *
     * The local marker is what the feed's read/unread state reads, so clearing it is part
     * of the action, not a follow-up: a server-only reset would leave the topic looking
     * read in Thread's own lists.
     */
    suspend fun markTopicUnread(sourceId: String, topicId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入标记未读"))

    suspend fun blockAuthor(sourceId: String, authorId: String): Result<Unit> = Result.success(Unit)

    /**
     * 屏蔽单楼: persist a POST-scoped local rule naming [postId] on [sourceId].
     *
     * Default fails, so the ⋯ row is only offered where the block store can really write
     * one. The rule is local; no source exposes a server-side single-post block.
     */
    suspend fun blockPost(sourceId: String, postId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入屏蔽楼层"))

    suspend fun markRead(sourceId: String, topicId: String, postIds: Set<String>): Result<Unit> =
        Result.success(Unit)

    suspend fun saveDraft(topicId: String, text: String) = Unit

    /** Stored reply text for this topic, or null when none exists. */
    suspend fun loadDraft(topicId: String): String? = null

    suspend fun discardDraft(topicId: String) = Unit

    /** Platform file picker; null when unavailable or cancelled. */
    suspend fun pickAttachment(): PostAttachment? = null

    override suspend fun pickMedia(): PostAttachment? = pickAttachment()

    /**
     * Clipboard write.
     *
     * A `Result` on purpose: the reducer cannot know whether the platform clipboard
     * accepted the text, and a page that says 「已复制」 while nothing was written is a
     * silent lie. The default fails so a host that never wired a clipboard says so.
     */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /**
     * Hand a topic/post to the platform share surface.
     *
     * Failure is reported; success only means the share surface was opened (the platform
     * does not tell us whether the user completed it).
     */
    fun share(title: String, link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))

    /** True when [share] copies to the clipboard instead of opening a platform share sheet. */
    val shareCopiesToClipboard: Boolean get() = false

    /** Opens a source-owned page (Tieba's official report form) in the platform browser. */
    fun openExternal(url: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入外部浏览器"))

    /**
     * `true` only when this source can read and change a PM topic's recipient set.
     * The reader hides the participants entry for every other source.
     */
    fun supportsPmParticipants(sourceId: String): Boolean = false

    suspend fun pmParticipants(topicId: String): Result<List<PmParticipant>> =
        Result.failure(UnsupportedOperationException("私信参与者尚未接入"))

    suspend fun addPmParticipant(topicId: String, username: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("邀请私信参与者尚未接入"))

    suspend fun removePmParticipant(topicId: String, username: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("移除私信参与者尚未接入"))

    /**
     * Create a Boost on [postId] with the composer's raw text.
     *
     * The result is the server's own row when it returned one, or `null` for the bare
     * `{success:"OK"}` acknowledgement. `null` is a real answer: the page then says "已发布，
     * 刷新后可见" instead of printing a boost the server never sent.
     */
    suspend fun createBoost(topicId: String, postId: String, raw: String): Result<ThreadBoost?> =
        Result.failure(UnsupportedOperationException("该来源未接入 Boost"))

    suspend fun deleteBoost(topicId: String, postId: String, boostId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入 Boost"))

    /**
     * Flag one boost. Returns the re-read row when the source can re-read it, `null` otherwise;
     * the caller then marks the row flagged using [flagTypeId], which is the only fact the
     * server confirmed.
     */
    suspend fun flagBoost(
        topicId: String,
        postId: String,
        boostId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<ThreadBoost?> = Result.failure(UnsupportedOperationException("该来源未接入 Boost"))

    // --- reading tools (1.4: TOC / AI summary / live channel / edit history) ---------------------

    /**
     * Edit history of one floor (`PostRevisionConnector`).
     *
     * [version] `null` reads the newest revision. The server response carries the neighbour
     * versions, so the sheet walks the history one request at a time.
     */
    suspend fun postRevision(
        sourceId: String,
        postId: String,
        version: Int? = null,
    ): Result<ThreadRevision> = Result.failure(
        UnsupportedOperationException("该来源未接入编辑历史"),
    )

    /** Cached AI summary of a topic; `null` when the site has none yet. */
    suspend fun cachedSummary(sourceId: String, topicId: String): Result<ThreadSummary?> =
        Result.failure(UnsupportedOperationException("该来源未接入 AI 摘要"))

    /** Generate (or regenerate) an AI summary; [regenerate] skips the plugin's age check. */
    suspend fun generateSummary(
        sourceId: String,
        topicId: String,
        regenerate: Boolean = false,
    ): Result<ThreadSummary> = Result.failure(
        UnsupportedOperationException("该来源未接入 AI 摘要"),
    )

    /**
     * One MessageBus long-poll (`TopicLiveConnector.poll`).
     *
     * The page passes the source's own channel names (topic, reactions, presence) and the
     * cursors it already consumed; the answer advances them. The default fails so a source
     * without a live connector never pretends to be polling.
     */
    suspend fun pollLive(
        sourceId: String,
        channels: Map<String, Long>,
    ): Result<ThreadLivePoll> = Result.failure(
        UnsupportedOperationException("该来源未接入实时频道"),
    )

    /** Current typing roster for a topic (presence channel). */
    suspend fun typingPresence(sourceId: String, topicId: String): Result<ThreadPresence> =
        Result.failure(UnsupportedOperationException("该来源未接入正在输入"))

    /** Tell the server this reader is typing in [topicId]. */
    suspend fun reportTyping(sourceId: String, topicId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源未接入正在输入"))
}

