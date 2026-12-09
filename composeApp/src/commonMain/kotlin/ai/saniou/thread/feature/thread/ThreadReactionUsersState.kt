package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable

/** One reader in the who-reacted list. */
@Immutable
data class ThreadReactionUser(
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** One reaction id with its server count and the readers the endpoint returned. */
@Immutable
data class ThreadReactionUsersGroup(
    val id: String,
    val count: Long = 0,
    val users: List<ThreadReactionUser> = emptyList(),
)

/**
 * Who-reacted panel of one post.
 *
 * [targetPostId] is the post whose panel is open (`null` = closed). The groups are loaded on
 * demand, so a post whose panel was never opened carries no state and fires no request. Each
 * group's `count` is the server total; `users` may be shorter because the plugin pages the
 * readers, and the panel prints the count rather than claiming the list is complete.
 */
@Immutable
data class ThreadReactionUsersState(
    val targetPostId: String? = null,
    val groups: List<ThreadReactionUsersGroup> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)
