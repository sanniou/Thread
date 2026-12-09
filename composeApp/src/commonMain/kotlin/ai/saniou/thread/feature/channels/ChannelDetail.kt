package ai.saniou.thread.feature.channels

import androidx.compose.runtime.Immutable

/**
 * Read-only forum detail (吧资料) as the Channels page shows it.
 *
 * Every field mirrors `ForumDetail`/`ForumMember` one-to-one; nothing is derived
 * here except [title]. Connectors that do not expose this capability never reach
 * this sheet, and the port returns `null` when the source knows no detail for the
 * channel, so the page can say "unavailable" instead of inventing rows.
 */
@Immutable
data class ChannelDetail(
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
    /** Public member preview; the connector decides how many. */
    val members: List<ChannelMember> = emptyList(),
    /** Hot threads embedded in the detail payload, mapped like channel topics. */
    val threads: List<ChannelTopic> = emptyList(),
) {
    val title: String
        get() = displayName?.takeIf { it.isNotBlank() } ?: forumName

    /** Real stat rows in display order; a missing count is simply absent. */
    val stats: List<Pair<String, Long>>
        get() = buildList {
            memberCount?.let { add("成员" to it) }
            threadCount?.let { add("主题" to it) }
            postCount?.let { add("回复" to it) }
        }
}

/** One public member preview (no bawu/admin actions). */
@Immutable
data class ChannelMember(
    val userId: String,
    val name: String,
    val avatarUrl: String? = null,
    val level: Int? = null,
)

/** Lifecycle of the one forum-detail sheet the page can have open. */
enum class ChannelDetailPhase { Idle, Loading, Ready, Error }