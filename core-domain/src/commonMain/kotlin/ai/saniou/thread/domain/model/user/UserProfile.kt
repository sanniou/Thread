package ai.saniou.thread.domain.model.user

import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import kotlin.time.Instant

/**
 * Public user profile (`/u/{username}.json` / `/u/{username}/card.json`).
 *
 * The same shape is used for the full profile and the lighter user card; fields the card
 * serializer does not return stay `null`.
 */
data class UserProfile(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatar: String? = null,
    val title: String? = null,
    val bio: String? = null,
    val bioExcerpt: String? = null,
    val trustLevel: Int = 0,
    val admin: Boolean = false,
    val moderator: Boolean = false,
    val createdAt: Instant? = null,
    val lastSeenAt: Instant? = null,
    val lastPostedAt: Instant? = null,
    val topicCount: Int? = null,
    val postCount: Int? = null,
    val likesGiven: Int? = null,
    val likesReceived: Int? = null,
    val website: String? = null,
    val location: String? = null,
    val cardBackgroundUrl: String? = null,
    val isFollowed: Boolean? = null,
    val canFollow: Boolean? = null,
    val followerCount: Int? = null,
    val followingCount: Int? = null,
    /** Post count inside a requested topic (`include_post_count_for`), keyed by topic id. */
    val topicPostCounts: Map<String, Int> = emptyMap(),
)

/** Aggregate profile statistics plus the summary's top topics/replies. */
data class UserSummary(
    val daysVisited: Int = 0,
    val postsReadCount: Int = 0,
    val topicsEntered: Int = 0,
    val likesGiven: Int = 0,
    val likesReceived: Int = 0,
    val topicCount: Int = 0,
    val postCount: Int = 0,
    val timeReadSeconds: Long = 0,
    val bookmarkCount: Int = 0,
    val topTopics: List<Topic> = emptyList(),
    val topReplies: List<Comment> = emptyList(),
)

/** One row of the user activity stream (`/user_actions.json`). */
data class UserActionItem(
    val kind: String,
    val topicId: String,
    val postNumber: Int,
    val postId: String? = null,
    val title: String = "",
    val excerpt: String = "",
    val username: String,
    val name: String? = null,
    val avatar: String? = null,
    val slug: String = "",
    val createdAt: Instant,
    /** Source URL for the action target, when the connector can build one. */
    val url: String? = null,
)
