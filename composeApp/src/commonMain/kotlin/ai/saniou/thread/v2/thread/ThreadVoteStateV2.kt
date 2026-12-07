package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/**
 * Topic-level upvote (`discourse-topic-voting`), in presentation form.
 *
 * [voteCount] is the server's `vote_count`; [voted] is only ever set from the mutation the
 * server accepted or the topic payload's `user_voted`, never from a local guess about the
 * count. [canVote] is the payload's `can_vote`, so a read-only topic still prints its count
 * but offers no button.
 */
@Immutable
data class ThreadTopicVoteV2(
    val voteCount: Long = 0,
    val canVote: Boolean = false,
    val voted: Boolean = false,
)

/** One reader who voted on the topic (`GET /voting/who`). */
@Immutable
data class ThreadVotedUserV2(
    val id: Long = 0,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** Voter list popover of the topic upvote; [total] is the server's own count. */
@Immutable
data class ThreadTopicVotersStateV2(
    val open: Boolean = false,
    val loading: Boolean = false,
    val voters: List<ThreadVotedUserV2> = emptyList(),
    val total: Long = 0,
    val error: String? = null,
)

/**
 * One comment under a Q&A answer (`discourse-post-voting` comments).
 *
 * [body] is the plugin's `raw` field; the reader renders it with the same rich-body grammar
 * as posts instead of injecting the server's cooked HTML. [voteCount]/[userVoted] are the
 * comment's own likes, which are separate from the answer's up/down votes.
 */
@Immutable
data class ThreadQaCommentV2(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    val avatarUrl: String? = null,
    val body: String = "",
    val timeLabel: String = "",
    val voteCount: Long = 0,
    val userVoted: Boolean = false,
)

/**
 * Loaded comments of one answer.
 *
 * [nextCursor] is the last real comment id when the plugin returned a non-empty page. That is
 * only a *possible* continuation: the next request may come back empty, which ends the list
 * without inventing an "end" the server never declared.
 */
@Immutable
data class ThreadQaCommentsV2(
    val comments: List<ThreadQaCommentV2> = emptyList(),
    val nextCursor: Long? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/**
 * Q&A comments UI state.
 *
 * [targetPostId] is the answer whose comments are expanded; the draft is per answer so
 * switching answers cannot post one answer's text under another.
 */
@Immutable
data class ThreadQaCommentsStateV2(
    val targetPostId: String? = null,
    val byPost: Map<String, ThreadQaCommentsV2> = emptyMap(),
    val drafts: Map<String, String> = emptyMap(),
    val sending: Set<String> = emptySet(),
    val error: String? = null,
) {
    fun commentsOf(postId: String): ThreadQaCommentsV2 =
        byPost[postId] ?: ThreadQaCommentsV2()

    fun draftOf(postId: String): String = drafts[postId].orEmpty()

    fun isSending(postId: String): Boolean = postId in sending
}

/** One reader who voted on a Q&A answer; [direction] is `up` or `down`. */
@Immutable
data class ThreadQaVoterV2(
    val id: Long = 0,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
    val direction: String = "up",
)

/** Voters of one Q&A answer; [total] is the plugin's `total_voters_count`. */
@Immutable
data class ThreadQaVotersV2(
    val voters: List<ThreadQaVoterV2> = emptyList(),
    val total: Long = 0,
)

/** Voter panel of one Q&A answer. */
@Immutable
data class ThreadQaVotersStateV2(
    val targetPostId: String? = null,
    val open: Boolean = false,
    val loading: Boolean = false,
    val voters: List<ThreadQaVoterV2> = emptyList(),
    val total: Long = 0,
    val error: String? = null,
)
