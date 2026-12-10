package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.PostReaction
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.RemoteDraft
import ai.saniou.thread.domain.model.forum.RemoteDraftSaveResult
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.forum.UploadAsset
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.model.inbox.NotificationPage
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.PendingPost
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserBadgePage
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

/** Marker shared by every optional source capability. */
interface SourceConnector {
    val sourceId: String
}

interface ForumSearchConnector : SourceConnector {
    fun searchTopics(query: String): Flow<PagingData<Topic>>
    fun searchComments(query: String): Flow<PagingData<Comment>>
    fun searchChannels(query: String): Flow<PagingData<Channel>> = flowOf(PagingData.empty())
    fun searchUsers(query: String): Flow<PagingData<Author>> = flowOf(PagingData.empty())

    /** One grouped, non-paged search result (topics + posts + users + tags). */
    suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not expose grouped search"))

    /** Server-side recent search terms, newest first. */
    suspend fun recentSearches(): Result<List<String>> = Result.success(emptyList())

    /** Clear the server-side recent search history. */
    suspend fun clearRecentSearches(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not expose recent searches"))

    /**
     * Tag autocomplete (`/tags/filter/search`).
     *
     * [categoryId] scopes the suggestion list to one category; it is only sent when the
     * caller knows a real id, because Discourse rejects a slug there.
     */
    suspend fun searchTags(
        query: String,
        limit: Int? = null,
        categoryId: Long? = null,
    ): Result<List<String>> = Result.success(emptyList())

    /** Validate `@mention` names before publishing. */
    suspend fun checkMentions(names: List<String>): Result<MentionCheck> = Result.success(MentionCheck())

    /**
     * Probes whether semantic (embedding) search is actually available.
     *
     * A plugin capability cannot be declared from a source id: `discourse-ai` is optional and
     * a site without it answers 404, so the search surface asks once and only offers the
     * semantic mode when this returns true. Default: unavailable, without a request.
     */
    suspend fun probeSemanticSearch(): Result<Boolean> = Result.success(false)

    /**
     * Local-cache search over the on-device database, paged by [request].
     *
     * This is the honest route for a source whose reference clients have no search API (NMB):
     * its hits come from cached rows and the UI labels them 本地缓存. Default: unsupported.
     */
    suspend fun searchLocal(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<Topic>> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose local search"),
    )

    /**
     * Rich, spec-aware search page: the topic page **plus** the single-page side payloads
     * (posts/users/channels/tags) that the same request already returned.
     *
     * This is the interface the v2 Search page drives. It exists separately from
     * [Source.getSearchPage] because that one returns only `Page<Topic>`, which made every
     * source with a grouped payload refetch it through a second, unrelated endpoint (or
     * silently drop posts/users). Implemented by the sources whose reference client really
     * has a search endpoint; a source without one simply does not implement it and the page
     * reports it as unsupported instead of fabricating a first page.
     */
    suspend fun searchPage(
        query: String,
        spec: ai.saniou.thread.domain.model.search.SearchSpec,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.model.search.SearchHitPage> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose a rich search page"),
    )

    /**
     * Search topics **within a channel/forum** (e.g. Tieba Mini searchPost).
     * [channelName] is the forum kw used by Tieba; [channelId] is kept for UI/context.
     * Default: empty (source has no in-channel search).
     */
    fun searchChannelTopics(
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    /**
     * One **token-paged** in-forum search page (`search.inChannel`).
     *
     * The `Flow<PagingData>` overload above cannot be driven by the v2 channel page, which
     * pages with opaque tokens like every other v2 surface. Sources whose in-forum search is
     * a real paged endpoint (Tieba's `c/s/searchpost`) implement this; anything else keeps
     * the failure default so the UI hides the entry instead of showing a dead search box.
     */
    suspend fun searchChannelPage(
        channelId: String,
        channelName: String,
        query: String,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<Topic>> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose in-channel search paging"),
    )

    /**
     * Remote keyword suggestions (e.g. Tieba searchSug).
     * Only advertised when the source sets [SourceCapabilities.supportsSearchSuggestions].
     * Default: no suggestions.
     */
    suspend fun suggest(query: String, isForum: Boolean = false): Result<List<SearchSuggestion>> =
        Result.success(emptyList())
}

/** One keyword suggestion returned by a search endpoint. */
data class SearchSuggestion(
    val text: String,
    val sourceId: String,
    val sourceName: String? = null,
    /** True when the suggestion targets a forum (吧) instead of a thread keyword. */
    val isForum: Boolean = false,
    /** Optional forum id when [isForum] is true. */
    val channelId: String? = null,
)

/** Read-only forum detail (no admin/bawu actions). */
interface ForumDetailConnector : SourceConnector {
    suspend fun getForumDetail(channelId: String): Result<ForumDetail>
}

/** Topic aggregation hub (e.g. Tieba topicDetail). */
interface TopicHubConnector : SourceConnector {
    suspend fun getTopicHub(topicId: String, topicName: String = ""): Result<TopicHub>
}

/**
 * Follow / unfollow a forum itself. Sources whose "follow" is only a notification
 * preference (Discourse category watching) do not implement this: that surface is
 * a separate notification-level feature, not a follow graph.
 */
interface ChannelFollowConnector : SourceConnector {
    suspend fun follow(channelId: String, channelName: String): Result<Unit>
    suspend fun unfollow(channelId: String, channelName: String): Result<Unit>
}

/** Non-admin reporting (e.g. Tieba checkjubao). */
interface ReportConnector : SourceConnector {
    /**
     * Prepare a report for [target]. Sources that delegate the final submission to an
     * official web page return a [ReportHandle.url]; the UI opens it externally.
     */
    suspend fun prepareReport(target: ReportTarget): Result<ReportHandle>
}

/** One reportable unit: a topic (main post) or one reply. */
data class ReportTarget(
    val topicId: String,
    /** Post id of the reported floor; the topic's main post id when reporting the topic. */
    val postId: String,
    val channelId: String? = null,
    val channelName: String? = null,
    val reasonId: String = "",
)

/** Result of [ReportConnector.prepareReport]. */
data class ReportHandle(
    /** Official report page to finish submitting, when the source requires it. */
    val url: String? = null,
    val message: String? = null,
)

interface UserContentConnector : SourceConnector {
    fun getUserTopics(userId: String): Flow<PagingData<Topic>>
    fun getUserComments(userId: String): Flow<PagingData<Comment>>
}

/**
 * Tag-level state the signed-in reader owns: its notification level and whether the server
 * treats this account as staff.
 *
 * Discourse stores a tag subscription as `TagUser.notification_level` (`/tag/{tag}/notifications`);
 * tag *topics* stay on [FeedConnector] because they are the ordinary paged feed with a tag filter.
 * The staff answer rides here because it is the same signed-in session that owns the tag level
 * and it gates the whisper composer: `CurrentUserSerializer` serializes `staff?`, and Discourse's
 * own composer computes `canWhisper` from it.
 */
interface TagConnector : SourceConnector {
    /** Current level, defaulting to [TopicNotificationLevel.REGULAR] like the server does. */
    suspend fun notificationLevel(tag: String): Result<TopicNotificationLevel> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose tag notifications"),
    )

    suspend fun setNotificationLevel(tag: String, level: TopicNotificationLevel): Result<Unit> =
        Result.failure(
            UnsupportedOperationException("Source '$sourceId' does not expose tag notifications"),
        )

    /**
     * Whether the signed-in account is staff (`admin` or `moderator`).
     *
     * The default is `false`, never a guessed `true`: a source without a session probe must
     * keep the whisper toggle hidden rather than let a non-staff reader send one.
     */
    suspend fun isCurrentUserStaff(): Result<Boolean> = Result.success(false)
}

/**
 * Paged topic feeds with source-declared filters (latest/new/unread/unseen/hot/top, category,
 * tag and generic read filters). Dismissing new/unread topics lives here because it is a feed
 * action, not a topic read.
 */
interface FeedConnector : SourceConnector {
    suspend fun getFeedPage(request: FeedRequest): Result<PagedResult<Topic>>

