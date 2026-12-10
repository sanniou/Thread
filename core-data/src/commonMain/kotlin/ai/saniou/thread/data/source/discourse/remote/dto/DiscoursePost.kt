package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class DiscoursePost(
    val id: Long,
    val name: String? = null,
    val username: String = "",
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
    @SerialName("cooked")
    val cooked: String = "", // HTML content
    @SerialName("raw")
    val raw: String? = null,
    @SerialName("excerpt")
    val excerpt: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("updated_at")
    val updatedAt: String? = null,
    @SerialName("post_number")
    val postNumber: Int = 1,
    /**
     * Discourse post type: 1 regular, 2 moderator action, 3 small action, 4 whisper.
     *
     * Serialized on every post; `4` is the only value the reader paints a 悄悄话 badge for
     * (CFluxDo `lib/widgets/post/small_action_item.dart:54`).
     */
    @SerialName("post_type")
    val postType: Int = 1,
    @SerialName("reply_to_post_number")
    val replyToPostNumber: Int? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("topic_slug")
    val topicSlug: String? = null,
    @SerialName("reply_count")
    val replyCount: Int = 0,
    @SerialName("quote_count")
    val quoteCount: Int = 0,
    val reads: Int = 0,
    val score: Double? = null,
    val yours: Boolean = false,
    val bookmarked: Boolean = false,
    val hidden: Boolean = false,
    val deleted: Boolean = false,
    val admin: Boolean = false,
    val moderator: Boolean = false,
    @SerialName("trust_level")
    val trustLevel: Int? = null,
    @SerialName("can_edit")
    val canEdit: Boolean = false,
    @SerialName("can_delete")
    val canDelete: Boolean = false,
    @SerialName("can_recover")
    val canRecover: Boolean = false,
    @SerialName("can_flag")
    val canFlag: Boolean = false,
    @SerialName("actions_summary")
    val actionsSummary: List<DiscoursePostActionSummary> = emptyList(),
    // --- plugins/poll ---------------------------------------------------------------
    val polls: List<DiscoursePollDto> = emptyList(),
    /** `{ "<poll name>": [digest, ...] }` (regular/multiple) or `[{digest, rank}]` (ranked). */
    @SerialName("polls_votes")
    val pollsVotes: JsonObject? = null,
    // --- discourse-reactions --------------------------------------------------------
    val reactions: List<DiscourseReactionDto> = emptyList(),
    @SerialName("current_user_reaction")
    val currentUserReaction: DiscourseCurrentReactionDto? = null,
    // --- discourse-solved -----------------------------------------------------------
    @SerialName("can_accept_answer")
    val canAcceptAnswer: Boolean? = null,
    @SerialName("can_unaccept_answer")
    val canUnacceptAnswer: Boolean? = null,
    @SerialName("accepted_answer")
    val acceptedAnswer: Boolean? = null,
    // --- discourse-boosts -----------------------------------------------------------
    /**
     * Boosts attached to this post, newest last, exactly as the plugin serializes them.
     *
     * Absent (`null`) means the site has no `discourse-boosts` plugin; an empty array means the
     * plugin is installed and nobody boosted this post yet. The distinction matters to the
     * reader: only the second case may render an empty boost area.
     */
    val boosts: List<DiscourseBoostDto>? = null,
    /**
     * Whether the signed-in user may add a boost here. The plugin computes it per post and per
     * user (one boost per post), so the reader never derives it from `boosts.size`.
     */
    @SerialName("can_boost")
    val canBoost: Boolean? = null,
    // --- discourse-post-voting (问答) ------------------------------------------------
    /**
     * `PostSerializerExtension#post_voting_vote_count` (= `post.qa_vote_count`).
     *
     * Serialized only on Q&A topics (`is_post_voting_topic?`), so `null` means "the plugin did
     * not report a count for this post", never "zero votes".
     */
    @SerialName("post_voting_vote_count")
    val postVotingVoteCount: Long? = null,
    /**
     * `post_voting_user_voted_direction` (`up` / `down`).
     *
     * The server omits the key when the current user has not voted (and for every anonymous
     * read), so `null` here means "no vote from this reader".
     */
    @SerialName("post_voting_user_voted_direction")
    val postVotingUserVotedDirection: String? = null,
    /**
     * `post_voting_has_votes` — whether **anyone** voted on this post.
     *
     * Deliberately not treated as a permission: it says nothing about the current reader's right
     * to vote. The plugin serializes no `can_vote` flag on a post (only the separate
     * `discourse-topic-voting` plugin does, and only for post #1), so the reader derives the
     * affordance from facts the payload really carries — see `toDomainVoting`.
     */
    @SerialName("post_voting_has_votes")
    val postVotingHasVotes: Boolean? = null,
    /**
     * `discourse-policy` state.
     *
     * The plugin adds these attributes only when `SiteSetting.policy_enabled?` and the post
     * carries `HasPolicy`, so a `null` [policyCanAccept] means "no policy on this floor" rather
     * than "not allowed to accept it".
     */
    @SerialName("policy_can_accept")
    val policyCanAccept: Boolean? = null,
    @SerialName("policy_can_revoke")
    val policyCanRevoke: Boolean? = null,
    @SerialName("policy_accepted")
    val policyAccepted: Boolean? = null,
    @SerialName("policy_revoked")
    val policyRevoked: Boolean? = null,
    // --- post revisions -------------------------------------------------------------
    /** Server revision counter; every accepted edit increments it (first post = 1). */
    val version: Int? = null,
    /**
     * `can_view_edit_history` — staff always, everybody else only when the site exposes the
     * history. Absent on older sites, which then keeps the entry hidden.
     */
    @SerialName("can_view_edit_history")
    val canViewEditHistory: Boolean? = null,
)

/** One reaction slot of a post (`likes`, `flag`, ...). */
@Serializable
data class DiscoursePostActionSummary(
    val id: Int,
    val count: Int? = null,
    val acted: Boolean? = null,
    @SerialName("can_act")
    val canAct: Boolean? = null,
    @SerialName("can_undo")
    val canUndo: Boolean? = null,
    @SerialName("hidden")
    val hidden: Boolean? = null,
)
