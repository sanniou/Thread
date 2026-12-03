package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateInviteRequest
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.source.InviteConnector
import kotlin.time.Instant

/**
 * Pending invite links of the signed-in Discourse user.
 *
 * Listing uses `GET /u/{username}/invited/pending` because Discourse has no `GET /invites`
 * route; the current username is resolved from `/session/current.json` first.
 */
class DiscourseInviteConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : InviteConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun list(): Result<List<InviteLink>> {
        val session = discourseCall { context.api.getCurrentSession() }.getOrElse {
            return Result.failure(it)
        }
        val username = session.currentUser?.username?.takeIf(String::isNotBlank)
            ?: return Result.failure(
                IllegalStateException("Discourse invites require a signed-in user"),
            )
        return discourseCall { context.api.getPendingInvites(username) }
            .map { response -> response.invites.map { it.toDomain(context.baseUrl) } }
    }

    override suspend fun create(
        email: String?,
        maxRedemptions: Int?,
        expiresAt: Instant?,
    ): Result<InviteLink> = discourseCall {
        context.api.createInvite(
            DiscourseCreateInviteRequest(
                email = email?.trim()?.takeIf(String::isNotBlank),
                maxRedemptionsAllowed = maxRedemptions,
                expiresAt = expiresAt?.toString(),
            ),
        )
    }.map { it.toDomain(context.baseUrl) }

    override suspend fun revoke(id: String): Result<Unit> {
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Invite id is required"))
        return discourseCall { context.api.revokeInvite(id) }
    }
}