    /** Paging 3 adapter for [getFeedPage]; sources without a pager return an empty flow. */
    fun getFeedPager(request: FeedRequest): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    /** Dismiss the "new" state, scoped to a category when [categoryId] is set. */
    suspend fun dismissNewTopics(categoryId: String? = null): Result<Unit> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support dismiss-new"))

    /**
     * Dismiss unread state for [topicIds]; empty means every unread topic.
     *
     * [operation] is the server's own bulk operation name (`dismiss_posts` on Discourse); the
     * default is the one both references send, never a made-up `"dismiss"`.
     */
    suspend fun dismissUnreadTopics(
        topicIds: List<String> = emptyList(),
        operation: String = "dismiss_posts",
    ): Result<Unit> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support dismiss-unread"))
}

/** Topic read windows: full topic, floor windows and single floors. */
interface TopicStreamConnector : SourceConnector {
    suspend fun getTopicWindow(request: TopicWindowRequest): Result<TopicWindow>

    /** Window of posts selected by ids or by a target floor (`/t/{id}/posts.json`). */
    suspend fun getPostWindow(
        topicId: String,
        postIds: List<String> = emptyList(),
        postNumber: Int? = null,
        ascending: Boolean = true,
        includeSuggested: Boolean = false,
    ): Result<TopicWindow>

    /** Single post resolved by floor number (`/posts/by_number/{topic}/{number}.json`). */
    suspend fun getPostByNumber(topicId: String, postNumber: Int): Result<Comment>
}

/** Topic read-state and subscription actions. */
interface TopicTrackingConnector : SourceConnector {
    suspend fun trackVisit(topicId: String): Result<Unit>

    /** Mark the topic unread; [all] resets every read timing (back to the "new" state). */
    suspend fun markUnread(topicId: String, all: Boolean = false): Result<Unit>

    suspend fun setNotificationLevel(topicId: String, level: TopicNotificationLevel): Result<Unit>
}

/** Server notification list, read state and unread count. */
interface NotificationConnector : SourceConnector {
    suspend fun getNotifications(page: Int = 0, limit: Int = 60): Result<NotificationPage>

    /** Compact recent slice for the quick panel; [silent] avoids bumping the seen position. */
    suspend fun getRecentNotifications(limit: Int = 30, silent: Boolean = false): Result<NotificationPage>

    /** Mark one notification read, or every notification when [id] is null. */
    suspend fun markRead(id: String? = null): Result<Unit>

    suspend fun markAllRead(): Result<Unit> = markRead(null)

    suspend fun unreadCount(): Result<Int>
}

/** Server-side bookmarks for topic/post targets, including reminders. */
interface BookmarkConnector : SourceConnector {
    /** Bookmark entries of one user (`/u/{username}/bookmarks.json`). */
    suspend fun getUserBookmarks(username: String, page: Int = 0, limit: Int = 20): Result<PagedResult<BookmarkEntry>>

    suspend fun createBookmark(target: BookmarkTarget, mutation: BookmarkMutation = BookmarkMutation()): Result<BookmarkEntry>

    suspend fun updateBookmark(id: String, mutation: BookmarkMutation): Result<BookmarkEntry>

