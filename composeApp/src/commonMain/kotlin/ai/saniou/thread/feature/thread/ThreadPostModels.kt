package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.feature.dialect.ThreadDialect
import androidx.compose.runtime.Immutable

enum class ThreadVariant { Discussion, Article, Social }

/** Badge tone for post identity; mapped to a badge tone by the page. */
enum class PostBadgeTone { Neutral, Accent, Warn, Ok, Danger, Source }

/** One dialect-composed identity badge (`楼主`, `PO`, `LV7`, `已解决`). */
@Immutable
data class PostIdentityBadge(
    val label: String,
    val tone: PostBadgeTone = PostBadgeTone.Neutral,
)

/**
 * One media entry delivered with a post; dimensions are optional metadata.
 *
 * [kind] is resolved by `MediaTypeDetector` from the MIME type, the domain
 * extension hint and finally the URL. Only [MediaKind.Image] entries reach the
 * media grid; video/audio become clip slots.
 */
@Immutable
data class PostMedia(
    val id: String,
    val url: String,
    val thumbnailUrl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val description: String? = null,
    val kind: MediaKind = MediaKind.Image,
)

/** Quote block or NMB `>>No.x` reference rendered above a post body. */
@Immutable
data class PostQuote(
    val postId: String,
    val authorName: String,
    val excerpt: String,
    val refLabel: String? = null,
    val floor: Long? = null,
)

/** Poll payload, gated by [ThreadDialect.supportsPoll]. */
@Immutable
data class ThreadPollOption(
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
data class ThreadPoll(
    val name: String = "",
    val question: String,
    val options: List<ThreadPollOption>,
    val totalVotes: Long,
    val closed: Boolean = false,
    val multiSelect: Boolean = false,
    val voted: Boolean = false,
    val votedOptionIds: Set<String> = emptySet(),
    val resultsVisible: Boolean = true,
)

/** One emoji reaction with its server count (`discourse-reactions`). */
@Immutable
data class ThreadReaction(
    val id: String,
    val count: Long,
)

/** One 楼中楼 / nested reply. [depth] is clamped by the dialect at render time. */
@Immutable
data class ThreadNestedReply(
    val id: String,
    val authorName: String,
    val body: String,
    val floor: Long? = null,
    val timeLabel: String = "",
    val depth: Int = 0,
    val replyToName: String? = null,
    val refLabel: String? = null,
    val likeCount: Long = 0,
    /** The reader's own optimistic like; sources rarely report a sub-post liked flag. */
    val liked: Boolean = false,
    /**
     * The reader's own rule that hides this row, e.g. `关键词 spam`.
     *
     * Set by the block filter, never by the server. The row keeps its place and the page draws
     * the 已屏蔽 placeholder until the reader reveals it; the body is never printed before that.
     */
    val blockedReason: String? = null,
    /** The reply author's real avatar URL, or blank when the source reported none. */
    val authorAvatarUrl: String = "",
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
data class NestedRepliesState(
    val replies: List<ThreadNestedReply> = emptyList(),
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
data class ThreadPost(
    val id: String,
    val topicId: String,
    val kind: PostKind,
    val floor: Long? = null,
    val authorId: String = "",
    val authorName: String = "",
    val identityBadges: List<PostIdentityBadge> = emptyList(),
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
    val images: List<PostMedia> = emptyList(),
    /** Video/audio clips detected in the body or delivered as attachments. */
    val media: List<MediaRef> = emptyList(),
    val quote: PostQuote? = null,
    val poll: ThreadPoll? = null,
    /** Q&A vote state (`discourse-post-voting`); `null` when the payload reported none. */
    val voting: PostVoting? = null,
    /** Emoji reactions with server counts; empty when the site has no reaction plugin. */
    val reactions: List<ThreadReaction> = emptyList(),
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
    val boosts: List<ThreadBoost> = emptyList(),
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
    val nestedReplies: List<ThreadNestedReply> = emptyList(),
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
     * Same contract as [ThreadNestedReply.blockedReason]: the floor stays in the stream and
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
    val policy: ThreadPolicy? = null,
    /**
     * The author's real avatar as the source reported it, or blank.
     *
     * Floors come from `Comment.author` / `Topic.author`, both of which carry the source's
     * own portrait URL; a source that reports none leaves this blank and the floor keeps its
     * initials disc.
     */
    val authorAvatarUrl: String = "",
    /**
     * The source's own display reference for a post without an ordinal floor.
     *
     * NMB prints `No.<post id>`; [floor] stays 0 because the number is an identity, not a
     * position. The page renders this verbatim and the rail/progress code never parses it.
     */
    val postLabel: String? = null,
) {
    val showsNested: Boolean get() = nestedReplies.isNotEmpty() || nestedTotal > 0
    val authorInitial: String get() = authorName.trim().take(1).uppercase()
}

/** One floor's `discourse-policy` state in presentation form. */
@Immutable
data class ThreadPolicy(
    val canAccept: Boolean = false,
    val canRevoke: Boolean = false,
    val accepted: Boolean = false,
    val revoked: Boolean = false,
) {
    /** A row is worth rendering when there is something to tell or something to do. */
    val isVisible: Boolean get() = accepted || revoked || canAccept || canRevoke
}

enum class PostKind { Original, Reply, Article }
