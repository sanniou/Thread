package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.compose.attachmentSizeLabelV2
import ai.saniou.thread.v2.dialect.PostIdentityV2
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import ai.saniou.thread.v2.dialect.threadDialectV2
import androidx.compose.runtime.Immutable

/** Which reading template a thread route renders (spec §6.4). */
enum class ThreadVariantV2 { Discussion, Article, Social }

/** Badge tone for post identity; mapped to a v2 badge tone by the page. */
enum class PostBadgeToneV2 { Neutral, Accent, Warn, Ok, Danger, Source }

/** One dialect-composed identity badge (`楼主`, `PO`, `LV7`, `已解决`). */
@Immutable
data class PostIdentityBadgeV2(
    val label: String,
    val tone: PostBadgeToneV2 = PostBadgeToneV2.Neutral,
)

/**
 * One media entry delivered with a post; dimensions are optional metadata.
 *
 * [kind] is resolved by `MediaTypeDetectorV2` from the MIME type, the domain
 * extension hint and finally the URL. Only [MediaKindV2.Image] entries reach the
 * media grid; video/audio become clip slots.
 */
@Immutable
data class PostMediaV2(
    val id: String,
    val url: String,
    val thumbnailUrl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val description: String? = null,
    val kind: MediaKindV2 = MediaKindV2.Image,
)

/** Quote block or NMB `>>No.x` reference rendered above a post body. */
@Immutable
data class PostQuoteV2(
    val postId: String,
    val authorName: String,
    val excerpt: String,
    val refLabel: String? = null,
    val floor: Long? = null,
)

/** Poll payload, gated by [ThreadDialectV2.supportsPoll]. */
@Immutable
data class ThreadPollOptionV2(
    val id: String,
    val label: String,
    val percent: Float,
    val votes: Long,
)

/**
 * One server poll in presentation form.
 *
 * [name] is the poll name the vote endpoint needs (`post_id` + `poll_name` + `options[]`).
 * [votedOptionIds] are the reader's own current votes; [resultsVisible] is false when the
 * server withheld vote counts (a poll that only shows results after voting), in which case
 * the page shows no bars instead of inventing percentages.
 */
@Immutable
data class ThreadPollV2(
    val name: String = "",
    val question: String,
    val options: List<ThreadPollOptionV2>,
    val totalVotes: Long,
    val closed: Boolean = false,
    val multiSelect: Boolean = false,
    val voted: Boolean = false,
    val votedOptionIds: Set<String> = emptySet(),
    val resultsVisible: Boolean = true,
)

/** One emoji reaction with its server count (`discourse-reactions`). */
@Immutable
data class ThreadReactionV2(
    val id: String,
    val count: Long,
)

/** One 楼中楼 / nested reply. [depth] is clamped by the dialect at render time. */
@Immutable
data class ThreadNestedReplyV2(
    val id: String,
    val authorName: String,
    val body: String,
    val floor: Long? = null,
    val timeLabel: String = "",
    val depth: Int = 0,
    val replyToName: String? = null,
    val refLabel: String? = null,
    val likeCount: Long = 0,
)

/**
 * One server page of 楼中楼 for a single parent post.
 *
 * [replies] holds every page already read, in server order, so the renderer never merges two
 * sources of truth. [nextCursor] is opaque (owned by the source adapter); `null` means the
 * server declared the end. [loading] is true while the next page is in flight and blocks a
 * second request for the same parent.
 */
