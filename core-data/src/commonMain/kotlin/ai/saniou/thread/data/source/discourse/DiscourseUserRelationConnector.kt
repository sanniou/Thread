package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile

/**
 * Follow / unfollow of another Discourse user, plus the minimal relation profile.
 *
 * ## Why this connector exists
 * The site's profile payload already reports `can_follow` / `is_followed`, but the page needs a
 * writer to make the button real. `discourse-follow` mounts the verb on a bare path
 * (`PUT|DELETE /follow/{username}`), so this is a `UserRelationConnector` and not a profile
 * method: the adapter resolves follow through `registry.userRelation(sourceId)`, exactly like
 * Tieba.
 *
 * ## Honest failure
 * The plugin is optional. When a site does not have it installed the route 404s; the connector
 * keeps that as a failure with the site's own text (or the plugin message) so the page shows a
 * banner instead of silently flipping the button. `DiscourseSource` only advertises
 * `supportsUserFollow` together with this connector, and the page additionally requires the
 * payload's `can_follow != false`.
 *
 * ## Profile read
 * [getProfile] reads `GET /u/{username}.json` — the only user route this connector may use. The
 * adapter prefers `UserProfileConnector` whenever it exists, so this read only happens on a
 * deployment that registered the relation connector without a profile connector.
 */
class DiscourseUserRelationConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : UserRelationConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> =
        discourseCall { context.api.getUser(userId) }.map { response ->
            val user = response.user
            UserRelationProfile(
                userId = userId,
                name = user.name?.takeIf { it.isNotBlank() } ?: user.username,
                avatar = user.avatarTemplate?.avatarUrlOrNull(context.baseUrl),
                intro = user.bioExcerpt?.takeIf { it.isNotBlank() },
                isFollowing = user.isFollowed == true,
                fansCount = user.totalFollowers?.toLong(),
                followCount = user.totalFollowing?.toLong(),
            )
        }

    override suspend fun follow(userId: String): Result<String> {
        if (userId.isBlank()) {
            return Result.failure(IllegalArgumentException("用户 ID 不能为空"))
        }
        return discourseCall { context.api.followUser(userId) }
            .map { "已关注" }
    }

    override suspend fun unfollow(userId: String): Result<String> {
        if (userId.isBlank()) {
            return Result.failure(IllegalArgumentException("用户 ID 不能为空"))
        }
        return discourseCall { context.api.unfollowUser(userId) }
            .map { "已取消关注" }
    }
}

/**
 * `avatar_template` is a site-relative path with a `{size}` placeholder.
 *
 * A blank template stays `null` rather than becoming the base URL, which would render a broken
 * image instead of the initials fallback.
 */
private fun String.avatarUrlOrNull(baseUrl: String): String? =
    takeIf { it.isNotBlank() }
        ?.replace("{size}", "80")
        ?.resolveDiscourseUrl(baseUrl)
