package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `discourse-topic-voting` response of `POST /voting/vote` and `/voting/unvote`.
 *
 * Shape verified from the reference client (`CFluxDo lib/models/topic_vote.dart:6-38`):
 * `can_vote`, `vote_limit`, `vote_count`, `votes_left`, `alert`; the vote count is the
 * authoritative aggregate, so callers never adjust a local number.
 */
@Serializable
data class DiscourseTopicVoteResponse(
    @SerialName("can_vote")
    val canVote: Boolean = false,
    @SerialName("vote_limit")
    val voteLimit: Int = 0,
    @SerialName("vote_count")
    val voteCount: Long = 0,
    @SerialName("votes_left")
    val votesLeft: Long = 0,
    val alert: Boolean = false,
)

/** One row of `GET /voting/who` (the plugin returns a bare array). */
@Serializable
data class DiscourseVotedUserDto(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
)

/** `GET /post_voting/voters`: up to ~20 rows plus the real total. */
@Serializable
data class DiscoursePostVotingVotersResponse(
    val voters: List<DiscoursePostVotingVoterDto> = emptyList(),
    @SerialName("total_voters_count")
    val totalVotersCount: Int = 0,
)

/** One Q&A voter; `direction` is `up` or `down` exactly as the plugin serializes it. */
@Serializable
data class DiscoursePostVotingVoterDto(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
    val direction: String = "up",
)

/** `GET /post_voting/comments` wraps the rows in `comments`. */
@Serializable
data class DiscoursePostVotingCommentsResponse(
    val comments: List<DiscoursePostVotingCommentDto> = emptyList(),
)

/** One Q&A answer comment, also the body of a successful create. */
@Serializable
data class DiscoursePostVotingCommentDto(
    val id: Long = 0,
    @SerialName("user_id")
    val userId: Long? = null,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
    @SerialName("created_at")
    val createdAt: String? = null,
    val raw: String = "",
    val cooked: String = "",
    @SerialName("post_voting_vote_count")
    val voteCount: Long = 0,
    @SerialName("user_voted")
    val userVoted: Boolean = false,
)

/** `GET /discourse-reactions/posts/{id}/reactions-users.json`. */
@Serializable
data class DiscourseReactionUsersResponse(
    @SerialName("reaction_users")
    val reactionUsers: List<DiscourseReactionUsersGroupDto> = emptyList(),
)

/** One reaction group: the emoji id, its total and a page of the readers who gave it. */
@Serializable
data class DiscourseReactionUsersGroupDto(
    val id: String = "",
    val count: Int = 0,
    val users: List<DiscourseReactionUserDto> = emptyList(),
)

/** One reader in `reaction_users.users`. */
@Serializable
data class DiscourseReactionUserDto(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
)
