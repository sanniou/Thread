package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.PostIdentityV2
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import ai.saniou.thread.v2.dialect.threadDialectV2
import androidx.compose.runtime.Immutable

/** Thread header block above the stream (T4). */
@Immutable
data class ThreadHeaderV2(
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val accent: ThreadSourceV2,
    /** Board id — what a channel-scoped block rule names. Never the display name. */
    val channelId: String = "",
    val channelName: String = "",
    val title: String = "",
    val authorName: String = "",
    val replyCount: Long = 0,
    val viewCount: Long? = null,
    val lastReplyLabel: String? = null,
    val tags: List<String> = emptyList(),
    val locked: Boolean = false,
    val subscribed: Boolean = false,
    val variant: ThreadVariantV2 = ThreadVariantV2.Discussion,
    val link: String = "",
    /** Seeded from the route: PM topics expose the participant sheet. */
    val privateMessage: Boolean = false,
    /** `discourse-assign` state; `null` when the source has no assignment data for this topic. */
    val assignment: ThreadAssignmentV2? = null,
    /**
     * The reader's own subscription level for this topic, when the server reported one.
     *
     * `null` means the payload carried no `notification_level` — either the site has no
     * tracking plugin or this reader has never interacted with the topic. The 关注 sheet
     * treats it as [ThreadWatchLevelV2.Regular] for display only; it never writes a level
     * the reader did not pick.
     */
    val watchLevel: ThreadWatchLevelV2? = null,
    /**
     * Topic-level upvote (`discourse-topic-voting`); `null` when the payload carried no
     * topic-vote fields, so no button and no count are invented.
     */
    val topicVote: ThreadTopicVoteV2? = null,
)

/**
 * Server subscription level of one topic, in presentation form.
 *
 * Mirrors `TopicNotificationLevel` so the page never imports the domain enum; [wire] maps
 * back to it when the store sends the change.
 */
enum class ThreadWatchLevelV2(val wire: Int, val label: String, val summary: String) {
    Muted(0, "已静音", "不再提醒，话题不出现在未读里"),
    Regular(1, "常规", "有新回复时按默认规则提醒"),
    Tracking(2, "已关注", "有新回复时提醒，未读会保留"),
    Watching(3, "已关注并提醒", "每条新回复都会提醒"),
    WatchingFirstPost(4, "仅提醒首帖", "只有楼主更新时提醒"),
}

/**
 * One topic's assignment, already reduced to what the header renders.
 *
 * [canAssign] is the server's `can_assign` for this reader; the header shows no control without
 * it, so a site without the plugin (or a reader without the right) never sees a dead entry.
 */
@Immutable
data class ThreadAssignmentV2(
    val canAssign: Boolean = false,
    val assignedTo: String? = null,
    val assignedToGroup: String? = null,
    val note: String? = null,
) {
    val isAssigned: Boolean get() = !assignedTo.isNullOrBlank() || !assignedToGroup.isNullOrBlank()
}

/** Which paging action is in flight. */
enum class ThreadPageLoadV2 { Refresh, Next, Previous, Jump }

/** A failed page inserted in the stream at its position (spec T4 states). */
@Immutable
data class ThreadPageErrorV2(val page: Int, val message: String)

/**
 * A failed post-window edge. [earlier] selects which end of the loaded range failed so the
 * page can show the retry row where the gap is; the loaded header and posts are untouched.
 */
@Immutable
data class ThreadWindowErrorV2(val earlier: Boolean, val message: String)

/**
 * One scroll request. [nonce] makes a repeated request for the same post observable to
 * `LaunchedEffect`, so prepending an earlier window can restore the reader's anchor even when
 * the anchor id did not change.
 */
@Immutable
data class ThreadScrollV2(
    val postId: String,
    val nonce: Int,
    val highlight: Boolean = true,
)

/**
 * The single immutable state of the v2 thread page.
 *
 * Transitions live in [ThreadReducerV2]. Paging is explicit (`nextToken`/
 * `previousToken`, `pageIndex`, `hasPrevious`/`hasNext`) so first-unread, reverse
 * and prepend-anchor rules are plain data and can be tested without a Paging 3
 * harness.
 */
/** The stored bookmark floor plus the newest loaded floor, for the 更新收藏 strip. */
@Immutable
data class BookmarkUpdateOfferV2(
    val bookmarkId: String,
    val storedFloor: Long,
    val newestFloor: Long,
)

