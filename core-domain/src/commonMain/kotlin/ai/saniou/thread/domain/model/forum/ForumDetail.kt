package ai.saniou.thread.domain.model.forum

/**
 * Read-only forum detail (吧资料) shown from a channel or topic header.
 *
 * Deliberately carries no admin/bawu action state: Thread only surfaces the
 * public profile of a forum (intro, counts, current user's level, members).
 */
data class ForumDetail(
    val channelId: String,
    val forumName: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    /** Forum intro (吧简介), plain text. */
    val intro: String? = null,
    val memberCount: Long? = null,
    val threadCount: Long? = null,
    val postCount: Long? = null,
    /** Whether the signed-in user follows this forum, when the source tells us. */
    val isFollowed: Boolean = false,
    /** Signed-in user's level in this forum (1..N), when available. */
    val level: Int? = null,
    val levelName: String? = null,
    /** Public member preview (no bawu actions). */
    val members: List<ForumMember> = emptyList(),
    /** Hot threads embedded in the detail payload. */
    val threads: List<Topic> = emptyList(),
)

data class ForumMember(
    val userId: String,
    val name: String,
    val avatarUrl: String? = null,
    val level: Int? = null,
)
