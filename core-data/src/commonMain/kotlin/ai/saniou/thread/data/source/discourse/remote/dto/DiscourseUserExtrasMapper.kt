package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserBadgePage
import kotlin.time.Instant

/**
 * Maps `GET /user-badges/{username}.json` into granted badges.
 *
 * The badge definition normally sits inside each grant; when it is missing the top-level
 * `badges` lookup is used. Grants without any badge definition are skipped because there is
 * nothing presentable (no name/description) to show.
 */
internal fun DiscourseUserBadgesResponse.toDomainBadges(baseUrl: String): List<UserBadge> {
    val catalog = badges.associateBy { it.id }
    return userBadges.mapNotNull { grant ->
        val badge = grant.badge ?: grant.badgeId?.let(catalog::get)
        badge?.toDomain(
            baseUrl = baseUrl,
            grantedAt = grant.grantedAt.parseInstantOrNull(),
            count = grant.count,
        )
    }
}

/** Maps `GET /badges.json` into a catalog page. Catalog entries carry no grant time/count. */
internal fun DiscourseBadgesResponse.toDomainPage(baseUrl: String): UserBadgePage = UserBadgePage(
    badges = badges.map { it.toDomain(baseUrl, grantedAt = null, count = null) },
    total = badges.size,
)

internal fun DiscourseBadge.toDomain(
    baseUrl: String,
    grantedAt: Instant?,
    count: Int?,
): UserBadge = UserBadge(
    id = id.toString(),
    name = name,
    description = description.orEmpty(),
    // `icon` is a Font Awesome name on Discourse, not a URL; keep it as a last-resort identifier.
    iconUrl = iconUrl?.resolveDiscourseUrl(baseUrl)?.takeIf(String::isNotBlank)
        ?: icon?.takeIf(String::isNotBlank),
    imageUrl = imageUrl?.resolveDiscourseUrl(baseUrl)?.takeIf(String::isNotBlank),
    badgeTypeId = badgeTypeId ?: badgeType?.id ?: 0,
    grantedAt = grantedAt,
    count = count,
    longDescription = longDescription,
)

/** Maps one follower/following list. The plugin endpoint is not paginated (`more` is false). */
internal fun List<DiscourseFollowUser>.toDomainPage(page: Int, baseUrl: String): FollowListPage =
    FollowListPage(
        users = map { it.toDomain(baseUrl) },
        page = page,
        more = false,
    )

internal fun DiscourseFollowUser.toDomain(baseUrl: String): FollowUser = FollowUser(
    id = id.toString(),
    username = username,
    name = name,
    avatar = avatarTemplate?.replace("{size}", "96")?.resolveDiscourseUrl(baseUrl),
    title = title,
    // The follow-list serializer is BasicUserSerializer: it has no bio field.
    bio = null,
)

internal fun DiscourseInvite.toDomain(baseUrl: String): InviteLink = InviteLink(
    id = id.toString(),
    email = email,
    redeemedCount = redemptionCount ?: redeemedCount ?: 0,
    maxRedemptions = maxRedemptionsAllowed,
    expiresAt = expiresAt.parseInstantOrNull(),
    createdAt = createdAt.parseInstantOrNull(),
    url = link?.resolveDiscourseUrl(baseUrl)?.takeIf(String::isNotBlank)
        ?: inviteKey?.takeIf(String::isNotBlank)?.let { "$baseUrl/invites/$it" },
)
