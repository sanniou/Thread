package ai.saniou.thread.domain.model.user

import kotlin.time.Instant

/**
 * One badge earned by a user, or one entry of the site-wide badge catalog.
 *
 * [iconUrl] is a real icon URL when the source exposes one; sources whose badges use a
 * font/icon name (Discourse `icon`) put that name here instead so the UI can still render it.
 * Catalog entries have no [grantedAt]/[count]; user entries have no per-badge total.
 */
data class UserBadge(
    val id: String,
    val name: String,
    val description: String = "",
    val iconUrl: String? = null,
    val imageUrl: String? = null,
    val badgeTypeId: Int = 0,
    val grantedAt: Instant? = null,
    val count: Int? = null,
    val longDescription: String? = null,
)

/** A page of badges; [total] is the number of entries the source reported, when known. */
data class UserBadgePage(
    val badges: List<UserBadge> = emptyList(),
    val total: Int? = null,
)

/** One row of a follower/following list. */
data class FollowUser(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatar: String? = null,
    val title: String? = null,
    val bio: String? = null,
)

/** One page of follower/following users. */
data class FollowListPage(
    val users: List<FollowUser> = emptyList(),
    val page: Int = 0,
    val more: Boolean = false,
)

/** An invite link or pending email invite of the authenticated user. */
data class InviteLink(
    val id: String,
    val email: String? = null,
    val redeemedCount: Int = 0,
    val maxRedemptions: Int? = null,
    val expiresAt: Instant? = null,
    val createdAt: Instant? = null,
    val url: String? = null,
)