    suspend fun deleteBookmark(id: String): Result<Unit>

    /** Bulk bookmarks operation; sources that only support reminders clear them. */
    suspend fun clearReminders(ids: List<String>): Result<Unit>
}

/** Profile, card, summary, activity stream and authored topics of one user. */
interface UserProfileConnector : SourceConnector {
    suspend fun getProfile(username: String): Result<UserProfile>

    /** Lighter user card; [topicId] injects the post count inside that topic. */
    suspend fun getCard(username: String, topicId: String? = null): Result<UserProfile>

    suspend fun getSummary(username: String): Result<UserSummary>

    /** Activity stream; [filter] is connector-owned (`4,5`, `4`, `5`, `1`, ...). */
    suspend fun getActions(username: String, filter: String? = null, offset: Int = 0): Result<List<UserActionItem>>

    /** Topics created by the user (`/topics/created-by/{username}.json`). */
    suspend fun getCreatedTopics(username: String, page: Int = 0): Result<PagedResult<Topic>>

    /** Badges earned by one user. Default: unsupported. */
    suspend fun getUserBadges(username: String): Result<List<UserBadge>> =
        Result.failure(
            UnsupportedOperationException("Source '$sourceId' does not expose user badges"),
        )

    /** Site-wide badge catalog. Default: unsupported. */
    suspend fun getBadges(): Result<UserBadgePage> =
        Result.failure(
            UnsupportedOperationException("Source '$sourceId' does not expose the badge catalog"),
        )

    /**
     * Flag one user's profile, using a flag id the server itself offered.
     *
     * [flagTypeId] must come from `UserProfile.availableProfileFlagIds` — that list is the
     * server's own permission answer, so the app never guesses a flag a site would reject.
     * [confirmed] is only meaningful for the `illegal` flag (Discourse requires the literal
     * `"true"`); other flags ignore it. Sources without a user-report endpoint keep the
     * default failure, which is what hides the affordance.
     */
    suspend fun reportProfile(
        username: String,
        flagTypeId: Int,
        message: String? = null,
        confirmed: Boolean = false,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose user reporting"),
    )

    /** Users following [username] (followers). Default: unsupported. */
    suspend fun getFollowers(username: String, page: Int = 0): Result<FollowListPage> =
        Result.failure(
            UnsupportedOperationException("Source '$sourceId' does not expose follower lists"),
        )

    /** Users [username] follows. Default: unsupported. */
    suspend fun getFollowing(username: String, page: Int = 0): Result<FollowListPage> =
        Result.failure(
            UnsupportedOperationException("Source '$sourceId' does not expose following lists"),
        )

    /**
     * The first-page request for one extra history slice, or `null` when this source cannot
     * serve that slice.
     *
     * The connector owns the request shape (page size, fingerprint, cursor vs page) because it
     * is the only layer that knows the endpoint. The adapter only re-anchors it
     * (`request.copy(anchor = After(token))`) and never builds a page number or cursor itself.
     * A `null` answer is what hides the chip: the page never renders a slice the connector
     * cannot page.
     */
    fun historyRequest(slice: UserHistorySlice, username: String): PageRequest? = null

    /**
     * One page of [slice]. Every row is a real server row; a slice the endpoint cannot fill
     * reports an empty page, never a synthesised one. Default: unsupported.
     */
    suspend fun getHistory(
        slice: UserHistorySlice,
        username: String,
        request: PageRequest,
    ): Result<Page<UserActionItem>> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose user history slices"),
    )

    /**
     * Posts the signed-in user submitted that are still waiting in the moderation queue.
     *
     * Only the owner (or staff) can list these; a source without a review queue keeps the
     * default failure instead of answering an empty list that looks like "nothing pending".
     */
    suspend fun getPendingPosts(username: String): Result<List<PendingPost>> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not expose pending posts"),
    )

    /**
     * Withdraw one queued post by its reviewable id.
     *
     * "Already reviewed/withdrawn" is a success for the caller's intent, so a connector that
     * gets a 404 must return success rather than an error.
     */
    suspend fun withdrawPendingPost(reviewableId: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' cannot withdraw pending posts"),
    )
}

/**
 * Invite links of the authenticated user: list pending links, create one and revoke one.
 * Sources without an invite system simply do not register this connector.
 */
interface InviteConnector : SourceConnector {
    /** Pending invite links/emails addressed to the current user. */
    suspend fun list(): Result<List<InviteLink>>

    /** Create an invite. `email = null` creates a reusable link instead of an email invite. */
    suspend fun create(
        email: String? = null,
        maxRedemptions: Int? = null,
        expiresAt: Instant? = null,
    ): Result<InviteLink>

    suspend fun revoke(id: String): Result<Unit>
}

/** Server drafts (list/save/get/delete) with optimistic-lock sequences. */
interface DraftConnector : SourceConnector {
    /**
     * `true` when [saveDraft] honours `force` and overwrites a conflicting server draft.
     *
     * A source without a force flag cannot resolve a conflict by keeping the local text;
     * the composer then offers only the server version.
     */
    val supportsForceSave: Boolean get() = false

    /**
     * Server draft key for a composer target, or `null` when this connector has no such key.
     *
     * The key is the source's own routing string (`thread:new:{channelId}` for Discourse);
     * callers must not derive it from the target id themselves.
     */
    fun composerDraftKey(targetKind: PostDraftTargetKind, targetId: String): String? = null

    suspend fun getDrafts(offset: Int = 0, limit: Int = 20): Result<List<RemoteDraft>>

    /** One draft; `null` when the server has no draft for [key]. */
    suspend fun getDraft(key: String): Result<RemoteDraft?>