@Immutable
data class ThreadStateV2(
    val header: ThreadHeaderV2? = null,
    val dialect: ThreadDialectV2 = ThreadDialectV2.Default,
    val posts: List<ThreadPostV2> = emptyList(),
    val phase: ThreadPhaseV2 = ThreadPhaseV2.Loading,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val offline: Boolean = false,
    val nextToken: PageToken? = null,
    val previousToken: PageToken? = null,
    val totalItems: Long? = null,
    val totalPages: Int? = null,
    val pageIndex: Int? = null,
    val jumpCapability: JumpCapability? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val loadingPage: ThreadPageLoadV2? = null,
    val pageErrors: List<ThreadPageErrorV2> = emptyList(),
    val anchorPostId: String? = null,
    val firstUnreadPostId: String? = null,
    val focusPostId: String? = null,
    val highlightPostId: String? = null,
    val pendingFocusFloor: Long? = null,
    /**
     * Replies the current window carried but the reader's own block rules hid.
     *
     * Non-zero means the floor numbering has a gap the reader created, so the page
     * says how many were hidden instead of leaving a silent jump.
     */
    val blockedCount: Int = 0,
    /**
     * Floor the route asked for (a floor bookmark, a resumed history row).
     *
     * The store consumes it on start: the first read is a jump, not a page-1
     * refresh, so the reader lands where the route pointed. It is never cleared by
     * a page load — [pendingFocusFloor] is the transient focus request, this is the
     * route's own identity.
     */
    val initialFloor: Long? = null,
    /** Post the route asked for, when the saved row knew the post but not the floor. */
    val initialPostId: String? = null,
    /** Bookmark this open came from; null when the thread was not opened from one. */
    val bookmarkId: String? = null,
    /** Floor that bookmark stores, so the reader can offer 更新收藏. */
    val bookmarkFloor: Long? = null,
    /**
     * 更新收藏 offer: the stored floor is behind the newest one.
     *
     * Set by the reducer from real loaded posts; null when there is nothing to
     * update (no bookmark, no floor, or the stored floor is already the newest).
     */
    val bookmarkUpdate: BookmarkUpdateOfferV2? = null,
    val poOnly: Boolean = false,
    val reverse: Boolean = false,
    val nestedVisible: Boolean = true,
    /** 平铺 / 树形；树形只在 [ThreadDialectV2.supportsNestedTree] 的来源上可选。 */
    val viewMode: ThreadViewModeV2 = ThreadViewModeV2.Flat,
    /**
     * VS Code-style source mode: raw post bodies with line numbers, an editor tab,
     * an activity strip and a status bar (desktop reading chrome, reference
     * `vscode_theme.dart` / `vscode_workbench_chrome.dart`).
     */
    val sourceMode: Boolean = false,
    /** 树形流的根、子回复页与祖先链；平铺时保持为空。 */
    val nestedTree: NestedTreeStateV2 = NestedTreeStateV2(),
    /** 本主题内搜索的草稿与结果页。 */
    val topicSearch: TopicSearchStateV2 = TopicSearchStateV2(),
    val expandedNested: Set<String> = emptySet(),
    /**
     * 楼中楼分页状态，按父帖 id 索引。
     *
     * 值为 `null` 表示只显示预览（还没向服务端要过更多）；有值说明这个父帖的楼中楼是
     * 真的从服务端分页读回来的。游标是适配器私有的不透明字符串，reducer 只原样保存。
     */
    val nestedPages: Map<String, NestedRepliesStateV2> = emptyMap(),
    val expandedBodies: Set<String> = emptySet(),
    val composer: ComposerStateV2 = ComposerStateV2(),
    val menuPostId: String? = null,
    val deleteTargetPostId: String? = null,
    /** Floors with a 恢复 request in flight; the menu disables a second one. */
    val recoveringPostIds: Set<String> = emptySet(),
    val jumpDialogOpen: Boolean = false,
    /** 关注级别 sheet 是否打开；只有 [ThreadDialectV2.supportsTracking] 的来源可打开。 */
    val watchSheetOpen: Boolean = false,
    /** 正在提交的关注级别（null 表示空闲）；sheet 用它禁用重复点击。 */
    val watchPending: ThreadWatchLevelV2? = null,
    val jumpInput: String = "",
    val jumpError: String? = null,
    val readPostIds: Set<String> = emptySet(),
    /**
     * 相关话题 the last topic read carried.
     *
     * Kept across floor windows: an appended window cannot carry them, so clearing them per
     * page would make the footer flicker away as the reader scrolls.
     */
    val suggestedTopics: List<ThreadSuggestedTopicV2> = emptyList(),
    /** Full server post-id stream when the source exposes post windows; empty for page sources. */
    val stream: List<String> = emptyList(),
    /** Highest post number the server reported for this topic (0 when unknown). */
    val highestFloor: Long = 0,
    /** Reaction ids the site offers (`valid_reactions`); empty hides the palette. */
    val availableReactions: List<String> = emptyList(),
    /** Post whose reaction palette is open (`null` = closed); a long-press on the like opens it. */
    val reactionPalettePostId: String? = null,
    /** Who-reacted panel of one post, loaded on demand. */
    val reactionUsers: ThreadReactionUsersStateV2 = ThreadReactionUsersStateV2(),
    /** Topic upvote voter list; empty/closed when the reader never opened it. */
    val topicVoters: ThreadTopicVotersStateV2 = ThreadTopicVotersStateV2(),
    /** Q&A answer voter panel (`GET /post_voting/voters`). */
    val qaVoters: ThreadQaVotersStateV2 = ThreadQaVotersStateV2(),
    /** Q&A answer comments (`discourse-post-voting`), expanded per answer. */
    val qaComments: ThreadQaCommentsStateV2 = ThreadQaCommentsStateV2(),
    /** Poll selections per post, before the vote is submitted. */
    val pollSelections: Map<String, Set<String>> = emptyMap(),
    /** Posts whose poll vote is in flight. */
    val pollSubmitting: Set<String> = emptySet(),
    /** Answer order of a Q&A topic; ignored unless [isQa] and the dialect allows it. */
    val voteOrder: ThreadOrderV2 = ThreadOrderV2.Votes,
    /** The topic payload reported `is_post_voting` (a topic window is the only carrier). */
    val isQa: Boolean = false,
    /** A failed earlier/later window, shown as a retry row at that edge. */
    val windowError: ThreadWindowErrorV2? = null,
    /**
     * Boost composer state. `open == false` when the sheet is closed; the draft lives here so
     * closing and reopening the sheet for the same post keeps what the reader typed.
     */
    val boostComposer: BoostComposerV2 = BoostComposerV2(),
    /** Boost whose action menu is open (`null` = none). */
    val boostMenuId: String? = null,
    /** Boost awaiting a delete confirmation. */
    val boostDeleteTarget: BoostRefV2? = null,
    /** Boost whose flag sheet is open. */
    val boostFlagTarget: BoostRefV2? = null,
    /** True while a boost flag is in flight; the sheet keeps the reader's choice visible. */
    val boostFlagSending: Boolean = false,
    /**
     * The site's own flag reasons for the open boost flag sheet.
     *
     * Loaded on demand by the store when [boostFlagTarget] opens, because `flag_type_id`
     * refers to these ids and the sheet must never invent one. Empty while loading.
     */
    val boostFlagReasons: List<ReportReasonV2> = emptyList(),
    /** True while the flag reasons for [boostFlagTarget] are being fetched. */
    val boostFlagReasonsLoading: Boolean = false,
    /**
     * The server's own message for a failed boost flag.
     *
     * Kept on the state (not only in a toast) because the flag sheet stays open on failure:
     * the reader picked a reason and typed an explanation, and losing both to a transient
     * network error would be worse than the error itself.
     */
    val boostFlagError: String? = null,
    /** Boost ids whose delete is in flight (the row shows a disabled action, not a phantom). */
    val boostDeleting: Set<String> = emptySet(),
    /** Last scroll request; drives the page's `LaunchedEffect` scroll. */
    val scrollRequest: ThreadScrollV2? = null,
    /** True when the loaded page came from a real server post window. */
    val serverWindows: Boolean = false,
) {
    val variant: ThreadVariantV2 get() = header?.variant ?: ThreadVariantV2.Discussion
    val isLocked: Boolean get() = header?.locked == true
    val canCompose: Boolean get() = dialect.supportsComposer && !isLocked && header != null
    val isInitialLoading: Boolean get() = phase == ThreadPhaseV2.Loading && posts.isEmpty()

    /** Marker appended when the reader flips the floor order (spec `thread.descending`). */
    val reverseMarker: String? get() = if (reverse) "以下为最新回复" else null

    val identity: PostIdentityV2 get() = dialect.identity

    /** `#12` / `No.12` / `12 楼` chip for a post, or null for the OP on floor sources. */
    fun identityLabel(post: ThreadPostV2): String? {
        val floor = post.floor ?: return null
        return when (dialect.identity) {
            // The OP already carries the `楼主` badge; a second identity chip would duplicate it.
            PostIdentityV2.Floor -> if (post.kind == PostKindV2.Original) null else "#$floor"
            PostIdentityV2.PostNumber -> "#$floor"
            PostIdentityV2.ThreadNo -> "No.$floor"
        }
    }

    fun post(id: String): ThreadPostV2? = posts.firstOrNull { it.id == id }

    /** Nested replies after applying preview count and dialect depth cap. */
    fun visibleNested(post: ThreadPostV2): List<ThreadNestedReplyV2> {
        if (!nestedVisible || !dialect.showsNestedReplies) return emptyList()
        val loaded = nestedPages[post.id]
        // A server page replaces the preview: the preview is only the first page's head, so
        // concatenating them would duplicate rows and break floor order.
        if (loaded != null && loaded.replies.isNotEmpty()) {
            return loaded.replies.filter { it.depth <= dialect.maxNestingDepth }
        }
        val limit = if (post.id in expandedNested) Int.MAX_VALUE else NESTED_PREVIEW_COUNT
        return post.nestedReplies
            .asSequence()
            .filter { it.depth <= dialect.maxNestingDepth }
            .take(limit)
            .toList()
    }

    /** Server-loaded 楼中楼 page state for [postId], or null when only the preview exists. */
    fun nestedPage(postId: String): NestedRepliesStateV2? = nestedPages[postId]

    /** True while the first 楼中楼 page for [postId] is in flight. */
    fun nestedLoading(postId: String): Boolean = nestedPages[postId]?.loading == true

    /** The failure message of the last 楼中楼 request for [postId], if it failed. */
    fun nestedError(postId: String): String? = nestedPages[postId]?.error

    /**
     * True when the reader can pull more 楼中楼 from the server.
     *
     * Two honest reasons: the source reported a next cursor, or nothing has been loaded yet
     * and the preview is shorter than the server's own sub-comment count. Neither invents
     * rows from a full page.
     */
    fun canLoadMoreNested(post: ThreadPostV2): Boolean {
        if (!nestedVisible || !dialect.showsNestedReplies) return false
        val page = nestedPages[post.id]
        if (page != null) return page.nextCursor != null && !page.loading && page.error == null
        if (post.nestedTotal > post.nestedReplies.size) return true
        // Unknown server total, but a preview exists: the reader may still ask for the page.
        return !post.nestedTotalKnown && post.nestedReplies.isNotEmpty()
    }

    /** Server sub-comment total, falling back to the preview length when unknown. */
    fun nestedTotal(post: ThreadPostV2): Int =
        nestedPages[post.id]?.total ?: post.nestedTotal

    fun hasMoreNested(post: ThreadPostV2): Boolean =
        nestedVisible && post.id !in expandedNested &&
            post.nestedTotal > minOf(NESTED_PREVIEW_COUNT, post.nestedReplies.size)

    /** True when deeper replies were cut by the dialect depth cap. */
    fun hasContinuation(post: ThreadPostV2): Boolean =
        nestedVisible && post.nestedReplies.any { it.depth > dialect.maxNestingDepth }

    fun isBodyExpanded(postId: String): Boolean = postId in expandedBodies

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        posts.isNotEmpty() || isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        offline -> ThreadEmptyReasonV2.Offline
        poOnly -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }

    /**
     * Total floors only when a source actually declared one. `replyCount + 1`
     * is not a floor count (Tieba reports replies, not floors), so an unknown
     * total stays null and the jump dialog renders an open-ended input.
     *
     * Page-slice loads only receive `totalPages` for Tieba; the highest floor
     * currently in memory is not the end of the thread, so it must not be
     * presented as a total or used to reject a jump.
     */
    val totalFloors: Long?
        get() = when {
            serverWindows -> highestFloor.takeIf { it > 0 }
            totalItems != null -> totalItems + 1
            else -> null
        }

    /** Current pending selection for a post's poll; falls back to the server's own votes. */
    fun pollSelection(post: ThreadPostV2): Set<String> =
        pollSelections[post.id] ?: post.poll?.votedOptionIds.orEmpty()

    /**
     * Boosts of [postId], or an empty list when the post is gone.
     *
     * The page never caches the list itself: a boost deleted by the server must disappear
     * from the same state that the delete event wrote.
     */
    fun boostsOf(postId: String): List<ThreadBoostV2> = post(postId)?.boosts.orEmpty()

    /** Resolves a `(postId, boostId)` reference against the current state. */
    fun boost(ref: BoostRefV2): ThreadBoostV2? =
        post(ref.postId)?.boosts?.firstOrNull { it.id == ref.boostId }

    /**
     * Whether the boost entry point may be shown for [post].
     *
     * Two independent gates, both owned by the server or the capability table: the source
     * advertises the connector, and this post says the reader may boost it (the plugin's own
     * `can_boost`, which already accounts for "one boost per post" and permissions).
     */
    fun canAddBoost(post: ThreadPostV2): Boolean =
        dialect.supportsBoost && post.canBoost && !isLocked

    /** `true` when this source reads through server post windows. */
    val usesServerWindows: Boolean get() = serverWindows

    /** First loaded post id in the stream order (used as the earlier-window anchor). */
    fun firstLoadedIndex(): Int = stream.indexOfFirst { id -> posts.any { it.id == id } }

    /** Last loaded post id index in the stream order (used as the later-window anchor). */
    fun lastLoadedIndex(): Int = stream.indexOfLast { id -> posts.any { it.id == id } }

    companion object {
        const val NESTED_PREVIEW_COUNT = 2
        const val LONG_POST_CHAR_LIMIT = 480
    }
}

