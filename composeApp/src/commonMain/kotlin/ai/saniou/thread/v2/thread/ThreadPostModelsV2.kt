package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import androidx.compose.runtime.Immutable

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
    /**
     * The reader's own rule that hides this row, e.g. `关键词 spam`.
     *
     * Set by the block filter, never by the server. The row keeps its place and the page draws
     * the 已屏蔽 placeholder until the reader reveals it; the body is never printed before that.
     */
    val blockedReason: String? = null,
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
    /**
     * The source's own post id.
     *
     * The page id is a presentation id (the OP is `op-<topic>`), while revision/diff routes
     * address the server's post id; the two are not interchangeable on Discourse.
     */
    val serverPostId: String = id,
    /** Server revision counter (`version`); > 1 means the floor was edited. */
    val version: Int = 1,
    /** `can_view_edit_history` — the server's own gate for the edit-history sheet. */
    val canViewEditHistory: Boolean = false,
    val body: String = "",
    val images: List<PostMediaV2> = emptyList(),
    /** Video/audio clips detected in the body or delivered as attachments. */
    val media: List<MediaRefV2> = emptyList(),
    val quote: PostQuoteV2? = null,
    val poll: ThreadPollV2? = null,
    /** Q&A vote state (`discourse-post-voting`); `null` when the payload reported none. */
    val voting: PostVoting? = null,
    /** Emoji reactions with server counts; empty when the site has no reaction plugin. */
    val reactions: List<ThreadReactionV2> = emptyList(),
    /** The reader's own reaction id, when the server reported one. */
    val myReaction: String? = null,
    /** Post is the accepted answer on a solved topic (`discourse-solved`). */
    val acceptedAnswer: Boolean = false,
    /** The server says this reader may accept/unaccept an answer here. */
    val canAcceptAnswer: Boolean = false,
    /**
     * Boosts attached to this floor, in server order.
     *
     * Empty on a site without `discourse-boosts`, and empty on a floor nobody boosted. The
     * page renders nothing for the first case and nothing for the second, because there is
     * nothing honest to print either way.
     */
    val boosts: List<ThreadBoostV2> = emptyList(),
    /** The server says this reader may add a boost here (one per post per user). */
    val canBoost: Boolean = false,
    /**
     * `disagreeCount` from the floor payload; 0 when the source did not report one.
     *
     * Separate from [reactions]: this is Tieba's 踩 counter, not an emoji tally.
     */
    val downvoteCount: Long = 0,
    /** Set only after a downvote the server accepted; the read payload never carries it. */
    val downvoted: Boolean = false,
    val likeCount: Long = 0,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val nestedReplies: List<ThreadNestedReplyV2> = emptyList(),
    /**
     * Server-reported sub-comment total; `0` means the server did not say, not "no replies".
     * A truncated preview (4 rows, Tieba's `floor_rn` cap) must not be mistaken for the total.
     */
    val nestedTotal: Int = 0,
    /** Whether [nestedTotal] is a server fact the UI may print. */
    val nestedTotalKnown: Boolean = false,
    val isOwn: Boolean = false,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    /**
     * The server flagged this floor as deleted, so its body is not rendered.
     *
     * Discourse keeps a deleted floor in the stream and lets its author (or a moderator)
     * restore it; hiding the row would make the floor number disappear instead.
     */
    val isDeleted: Boolean = false,
    /** The server says this reader may restore [isDeleted] floor (`can_recover`). */
    val canRecover: Boolean = false,
    val canReport: Boolean = false,
    val link: String = "",
    /**
     * The reader's own rule that hides this floor, e.g. `用户 alice`.
     *
     * Same contract as [ThreadNestedReplyV2.blockedReason]: the floor stays in the stream and
     * renders as a placeholder, so a hidden reply never looks like a missing one.
     */
    val blockedReason: String? = null,
    /**
     * `discourse-policy` state of this floor; `null` when the payload carried no policy.
     *
     * The reader renders an accept/revoke row only for the permission the server itself
     * reported (`policy_can_accept` / `policy_can_revoke`), so a site that would reject the
     * call never shows the button.
     */
    val policy: ThreadPolicyV2? = null,
) {
    val showsNested: Boolean get() = nestedReplies.isNotEmpty() || nestedTotal > 0
    val authorInitial: String get() = authorName.trim().take(1).uppercase()
}

/** One floor's `discourse-policy` state in presentation form. */
@Immutable
data class ThreadPolicyV2(
    val canAccept: Boolean = false,
    val canRevoke: Boolean = false,
    val accepted: Boolean = false,
    val revoked: Boolean = false,
) {
    /** A row is worth rendering when there is something to tell or something to do. */
    val isVisible: Boolean get() = accepted || revoked || canAccept || canRevoke
}

enum class PostKindV2 { Original, Reply, Article }