    /** Save and return the new sequence; [force] overwrites a conflicting server draft. */
    suspend fun saveDraft(key: String, data: String, sequence: Int = 0, force: Boolean = false): Result<RemoteDraftSaveResult>

    suspend fun deleteDraft(key: String, sequence: Int = 0): Result<Unit>
}

/** Post moderation/actions: like, unlike, report, flag reasons, delete, recover and edit. */
interface PostActionConnector : SourceConnector {
    /**
     * Like one post inside [topicId].
     *
     * The topic id is required because some protocols address a like by the pair
     * (thread, post) and cannot derive one from the other: Tieba's `opAgree` sends both
     * `thread_id` and `post_id` and switches `obj_type` between topic (3) and floor (1).
     */
    suspend fun like(topicId: String, postId: String): Result<Unit>

    suspend fun unlike(topicId: String, postId: String): Result<Unit>

    /**
     * Like one 楼中楼 (sub-post) inside [topicId].
     *
     * A separate entry point because the wire objects differ: Tieba's `opAgree` switches
     * `obj_type` to 2 for a sub-post, and a connector that only knows floors must not
     * forward this to [like] and agree the parent floor instead.
     */
    suspend fun likeNested(topicId: String, postId: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support liking a nested reply"),
    )

    /** Withdraw the like on one 楼中楼. */
    suspend fun unlikeNested(topicId: String, postId: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support unliking a nested reply"),
    )

    suspend fun flagReasons(): Result<List<PostFlagReason>>

    suspend fun report(request: PostReport): Result<Unit>

    suspend fun deletePost(postId: String): Result<Unit>

    /**
     * Delete **one's own** post, carrying the parent topic's context.
     *
     * Some protocols cannot address a delete by post id alone: Tieba's
     * `bawu/delpost` needs `fid`/`word`/`z`/`pid` and `delete_my_post=1`, and the
     * thread itself goes through `bawu/delthread` with `delete_my_thread=1`.
     * [isOriginalPost] is the adapter's own knowledge (the presented `op-<topic>`
     * row) because a thread delete and a floor delete are different requests.
     *
     * Defaults to [deletePost] for sources that address a post globally.
     */
    suspend fun deleteOwnPost(
        topicId: String,
        postId: String,
        isOriginalPost: Boolean,
        channelId: String?,
        channelName: String?,
    ): Result<Unit> = deletePost(postId)

    suspend fun recoverPost(postId: String): Result<Unit>

    /**
     * Replace one's own post body with [raw] (the source's own composer syntax).
     *
     * A source with no edit endpoint must keep this failure: the reader only renders
     * 编辑 for a source that advertises `supportsPostEditing`, and a success here would
     * claim the server stored something it never received.
     */
    suspend fun editPost(postId: String, raw: String): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support editing a post"),
    )
}

/** Upload follow-up actions (resolve `upload://` short URLs to real URLs). */
interface UploadConnector : SourceConnector {
    suspend fun lookupUrls(shortUrls: List<String>): Result<List<UploadAsset>>
}

/**
 * Poll voting for a post that carries a server-side poll.
 *
 * Discourse (`plugins/poll`) exposes the poll inline on the post payload and votes through
 * `PUT /polls/vote` (`post_id`, `poll_name`, `options[]`) / `DELETE /polls/vote`. The
 * returned [Poll] is the server's fresh aggregate (votes/percent), so a caller never has to
 * compute results locally.
 */
interface PollVotingConnector : SourceConnector {
    suspend fun vote(
        topicId: String,
        postId: String,
        pollName: String,
        optionIds: List<String>,
    ): Result<Poll>

    suspend fun removeVote(topicId: String, postId: String, pollName: String): Result<Poll>
}

/** One post's reaction state after a toggle, exactly as the server reported it. */
data class PostReactionState(
    val reactions: List<PostReaction> = emptyList(),
    val currentReaction: String? = null,
)

/**
 * Emoji reaction palette on posts (`discourse-reactions`).
 *
 * The palette itself is discovered from the topic payload (`topic_view.valid_reactions`); this
 * connector only toggles one reaction and reports the server's aggregate back.
 */
interface PostReactionConnector : SourceConnector {
    suspend fun toggleReaction(topicId: String, postId: String, reaction: String): Result<PostReactionState>

    /**
     * Readers who gave each reaction on [postId] (`GET
     * /discourse-reactions/posts/{postId}/reactions-users.json`).
     *
     * Each group carries the server's real `count` plus a page of readers; `users` can be
     * shorter than `count`, so the UI prints the count and does not claim the list is complete.
     * Default: unsupported — a site without the route keeps an honest failure.
     */
    suspend fun reactionUsers(
        topicId: String,
        postId: String,
    ): Result<List<PostReactionUsersGroup>> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' cannot list reaction users"),
    )
}

