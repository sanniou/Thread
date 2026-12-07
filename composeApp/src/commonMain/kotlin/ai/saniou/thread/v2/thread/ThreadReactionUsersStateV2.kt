package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/** One reader in the who-reacted list. */
@Immutable
data class ThreadReactionUserV2(
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** One reaction id with its server count and the readers the endpoint returned. */
@Immutable
data class ThreadReactionUsersGroupV2(
    val id: String,
    val count: Long = 0,
    val users: List<ThreadReactionUserV2> = emptyList(),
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
data class ThreadReactionUsersStateV2(
    val targetPostId: String? = null,
    val groups: List<ThreadReactionUsersGroupV2> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)