enum class ThreadPhaseV2 { Loading, Ready, Error }

/**
 * 相关话题 (Discourse `suggested_topics`).
 *
 * Reduced to what the footer renders: the id the route needs, the title, and the two facts
 * that make a suggestion worth tapping (reply count, source-side channel).
 */
@Immutable
data class ThreadSuggestedTopicV2(
    val topicId: String,
    val title: String,
    val replyCount: Long = 0,
    val channelName: String = "",
)

/** One loaded thread window in presentation form. */
@Immutable
data class ThreadPageDataV2(
    val header: ThreadHeaderV2,
    val capabilities: SourceCapabilities,
    val posts: List<ThreadPostV2>,
    val nextToken: PageToken? = null,
    val previousToken: PageToken? = null,
    val totalItems: Long? = null,
    val totalPages: Int? = null,
    val pageIndex: Int? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Declared jump target/accuracy; null when the surface hides jumping. */
    val jumpCapability: JumpCapability? = null,
    val firstUnreadPostId: String? = null,
    val cached: Boolean = false,
    /** Full server id stream when [serverWindows]; empty for page-sliced sources. */
    val stream: List<String> = emptyList(),
    /** Highest post number reported by the window (0 when unknown). */
    val highestPostNumber: Long = 0,
    /** Reaction palette the site advertises (`valid_reactions`). */
    val availableReactions: List<String> = emptyList(),
    /** True when this page was read through `TopicStreamConnector` windows. */
    val serverWindows: Boolean = false,
    /** Post id the server resolved for a requested floor (floor jumps). */
    val focusPostId: String? = null,
    /**
     * 相关话题 the window carried.
     *
     * Only a topic-window read can carry them (`include_suggested`); the page-slice path
     * leaves the list empty, and an empty list renders no footer section at all. Each entry
     * is a real topic id, so tapping one opens it through the normal thread route.
     */
    val suggestedTopics: List<ThreadSuggestedTopicV2> = emptyList(),
    /** `is_post_voting` from a topic-level window; posts windows cannot report it. */
    val isQa: Boolean = false,
    /**
     * Replies this page carried that the reader's own block rules hid.
     *
     * A floor gap the reader created must be explainable: the page renders the count and
     * offers to reveal them, instead of showing a numbering jump with no reason.
     */
    val blockedCount: Int = 0,
) {
    /**
     * Reading grammar for this page.
     *
     * A source that reads through post windows has no page order to flip: the window is always
     * in post-number order, so the 倒序 toggle is not advertised for it (it would have to
     * re-fetch the tail window to mean anything).
     */
    val dialect: ThreadDialectV2
        get() = threadDialectV2(capabilities).let { dialect ->
            if (serverWindows) dialect.copy(supportsReverse = false) else dialect
        }
}

@Immutable
data class ThreadReductionV2(
    val state: ThreadStateV2,
    val effects: List<ThreadEffectV2> = emptyList(),
)