/** One reader in a reaction group. */
data class PostReactionUser(
    val id: Long = 0,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** One reaction id, its server count and the readers the endpoint returned for it. */
data class PostReactionUsersGroup(
    val id: String,
    val count: Long = 0,
    val users: List<PostReactionUser> = emptyList(),
)

/** Accepted-answer marking on Q&A topics (`discourse-solved`). */
interface SolvedConnector : SourceConnector {
    suspend fun acceptAnswer(topicId: String, postId: String): Result<Unit>

    suspend fun unacceptAnswer(topicId: String, postId: String): Result<Unit>
}

/**
 * `discourse-assign` (`PUT /assign/assign`, `PUT /assign/unassign`).
 *
 * Gated twice by the plugin itself: the route 404s when the plugin is absent, and
 * `ensure_assign_allowed` rejects a reader without `can_assign?`. Both reach the caller as a
 * failed `Result`, so a 404 can be reported as "站点未启用指派" instead of an empty success.
 */
interface AssignConnector : SourceConnector {
    /** 认领：指派给当前登录用户（`PUT /assign/claim/{topic_id}`）。 */
    suspend fun claimTopic(topicId: String): Result<Unit>

    suspend fun assignTopic(topicId: String, username: String): Result<Unit>

    suspend fun assignTopicToGroup(topicId: String, groupName: String): Result<Unit>

    suspend fun unassignTopic(topicId: String): Result<Unit>
}

/**
 * `discourse-policy` (`PUT /policy/accept`, `PUT /policy/unaccept`).
 *
 * The controller answers 404 when the plugin or `SiteSetting.policy_enabled` is off, and
 * `render_json_error` when the reader's groups are not in the policy — both become failures.
 */
interface PolicyConnector : SourceConnector {
    suspend fun accept(postId: String): Result<Unit>

    suspend fun revoke(postId: String): Result<Unit>
}

interface SubCommentConnector : SourceConnector {
    /**
     * 一页楼中楼。
     *
     * 返回的 [SubCommentPage.hasMore] 必须来自 source 自己的分页信号（Tieba:
     * `data.page.current_page < total_page`），而不是“条数是否等于页大小”。
     */
    suspend fun getSubComments(
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage>
}

interface ReactionConnector : SourceConnector {
    suspend fun upvote(topicId: String, targetPostId: String): Result<Unit>
    /** Downvote / 点踩 a topic or post. Default: unsupported. */
    suspend fun downvote(topicId: String, targetPostId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support downvote"))

    /**
     * Feed / 推荐流「不感兴趣」(e.g. Tieba submitDislike).
     * [reasonIds] / [extra] are platform-opaque CSV strings; empty is valid (generic dislike).
     */
    suspend fun submitNotInterested(
        topicId: String,
        channelId: String? = null,
        reasonIds: String = "",
        extra: String = "",
        clickTimeMs: Long = 0L,
    ): Result<String> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support not-interested"))
}

/**
 * User follow / unfollow and lightweight profile for relation UI.
 * Portrait-based sources (Tieba) resolve portrait from [userId] internally.
 */
interface UserRelationConnector : SourceConnector {
    suspend fun getProfile(userId: String): Result<UserRelationProfile>
    suspend fun follow(userId: String): Result<String>
    suspend fun unfollow(userId: String): Result<String>

    /** Update the currently authenticated user's profile. Default: unsupported. */
    suspend fun updateProfile(request: ProfileEditRequest): Result<String> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support profile edit"))

    /**
     * Upload a new avatar/portrait for the currently authenticated user.
     * [bytes] are raw image bytes (PNG/JPEG/GIF/WebP); network multipart stays in data layer.
     * Default: unsupported.
     */
    suspend fun uploadPortrait(
        fileName: String,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
    ): Result<String> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' does not support portrait upload"))
}

/**
 * Editable profile fields for sources that support self-profile modification.
 * [sex]: 0 unknown / 1 male / 2 female (Tieba convention).
 * [birthdayTimeSec]: unix seconds; 0 means leave/unset.
 */
data class ProfileEditRequest(
    val nickName: String,
    val intro: String,
    val sex: Int = 0,
    val birthdayTimeSec: Long = 0L,
    val birthdayShowStatus: Boolean = false,
)

data class UserRelationProfile(
    val userId: String,
    val name: String,
    val avatar: String? = null,
    val intro: String? = null,
    val isFollowing: Boolean = false,
    val fansCount: Long? = null,
    val followCount: Long? = null,
    val sex: Int? = null,
    val birthdayTimeSec: Long? = null,
    val birthdayShowStatus: Boolean? = null,
)

interface PostingConnector : SourceConnector {
    suspend fun createThread(channelId: String, draft: PostDraft): PostResult
    suspend fun createReply(topicId: String, draft: PostDraft): PostResult
}

/**
 * Optional posting capability: the connector uploads attachments itself and can report
 * real byte progress while it does. Connectors that cannot measure bytes simply do not
 * implement this interface; callers then keep the honest indeterminate state.
 */
interface ProgressAwarePostingConnector : PostingConnector {
    suspend fun createThread(
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult

    suspend fun createReply(
        topicId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult = createReply(topicId, draft)
}

/**
 * Outcome of re-checking a stored credential against the server that issued it.
 *
 * [Unsupported] is deliberately distinct from [Rejected]: only a source that can answer
 * "who is this credential" may declare a credential dead. A source without such a probe
 * leaves the account untouched instead of accusing it of expiry.
 */
sealed interface CredentialCheck {
    data object Valid : CredentialCheck
    data class Rejected(val message: String) : CredentialCheck
    data object Unsupported : CredentialCheck
}

interface LoginConnector : SourceConnector {
    val strategy: LoginStrategy
    suspend fun login(inputs: Map<String, String>): Account

    /**
     * Declares that [revoke] really calls the server.
     *
     * The account sheet renders 在本站注销 only for sources that set this, so a source without a
     * revoke route never shows a button that could only fail.
     */
    val supportsRevoke: Boolean get() = false

    /**
     * Invalidates the credential on the server (not just on this device).
     *
     * The default fails loudly: a sign-out path must never report "revoked on the site" without a
     * request that the site answered. Implementations throw on transport errors and return
     * success only for the server's own confirmation.
     */
    suspend fun revoke(account: Account): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' cannot revoke a credential"),
    )

    /**
     * Confirms that [account]'s stored credential still resolves to somebody.
     *
     * A network failure is **not** a rejection: implementations let the HTTP layer throw and the
     * caller turns that into a plain failure, so a dead tunnel never marks a working account
     * expired. [CredentialCheck.Unsupported] is the honest default; the three real connectors
     * override it with their documented "who am I" call (NMB
     * `Member/User/Cookie/index.html`, Discourse `session/current.json`, Tieba `mo/q/newmoindex`).
     */
    suspend fun verify(account: Account): CredentialCheck = CredentialCheck.Unsupported
}

/**
 * Single capability lookup boundary. Features route by source id and never depend on a concrete
 * source implementation.
 */
interface ConnectorRegistry {
    fun source(sourceId: String): Source?
    fun search(sourceId: String): ForumSearchConnector?
    fun userContent(sourceId: String): UserContentConnector?
    fun posting(sourceId: String): PostingConnector?
    fun login(sourceId: String): LoginConnector?
    fun subComments(sourceId: String): SubCommentConnector?
    fun reactions(sourceId: String): ReactionConnector?
    fun userRelation(sourceId: String): UserRelationConnector?
    fun forumDetail(sourceId: String): ForumDetailConnector?
    fun topicHub(sourceId: String): TopicHubConnector?
    fun report(sourceId: String): ReportConnector?

    /** Real forum follow/unfollow connector; default null keeps unsupported sources honest. */
    fun channelFollow(sourceId: String): ChannelFollowConnector? = null

    /** Read-only forum rules; null hides the 版规 entry. */
    fun forumRules(sourceId: String): ForumRuleConnector? = null

    /** Forum topic list with the source's own sort/classify axes; null hides the chips. */
    fun channelTopics(sourceId: String): ChannelTopicsConnector? = null

    /** Per-forum check-in; null hides 签到 and 一键签到. */
    fun channelSign(sourceId: String): ChannelSignConnector? = null

    /** Per-forum subscription level; null hides the bell sheet. */
    fun channelNotifyLevel(sourceId: String): ChannelNotifyLevelConnector? = null

    /** Forum staff roster; null hides 吧务. */
    fun channelRoster(sourceId: String): ChannelRosterConnector? = null
    fun channelHistory(sourceId: String): ChannelHistoryConnector? = null

    // Optional capability lookups default to null so lightweight catalogs only implement what
    // they wire; SourceConformance still requires a connector for every advertised capability.
    fun feed(sourceId: String): FeedConnector? = null
    fun topicStream(sourceId: String): TopicStreamConnector? = null
    fun pollVoting(sourceId: String): PollVotingConnector? = null
    fun postReactions(sourceId: String): PostReactionConnector? = null
    fun solved(sourceId: String): SolvedConnector? = null
    fun topicTracking(sourceId: String): TopicTrackingConnector? = null
    fun notifications(sourceId: String): NotificationConnector? = null
    fun bookmarks(sourceId: String): BookmarkConnector? = null
    fun userProfile(sourceId: String): UserProfileConnector? = null
    fun invites(sourceId: String): InviteConnector? = null
    fun drafts(sourceId: String): DraftConnector? = null
    fun postActions(sourceId: String): PostActionConnector? = null
    fun uploads(sourceId: String): UploadConnector? = null
    fun chat(sourceId: String): ChatConnector? = null
    fun privateMessages(sourceId: String): PrivateMessageConnector? = null

    // Optional plugin connectors: a site either has the plugin or it does not, so the
    // lookup stays nullable and the capability is what the reader gates on.
    fun boosts(sourceId: String): BoostConnector? = null
    fun postVoting(sourceId: String): PostVotingConnector? = null
    /** `discourse-topic-voting` upvote on the topic itself; null when the plugin is absent. */
    fun topicVote(sourceId: String): TopicVoteConnector? = null
    fun nestedThread(sourceId: String): NestedThreadConnector? = null

    /** `discourse-assign` 指派（插件路由 404 即未启用）。 */
    fun assign(sourceId: String): AssignConnector? = null

    /** `discourse-policy` 约定接受（插件路由 404 即未启用）。 */
    fun policy(sourceId: String): PolicyConnector? = null

    /** 话题内搜索（在一个话题里按关键词找楼层）。 */
    fun topicSearch(sourceId: String): TopicSearchConnector? = null

    /** 帖子编辑历史；null 时楼层菜单不出现「编辑历史」。 */
    fun postRevisions(sourceId: String): PostRevisionConnector? = null

    /** `discourse-ai` 话题摘要；null 时阅读工具里没有「AI 摘要」。 */
    fun topicSummary(sourceId: String): TopicSummaryConnector? = null

    /** MessageBus 实时频道；null 时页面不轮询，也不显示正在输入。 */
    fun topicLive(sourceId: String): TopicLiveConnector? = null

    /** 应用广场（`discourse-mini-app` 插件；插件缺失时没有连接器，能力保持 false）。 */
    fun miniApps(sourceId: String): MiniAppConnector? = null

    /** 第三方商城；只有真的开通了商城的来源才有连接器。 */
    fun store(sourceId: String): StoreConnector? = null

    /** 标签通知级别与员工身份；null 时标签页不画关注铃铛与悄悄话开关。 */
    fun tag(sourceId: String): TagConnector? = null
}

class DefaultConnectorRegistry(
    sources: Set<Source>,
    searchConnectors: Set<ForumSearchConnector> = emptySet(),
    userContentConnectors: Set<UserContentConnector> = emptySet(),
    postingConnectors: Set<PostingConnector> = emptySet(),
    loginConnectors: Set<LoginConnector> = emptySet(),
    subCommentConnectors: Set<SubCommentConnector> = emptySet(),
    reactionConnectors: Set<ReactionConnector> = emptySet(),
    userRelationConnectors: Set<UserRelationConnector> = emptySet(),
    forumDetailConnectors: Set<ForumDetailConnector> = emptySet(),
    topicHubConnectors: Set<TopicHubConnector> = emptySet(),
    reportConnectors: Set<ReportConnector> = emptySet(),
    channelFollowConnectors: Set<ChannelFollowConnector> = emptySet(),
    forumRuleConnectors: Set<ForumRuleConnector> = emptySet(),
    channelTopicsConnectors: Set<ChannelTopicsConnector> = emptySet(),
    channelSignConnectors: Set<ChannelSignConnector> = emptySet(),
    channelNotifyLevelConnectors: Set<ChannelNotifyLevelConnector> = emptySet(),
    channelRosterConnectors: Set<ChannelRosterConnector> = emptySet(),
    channelHistoryConnectors: Set<ChannelHistoryConnector> = emptySet(),
    feedConnectors: Set<FeedConnector> = emptySet(),
    topicStreamConnectors: Set<TopicStreamConnector> = emptySet(),
    topicTrackingConnectors: Set<TopicTrackingConnector> = emptySet(),
    notificationConnectors: Set<NotificationConnector> = emptySet(),
    bookmarkConnectors: Set<BookmarkConnector> = emptySet(),
    userProfileConnectors: Set<UserProfileConnector> = emptySet(),
    inviteConnectors: Set<InviteConnector> = emptySet(),
    draftConnectors: Set<DraftConnector> = emptySet(),
    postActionConnectors: Set<PostActionConnector> = emptySet(),
    uploadConnectors: Set<UploadConnector> = emptySet(),
    chatConnectors: Set<ChatConnector> = emptySet(),
    privateMessageConnectors: Set<PrivateMessageConnector> = emptySet(),
    boostConnectors: Set<BoostConnector> = emptySet(),
    postVotingConnectors: Set<PostVotingConnector> = emptySet(),
    topicVoteConnectors: Set<TopicVoteConnector> = emptySet(),
    nestedThreadConnectors: Set<NestedThreadConnector> = emptySet(),
    topicSearchConnectors: Set<TopicSearchConnector> = emptySet(),
    postRevisionConnectors: Set<PostRevisionConnector> = emptySet(),
    topicSummaryConnectors: Set<TopicSummaryConnector> = emptySet(),
    topicLiveConnectors: Set<TopicLiveConnector> = emptySet(),
    miniAppConnectors: Set<MiniAppConnector> = emptySet(),
    storeConnectors: Set<StoreConnector> = emptySet(),
    tagConnectors: Set<TagConnector> = emptySet(),
    assignConnectors: Set<AssignConnector> = emptySet(),
    policyConnectors: Set<PolicyConnector> = emptySet(),
) : ConnectorRegistry {
    private val sources = sources.uniqueBySourceId("source") { it.id }
    private val searches = searchConnectors.uniqueBySourceId("search") { it.sourceId }
    private val userContents = userContentConnectors.uniqueBySourceId("user content") { it.sourceId }
    private val postings = postingConnectors.uniqueBySourceId("posting") { it.sourceId }
    private val logins = loginConnectors.uniqueBySourceId("login") { it.sourceId }
    private val subComments = subCommentConnectors.uniqueBySourceId("sub-comment") { it.sourceId }
    private val reactions = reactionConnectors.uniqueBySourceId("reaction") { it.sourceId }
    private val userRelations = userRelationConnectors.uniqueBySourceId("user relation") { it.sourceId }
    private val forumDetails = forumDetailConnectors.uniqueBySourceId("forum detail") { it.sourceId }
    private val topicHubs = topicHubConnectors.uniqueBySourceId("topic hub") { it.sourceId }
    private val reports = reportConnectors.uniqueBySourceId("report") { it.sourceId }
    private val channelFollows =
        channelFollowConnectors.uniqueBySourceId("channel follow") { it.sourceId }
    private val forumRules =
        forumRuleConnectors.uniqueBySourceId("forum rules") { it.sourceId }
    private val channelTopics =
        channelTopicsConnectors.uniqueBySourceId("channel topics") { it.sourceId }
    private val channelSigns =
        channelSignConnectors.uniqueBySourceId("channel sign") { it.sourceId }
    private val channelNotifyLevels =
        channelNotifyLevelConnectors.uniqueBySourceId("channel notify level") { it.sourceId }
    private val channelRosters =
        channelRosterConnectors.uniqueBySourceId("channel roster") { it.sourceId }
    private val channelHistories =
        channelHistoryConnectors.uniqueBySourceId("channel history") { it.sourceId }
    private val feeds = feedConnectors.uniqueBySourceId("feed") { it.sourceId }
    private val topicStreams = topicStreamConnectors.uniqueBySourceId("topic stream") { it.sourceId }
    private val topicTrackings = topicTrackingConnectors.uniqueBySourceId("topic tracking") { it.sourceId }
    private val notifications = notificationConnectors.uniqueBySourceId("notification") { it.sourceId }
    private val bookmarks = bookmarkConnectors.uniqueBySourceId("bookmark") { it.sourceId }
    private val userProfiles = userProfileConnectors.uniqueBySourceId("user profile") { it.sourceId }
    private val inviteLinks = inviteConnectors.uniqueBySourceId("invite") { it.sourceId }
    private val drafts = draftConnectors.uniqueBySourceId("draft") { it.sourceId }
    private val postActions = postActionConnectors.uniqueBySourceId("post action") { it.sourceId }
    private val uploads = uploadConnectors.uniqueBySourceId("upload") { it.sourceId }
    private val chats = chatConnectors.uniqueBySourceId("chat") { it.sourceId }
    private val privateMessages =
        privateMessageConnectors.uniqueBySourceId("private message") { it.sourceId }
    private val boosts = boostConnectors.uniqueBySourceId("boost") { it.sourceId }
    private val postVotings = postVotingConnectors.uniqueBySourceId("post voting") { it.sourceId }
    private val topicVotes = topicVoteConnectors.uniqueBySourceId("topic vote") { it.sourceId }
    private val nestedThreads =
        nestedThreadConnectors.uniqueBySourceId("nested thread") { it.sourceId }
    private val topicSearches =
        topicSearchConnectors.uniqueBySourceId("topic search") { it.sourceId }
    private val postRevisionHistories =
        postRevisionConnectors.uniqueBySourceId("post revision") { it.sourceId }
    private val topicSummaries =
        topicSummaryConnectors.uniqueBySourceId("topic summary") { it.sourceId }
    private val topicLives =
        topicLiveConnectors.uniqueBySourceId("topic live") { it.sourceId }
    private val miniApps = miniAppConnectors.uniqueBySourceId("mini app") { it.sourceId }
    private val stores = storeConnectors.uniqueBySourceId("store") { it.sourceId }
    private val tags = tagConnectors.uniqueBySourceId("tag") { it.sourceId }
    private val assigns = assignConnectors.uniqueBySourceId("assign") { it.sourceId }
    private val policies = policyConnectors.uniqueBySourceId("policy") { it.sourceId }

    override fun source(sourceId: String): Source? = sources[sourceId]
    override fun search(sourceId: String): ForumSearchConnector? = searches[sourceId]
    override fun userContent(sourceId: String): UserContentConnector? = userContents[sourceId]
    override fun posting(sourceId: String): PostingConnector? = postings[sourceId]
    override fun login(sourceId: String): LoginConnector? = logins[sourceId]
    override fun subComments(sourceId: String): SubCommentConnector? = subComments[sourceId]
    override fun reactions(sourceId: String): ReactionConnector? = reactions[sourceId]
    override fun userRelation(sourceId: String): UserRelationConnector? = userRelations[sourceId]
    override fun forumDetail(sourceId: String): ForumDetailConnector? = forumDetails[sourceId]
    override fun topicHub(sourceId: String): TopicHubConnector? = topicHubs[sourceId]
    override fun report(sourceId: String): ReportConnector? = reports[sourceId]
    override fun channelFollow(sourceId: String): ChannelFollowConnector? = channelFollows[sourceId]
    override fun forumRules(sourceId: String): ForumRuleConnector? = forumRules[sourceId]
    override fun channelTopics(sourceId: String): ChannelTopicsConnector? = channelTopics[sourceId]
    override fun channelSign(sourceId: String): ChannelSignConnector? = channelSigns[sourceId]
    override fun channelNotifyLevel(sourceId: String): ChannelNotifyLevelConnector? =
        channelNotifyLevels[sourceId]
    override fun channelRoster(sourceId: String): ChannelRosterConnector? = channelRosters[sourceId]
    override fun channelHistory(sourceId: String): ChannelHistoryConnector? = channelHistories[sourceId]
    override fun feed(sourceId: String): FeedConnector? = feeds[sourceId]
    override fun topicStream(sourceId: String): TopicStreamConnector? = topicStreams[sourceId]
    override fun topicTracking(sourceId: String): TopicTrackingConnector? = topicTrackings[sourceId]
    override fun notifications(sourceId: String): NotificationConnector? = notifications[sourceId]
    override fun bookmarks(sourceId: String): BookmarkConnector? = bookmarks[sourceId]
    override fun userProfile(sourceId: String): UserProfileConnector? = userProfiles[sourceId]
    override fun invites(sourceId: String): InviteConnector? = inviteLinks[sourceId]
    override fun drafts(sourceId: String): DraftConnector? = drafts[sourceId]
    override fun postActions(sourceId: String): PostActionConnector? = postActions[sourceId]
    override fun uploads(sourceId: String): UploadConnector? = uploads[sourceId]
    override fun chat(sourceId: String): ChatConnector? = chats[sourceId]
    override fun privateMessages(sourceId: String): PrivateMessageConnector? =
        privateMessages[sourceId]
    override fun boosts(sourceId: String): BoostConnector? = boosts[sourceId]
    override fun postVoting(sourceId: String): PostVotingConnector? = postVotings[sourceId]
    override fun topicVote(sourceId: String): TopicVoteConnector? = topicVotes[sourceId]
    override fun nestedThread(sourceId: String): NestedThreadConnector? = nestedThreads[sourceId]
    override fun topicSearch(sourceId: String): TopicSearchConnector? = topicSearches[sourceId]
    override fun postRevisions(sourceId: String): PostRevisionConnector? =
        postRevisionHistories[sourceId]
    override fun topicSummary(sourceId: String): TopicSummaryConnector? = topicSummaries[sourceId]
    override fun topicLive(sourceId: String): TopicLiveConnector? = topicLives[sourceId]
    override fun miniApps(sourceId: String): MiniAppConnector? = miniApps[sourceId]
    override fun store(sourceId: String): StoreConnector? = stores[sourceId]
    override fun tag(sourceId: String): TagConnector? = tags[sourceId]
    override fun assign(sourceId: String): AssignConnector? = assigns[sourceId]
    override fun policy(sourceId: String): PolicyConnector? = policies[sourceId]
}

private inline fun <T> Set<T>.uniqueBySourceId(
    capability: String,
    sourceId: (T) -> String,
): Map<String, T> = associateBy(sourceId).also { indexed ->
    require(indexed.size == size) { "Duplicate $capability connector source id" }
}
