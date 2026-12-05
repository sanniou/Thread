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
    val canReport: Boolean = false,
    val link: String = "",
) {
    val showsNested: Boolean get() = nestedReplies.isNotEmpty() || nestedTotal > 0
    val authorInitial: String get() = authorName.trim().take(1).uppercase()
}

enum class PostKindV2 { Original, Reply, Article }
