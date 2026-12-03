package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /user-badges/{username}.json?grouped=true`.
 *
 * `user_badges` entries nest the badge definition (`badge`); older/other deployments also put a
 * `badges` lookup table at the top level, so both shapes are tolerated by the mapper.
 */
@Serializable
data class DiscourseUserBadgesResponse(
    @SerialName("user_badges")
    val userBadges: List<DiscourseDetailedUserBadge> = emptyList(),
    val badges: List<DiscourseBadge> = emptyList(),
)

/** One granted badge (`DetailedUserBadgeSerializer`). */
@Serializable
data class DiscourseDetailedUserBadge(
    val id: Long = 0,
    @SerialName("badge_id")
    val badgeId: Long? = null,
    @SerialName("granted_at")
    val grantedAt: String? = null,
    val count: Int? = null,
    val badge: DiscourseBadge? = null,
)

/** `GET /badges.json`. */
@Serializable
data class DiscourseBadgesResponse(
    val badges: List<DiscourseBadge> = emptyList(),
)

/**
 * Badge definition (`BadgeSerializer`). `badge_type` is always embedded by the public
 * serializer; `badge_type_id` appears in some responses and is used when present.
 */
@Serializable
data class DiscourseBadge(
    val id: Long = 0,
    val name: String = "",
    val description: String? = null,
    @SerialName("badge_type_id")
    val badgeTypeId: Int? = null,
    @SerialName("badge_type")
    val badgeType: DiscourseBadgeType? = null,
    val icon: String? = null,
    @SerialName("icon_url")
    val iconUrl: String? = null,
    @SerialName("image_url")
    val imageUrl: String? = null,
    @SerialName("grant_count")
    val grantCount: Int? = null,
    @SerialName("long_description")
    val longDescription: String? = null,
)

@Serializable
data class DiscourseBadgeType(
    val id: Int = 0,
    val name: String? = null,
)

/**
 * One row of `GET /u/{username}/follow/followers|following` (discourse-follow plugin).
 * The plugin serializes `BasicUserSerializer`, so only id/username/name/avatar are present.
 */
@Serializable
data class DiscourseFollowUser(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
    val title: String? = null,
)

/**
 * `GET /u/{username}/invited/pending` (users#invited). Pending invites only; redeemed users
 * come from the same route with the `redeemed` filter and are not invite links.
 */
@Serializable
data class DiscoursePendingInvitesResponse(
    val invites: List<DiscourseInvite> = emptyList(),
    @SerialName("can_see_invite_details")
    val canSeeInviteDetails: Boolean? = null,
)

/**
 * `InviteSerializer`. `link` and `redemption_count` require invite-detail permission; `link`
 * falls back to `invite_key` when the caller may not see the full URL.
 */
@Serializable
data class DiscourseInvite(
    val id: Long = 0,
    val email: String? = null,
    @SerialName("invite_key")
    val inviteKey: String? = null,
    val link: String? = null,
    @SerialName("redemption_count")
    val redemptionCount: Int? = null,
    @SerialName("redeemed_count")
    val redeemedCount: Int? = null,
    @SerialName("max_redemptions_allowed")
    val maxRedemptionsAllowed: Int? = null,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    val expired: Boolean? = null,
    @SerialName("can_delete_invite")
    val canDeleteInvite: Boolean? = null,
)

/** Body of `POST /invites.json` (`InvitesController#create`). */
@Serializable
data class DiscourseCreateInviteRequest(
    val email: String? = null,
    @SerialName("max_redemptions_allowed")
    val maxRedemptionsAllowed: Int? = null,
    @SerialName("expires_at")
    val expiresAt: String? = null,
)