@Immutable
data class NestedRepliesStateV2(
    val replies: List<ThreadNestedReplyV2> = emptyList(),
    val nextCursor: String? = null,
    val total: Int? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/**
 * One post in the reading stream.
 *
 * Identity badges, quote caption and poll are already resolved for the dialect;
 * the page only decides layout. [liked], [saved] and [likeCount] are the
 * optimistic values and are always rolled back on failure.
 */
@Immutable
data class ThreadPostV2(
    val id: String,
    val topicId: String,
    val kind: PostKindV2,
    val floor: Long? = null,
    val authorId: String = "",
    val authorName: String = "",
    val identityBadges: List<PostIdentityBadgeV2> = emptyList(),
    val timeLabel: String = "",
    val edited: Boolean = false,
    val body: String = "",
    val images: List<PostMediaV2> = emptyList(),
    /** Video/audio clips detected in the body or delivered as attachments. */
    val media: List<MediaRefV2> = emptyList(),
    val quote: PostQuoteV2? = null,
    val poll: ThreadPollV2? = null,
    /** Emoji reactions with server counts; empty when the site has no reaction plugin. */
    val reactions: List<ThreadReactionV2> = emptyList(),
    /** The reader's own reaction id, when the server reported one. */
    val myReaction: String? = null,
    /** Post is the accepted answer on a solved topic (`discourse-solved`). */
    val acceptedAnswer: Boolean = false,
    /** The server says this reader may accept/unaccept an answer here. */
    val canAcceptAnswer: Boolean = false,
    val likeCount: Long = 0,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val nestedReplies: List<ThreadNestedReplyV2> = emptyList(),
    val nestedTotal: Int = 0,
    val isOwn: Boolean = false,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val canReport: Boolean = false,
    val link: String = "",
) {
    val showsNested: Boolean get() = nestedReplies.isNotEmpty() && nestedTotal > 0
    val authorInitial: String get() = authorName.trim().take(1).uppercase()
}

enum class PostKindV2 { Original, Reply, Article }

/** Thread header block above the stream (T4). */
@Immutable
data class ThreadHeaderV2(
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val accent: ThreadSourceV2,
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
)

/** Which paging action is in flight. */
enum class ThreadPageLoadV2 { Refresh, Next, Previous, Jump }

/** Composer lifecycle. [text] survives collapse so a drag-down never loses a draft. */
enum class DraftStatusV2 { Idle, Saving, Saved, Failed }

@Immutable
data class ComposerStateV2(
    val expanded: Boolean = false,
    val text: String = "",
    val replyToPostId: String? = null,
    val replyToName: String? = null,
    val quotePostId: String? = null,
    val quoteLabel: String? = null,
    val sending: Boolean = false,
    val draftStatus: DraftStatusV2 = DraftStatusV2.Idle,
    val error: String? = null,
    /** Picked file carried into the next reply; attachment drafts are not persisted. */
    val attachment: PostAttachment? = null,
) {
    fun canSend(dialect: ThreadDialectV2, locked: Boolean): Boolean {
        if (locked || !dialect.supportsComposer || sending) return false
        // Connectors accept an image-only reply; never send an entirely empty one.
        if (text.isBlank() && attachment == null) return false
        val limit = dialect.maxPostLength ?: return true
        return text.length <= limit
    }

    fun isOverLimit(dialect: ThreadDialectV2): Boolean =
        dialect.maxPostLength?.let { text.length > it } == true

    val attachmentLabel: String?
        get() = attachment?.let { "${it.fileName} · ${attachmentSizeLabelV2(it.bytes.size)}" }
}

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
    val poOnly: Boolean = false,
    val reverse: Boolean = false,
    val nestedVisible: Boolean = true,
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
    val jumpDialogOpen: Boolean = false,
    val jumpInput: String = "",
    val jumpError: String? = null,
    val readPostIds: Set<String> = emptySet(),
    /** Full server post-id stream when the source exposes post windows; empty for page sources. */
    val stream: List<String> = emptyList(),
    /** Highest post number the server reported for this topic (0 when unknown). */
    val highestFloor: Long = 0,
    /** Reaction ids the site offers (`valid_reactions`); empty hides the palette. */
    val availableReactions: List<String> = emptyList(),
    /** Poll selections per post, before the vote is submitted. */
    val pollSelections: Map<String, Set<String>> = emptyMap(),
    /** Posts whose poll vote is in flight. */
    val pollSubmitting: Set<String> = emptySet(),
    /** A failed earlier/later window, shown as a retry row at that edge. */
    val windowError: ThreadWindowErrorV2? = null,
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
        return post.nestedTotal > post.nestedReplies.size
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

sealed interface ThreadEventV2 {
    data class Loaded(
        val data: ThreadPageDataV2,
        val mode: ThreadPageLoadV2 = ThreadPageLoadV2.Refresh,
    ) : ThreadEventV2

    data class LoadFailed(
        val message: String,
        val mode: ThreadPageLoadV2 = ThreadPageLoadV2.Refresh,
        val staleToken: Boolean = false,
        val offline: Boolean = false,
    ) : ThreadEventV2

    data object Refresh : ThreadEventV2
    data object Retry : ThreadEventV2
    data object LoadNextPage : ThreadEventV2
    data object LoadPreviousPage : ThreadEventV2
    data class RetryPage(val page: Int) : ThreadEventV2

    /** Retry the failed earlier/later window edge. */
    data class RetryWindow(val earlier: Boolean) : ThreadEventV2

    data class AnchorChanged(val postId: String?) : ThreadEventV2

    data object JumpToFirstUnread : ThreadEventV2
    data object OpenJumpDialog : ThreadEventV2
    data class JumpInputChanged(val input: String) : ThreadEventV2
    data object SubmitJump : ThreadEventV2
    data class JumpToFloor(val input: String) : ThreadEventV2
    data object DismissJumpDialog : ThreadEventV2

    data object TogglePoOnly : ThreadEventV2
    data object ToggleReverse : ThreadEventV2
    data object ToggleNestedVisible : ThreadEventV2
    data class ToggleNested(val postId: String) : ThreadEventV2

    /** The reader asked for the full 楼中楼 of [postId] from the server. */
    data class LoadNestedReplies(val postId: String) : ThreadEventV2

    data class NestedRepliesLoaded(
        val postId: String,
        val page: NestedRepliesPageV2,
        /** True when this page was appended to the already loaded ones. */
        val append: Boolean = false,
    ) : ThreadEventV2

    data class NestedRepliesFailed(val postId: String, val message: String? = null) : ThreadEventV2
    data class ToggleBodyExpanded(val postId: String) : ThreadEventV2

    data class ToggleLike(val postId: String) : ThreadEventV2
    data class LikeSettled(val postId: String, val count: Long, val liked: Boolean) : ThreadEventV2
    data class LikeFailed(val postId: String, val message: String? = null) : ThreadEventV2

    data class ToggleSaved(val postId: String) : ThreadEventV2
    data class SaveFailed(val postId: String, val message: String? = null) : ThreadEventV2

    data class OpenMenu(val postId: String) : ThreadEventV2
    data object DismissMenu : ThreadEventV2

    data object ShareThread : ThreadEventV2
    data class CopyPostLink(val postId: String) : ThreadEventV2
    data class SharePost(val postId: String) : ThreadEventV2
    data class ReportPost(val postId: String) : ThreadEventV2
    data class BlockAuthor(val postId: String) : ThreadEventV2
    data class EditPost(val postId: String) : ThreadEventV2
    data class RequestDeletePost(val postId: String) : ThreadEventV2
    data class ConfirmDeletePost(val postId: String) : ThreadEventV2
    data object DismissDelete : ThreadEventV2
    data class DeleteSettled(val postId: String, val message: String? = null) : ThreadEventV2

    data object StartReply : ThreadEventV2
    data class ReplyTo(val postId: String) : ThreadEventV2
    data class Quote(val postId: String) : ThreadEventV2
    data object ExpandComposer : ThreadEventV2
    data object CollapseComposer : ThreadEventV2
    data object OpenAttachments : ThreadEventV2
    data object OpenEmoji : ThreadEventV2
    data object ClearComposerTarget : ThreadEventV2
    data class DraftChanged(val text: String) : ThreadEventV2

    /** Stored reply text for this topic; the reducer applies it only to a blank composer. */
    data class DraftLoaded(val topicId: String, val text: String) : ThreadEventV2

    data object DraftPersisted : ThreadEventV2

    data object DraftSaveFailed : ThreadEventV2

    data class AttachmentPicked(val attachment: PostAttachment) : ThreadEventV2

    data object AttachmentRemoved : ThreadEventV2
    data object SendReply : ThreadEventV2
    data class SendSucceeded(val post: ThreadPostV2? = null) : ThreadEventV2
    data class SendFailed(val message: String) : ThreadEventV2
    data object DismissComposerError : ThreadEventV2

    data class MarkRead(val postIds: Set<String>) : ThreadEventV2

    // --- polls -------------------------------------------------------------------------------
    /** Toggle one option in the local selection (optimistic; nothing is sent yet). */
    data class TogglePollOption(val postId: String, val optionId: String) : ThreadEventV2

    data class SubmitPollVote(val postId: String) : ThreadEventV2

    /** Server aggregate after a vote; replaces the optimistic selection. */
    data class PollVoteSettled(val postId: String, val poll: ThreadPollV2) : ThreadEventV2

    data class PollVoteFailed(val postId: String, val message: String? = null) : ThreadEventV2

    // --- reactions / solved answers -----------------------------------------------------------
    data class ToggleReaction(val postId: String, val reaction: String) : ThreadEventV2

    data class ReactionSettled(
        val postId: String,
        val reactions: List<ThreadReactionV2>,
        val mine: String?,
    ) : ThreadEventV2

    /** [previous] is the reaction the post had before the tap, so the rollback is exact. */
    data class ReactionFailed(
        val postId: String,
        val previous: String? = null,
        val message: String? = null,
    ) : ThreadEventV2

    /** Accept (or unaccept) this post as the topic's answer. */
    data class ToggleAcceptedAnswer(val postId: String) : ThreadEventV2

    data class AcceptedAnswerSettled(val postId: String, val accepted: Boolean) : ThreadEventV2

    data class AcceptedAnswerFailed(val postId: String, val message: String? = null) : ThreadEventV2
}

sealed interface ThreadEffectV2 {
    data class LoadPage(
        val request: ThreadRequestV2,
        val mode: ThreadPageLoadV2,
    ) : ThreadEffectV2

    data class ScrollToPost(val postId: String, val highlight: Boolean = true) : ThreadEffectV2

    /** Fetch one page of 楼中楼; [cursor] null starts at the source's first page. */
    data class LoadNestedReplies(
        val topicId: String,
        val postId: String,
        val cursor: String? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2
    data class SaveDraft(val topicId: String, val text: String) : ThreadEffectV2
    data class DiscardDraft(val topicId: String) : ThreadEffectV2
    data class SendReply(val draft: ReplyDraftV2) : ThreadEffectV2
    data class SetLike(val topicId: String, val postId: String, val liked: Boolean) : ThreadEffectV2
    data class SetSaved(val postId: String, val saved: Boolean) : ThreadEffectV2
    data class CopyText(val text: String) : ThreadEffectV2
    data class ShareThread(val title: String, val link: String) : ThreadEffectV2
    data class ReportPost(val postId: String) : ThreadEffectV2
    data class DeletePost(val postId: String) : ThreadEffectV2
    data class BlockAuthor(val authorId: String, val authorName: String) : ThreadEffectV2
    data class OpenEditor(val postId: String) : ThreadEffectV2
    data object PickAttachment : ThreadEffectV2
    data object OpenEmoji : ThreadEffectV2
    data class MarkRead(
        val sourceId: String,
        val topicId: String,
        val postIds: Set<String>,
    ) : ThreadEffectV2
    data class Notify(val message: String) : ThreadEffectV2
    data class VotePoll(
        val topicId: String,
        val postId: String,
        val pollName: String,
        val optionIds: List<String>,
    ) : ThreadEffectV2

    data class SetReaction(
        val topicId: String,
        val postId: String,
        val reaction: String,
        val previous: String? = null,
    ) : ThreadEffectV2

    data class SetAcceptedAnswer(
        val topicId: String,
        val postId: String,
        val accepted: Boolean,
    ) : ThreadEffectV2
}

@Immutable
data class ThreadReductionV2(
    val state: ThreadStateV2,
    val effects: List<ThreadEffectV2> = emptyList(),
)
