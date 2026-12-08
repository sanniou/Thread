package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseTopic(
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
    @SerialName("image_url")
    val imageUrl: String? = null,
    val excerpt: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("last_posted_at")
    val lastPostedAt: String = "",
    val bumped: Boolean = false,
    @SerialName("bumped_at")
    val bumpedAt: String = "",
    @SerialName("archetype")
    val archetype: String = "regular",
    val unseen: Boolean = false,
    val unread: Boolean? = null,
    @SerialName("new_posts")
    val newPosts: Int? = null,
    @SerialName("unread_posts")
    val unreadPosts: Int? = null,
    @SerialName("last_read_post_number")
    val lastReadPostNumber: Int? = null,
    val pinned: Boolean = false,
    @SerialName("pinned_globally")
    val pinnedGlobally: Boolean? = null,
    val unpinned: Boolean? = null,
    val visible: Boolean = true,
    val closed: Boolean = false,
    val archived: Boolean = false,
    val bookmarked: Boolean? = null,
    val liked: Boolean? = null,
    @SerialName("notification_level")
    val notificationLevel: Int? = null,
    val views: Int? = null,
    @SerialName("like_count")
    val likeCount: Int? = null,
    @Serializable(with = DiscourseTagNamesSerializer::class)
    val tags: List<String>? = null,
    @SerialName("category_id")
    val categoryId: Long = 0,
    @SerialName("has_accepted_answer")
    val hasAcceptedAnswer: Boolean? = null,
    @SerialName("can_have_answer")
    val canHaveAnswer: Boolean? = null,
    @SerialName("has_summary")
    val hasSummary: Boolean? = null,
    @SerialName("last_poster_username")
    val lastPosterUsername: String? = null,
    val posters: List<DiscourseTopicPoster> = emptyList(),
    @SerialName("poster_avatar_template")
    val posterAvatarTemplate: String? = null,
)
