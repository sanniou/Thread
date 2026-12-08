package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseTopicDetailResponse(
    val id: Long,
    val title: String,
    @SerialName("fancy_title")
    val fancyTitle: String = title,
    val slug: String = "",
    @SerialName("posts_count")
    val postsCount: Int = 0,
    @SerialName("reply_count")
    val replyCount: Int = 0,
    @SerialName("highest_post_number")
    val highestPostNumber: Int = 0,
    @SerialName("post_stream")
    val postStream: DiscoursePostStream = DiscoursePostStream(),
    @SerialName("category_id")
    val categoryId: Long = 0,
    @Serializable(with = DiscourseTagNamesSerializer::class)
    val tags: List<String> = emptyList(),
    val archetype: String = "regular",
    val closed: Boolean = false,
    val archived: Boolean = false,
    val pinned: Boolean = false,
    val visible: Boolean = true,
    val bookmarked: Boolean = false,
    @SerialName("notification_level")
    val notificationLevel: Int? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("last_posted_at")
    val lastPostedAt: String? = null,
    val views: Int? = null,
    @SerialName("like_count")
    val likeCount: Int? = null,
    @SerialName("has_summary")
    val hasSummary: Boolean? = null,
    val details: DiscourseTopicDetails? = null,
    @SerialName("suggested_topics")
    val suggestedTopics: List<DiscourseTopic> = emptyList(),
    /**
     * Reaction ids the site offers (`topic_view.valid_reactions`, added by
     * `discourse-reactions`). Absent/empty when the plugin is not enabled, which makes it a
     * real capability probe rather than a guess.
     */
    @SerialName("valid_reactions")
    val validReactions: List<String> = emptyList(),
    /**
     * `is_post_voting` from `TopicViewSerializerExtension` (plugin `discourse-post-voting`).
     *
     * Serialized only when the topic really is a Q&A topic (`subtype == question_answer` and
     * `SiteSetting.post_voting_enabled`), so `null` means "not a Q&A topic here" rather than
     * "false".
     */
    @SerialName("is_post_voting")
    val isPostVoting: Boolean? = null,
    /**
     * `discourse-topic-voting` fields, serialized only when the plugin is enabled.
     *
     * `null` means the plugin did not report the field, which is different from a real
     * `false`/`0`: a hidden affordance is better than claiming a vote the server never
     * counted. These are topic-level votes, unrelated to post-voting's `is_post_voting`.
     */
    @SerialName("can_vote")
    val canVote: Boolean? = null,
    @SerialName("vote_count")
    val voteCount: Long? = null,
    @SerialName("user_voted")
    val userVoted: Boolean? = null,
    /**
     * `discourse-assign` state of this topic.
     *
     * `can_assign` is serialized only when a current user exists and `can_assign?` passes, so
     * `null` means "this reader cannot assign here" — never a guess from the site's settings.
     */
    @SerialName("can_assign")
    val canAssign: Boolean? = null,
    @SerialName("assigned_to_user")
    val assignedToUser: DiscourseUser? = null,
    @SerialName("assigned_to_group")
    val assignedToGroup: DiscourseAssignGroup? = null,
    @SerialName("assignment_note")
    val assignmentNote: String? = null,
    @SerialName("assignment_status")
    val assignmentStatus: String? = null,
)

@Serializable
data class DiscourseAssignGroup(
    val id: Long = 0,
    val name: String = "",
)

@Serializable
data class DiscourseTopicDetails(
    @SerialName("can_edit")
    val canEdit: Boolean = false,
    @SerialName("can_create_post")
    val canCreatePost: Boolean = false,
    @SerialName("can_reply_as_new_topic")
    val canReplyAsNewTopic: Boolean = false,
    @SerialName("can_flag_topic")
    val canFlagTopic: Boolean = false,
    @SerialName("created_by")
    val createdBy: DiscourseUser? = null,
    val participants: List<DiscourseTopicParticipant> = emptyList(),
    /** Recipient set of a private message; absent for regular topics. */
    @SerialName("allowed_users")
    val allowedUsers: List<DiscourseUser> = emptyList(),
    @SerialName("notification_level")
    val notificationLevel: Int? = null,
    @SerialName("can_review_topic")
    val canReviewTopic: Boolean = false,
)

@Serializable
data class DiscourseTopicParticipant(
    val user: DiscourseUser? = null,
    @SerialName("post_count")
    val postCount: Int = 0,
    @SerialName("primary_group_id")
    val primaryGroupId: Long? = null,
)
