package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseUserProfileResponse(
    val user: DiscourseUserProfile = DiscourseUserProfile(),
)

@Serializable
data class DiscourseUserProfile(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
    val title: String? = null,
    @SerialName("bio_raw")
    val bioRaw: String? = null,
    @SerialName("bio_cooked")
    val bioCooked: String? = null,
    @SerialName("bio_excerpt")
    val bioExcerpt: String? = null,
    @SerialName("trust_level")
    val trustLevel: Int = 0,
    val admin: Boolean = false,
    val moderator: Boolean = false,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("last_seen_at")
    val lastSeenAt: String? = null,
    @SerialName("last_posted_at")
    val lastPostedAt: String? = null,
    @SerialName("topic_count")
    val topicCount: Int? = null,
    @SerialName("post_count")
    val postCount: Int? = null,
    @SerialName("likes_given")
    val likesGiven: Int? = null,
    @SerialName("likes_received")
    val likesReceived: Int? = null,
    val website: String? = null,
    val location: String? = null,
    @SerialName("card_background_upload_url")
    val cardBackgroundUploadUrl: String? = null,
    @SerialName("is_followed")
    val isFollowed: Boolean? = null,
    @SerialName("can_follow")
    val canFollow: Boolean? = null,
    @SerialName("total_followers")
    val totalFollowers: Int? = null,
    @SerialName("total_following")
    val totalFollowing: Int? = null,
    @SerialName("topic_post_count")
    val topicPostCount: Map<String, Int>? = null,
    @SerialName("can_send_private_messages")
    val canSendPrivateMessages: Boolean? = null,
    @SerialName("can_send_private_message_to_user")
    val canSendPrivateMessageToUser: Boolean? = null,
    /**
     * Profile-flag ids this reader may submit (`user_serializer#available_profile_flag_ids`).
     *
     * `[]` is the server's own "you cannot flag this profile right now" answer, so the app
     * never has to guess from settings it cannot read.
     */
    @SerialName("available_profile_flag_ids")
    val availableProfileFlagIds: List<Int> = emptyList(),
    @SerialName("pending_profile_flag_id")
    val pendingProfileFlagId: Int? = null,
)

@Serializable
data class DiscourseUserSummaryResponse(
    @SerialName("user_summary")
    val userSummary: DiscourseUserSummary = DiscourseUserSummary(),
    val topics: List<DiscourseTopic> = emptyList(),
    val badges: List<DiscourseUserBadge> = emptyList(),
)

@Serializable
data class DiscourseUserSummary(
    @SerialName("days_visited")
    val daysVisited: Int = 0,
    @SerialName("posts_read_count")
    val postsReadCount: Int = 0,
    @SerialName("topics_entered")
    val topicsEntered: Int = 0,
    @SerialName("likes_given")
    val likesGiven: Int = 0,
    @SerialName("likes_received")
    val likesReceived: Int = 0,
    @SerialName("topic_count")
    val topicCount: Int = 0,
    @SerialName("post_count")
    val postCount: Int = 0,
    @SerialName("time_read")
    val timeRead: Long = 0,
    @SerialName("bookmark_count")
    val bookmarkCount: Int = 0,
    val replies: List<DiscourseUserSummaryReply> = emptyList(),
)

@Serializable
data class DiscourseUserSummaryReply(
    @SerialName("topic_id")
    val topicId: Long = 0,
    @SerialName("post_number")
    val postNumber: Int = 1,
    @SerialName("post_id")
    val postId: Long? = null,
    val title: String = "",
    val excerpt: String = "",
    val slug: String = "",
    @SerialName("created_at")
    val createdAt: String? = null,
)

@Serializable
data class DiscourseUserBadge(
    val id: Long = 0,
    @SerialName("badge_id")
    val badgeId: Long = 0,
    val name: String = "",
    @SerialName("badge_name")
    val badgeName: String? = null,
    val description: String? = null,
)
