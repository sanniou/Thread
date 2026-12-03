package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.invites.InviteV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.invites.InvitesUnsupportedExceptionV2
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException

/**
 * Production invite port: `ConnectorRegistry.invites(sourceId)` plus the source
 * capability. The sheet is only offered for sources that declare
 * `supportsInvites` and register an invite connector; a signed-in account is
 * still required by the connector and its error is surfaced verbatim.
 *
 * Availability deliberately does not consult an account repository: `available`
 * is a pure function of the catalog, while "am I signed in" is known by the
 * shell before it passes a [sourceId] to the Settings entry.
 */
class DomainInvitesDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val onCopy: (String) -> Unit = {},
    private val nowMs: () -> Long = { currentTimeMs() },
) : InvitesDependenciesV2 {

    override fun available(sourceId: String): Boolean {
        if (sourceId.isBlank()) return false
        val source = sourceRepository.getSource(sourceId) ?: return false
        return source.capabilities.supportsInvites && registry.invites(sourceId) != null
    }

    override suspend fun list(sourceId: String): Result<List<InviteV2>> {
        val connector = registry.invites(sourceId)
            ?: return Result.failure(InvitesUnsupportedExceptionV2())
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsInvites != true) {
            return Result.failure(InvitesUnsupportedExceptionV2())
        }
        val now = nowMs()
        return try {
            connector.list().map { invites -> invites.map { it.toInviteV2(now) } }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun create(
        sourceId: String,
        email: String?,
        maxRedemptions: Int?,
        expiresDays: Int?,
    ): Result<InviteV2> {
        val connector = registry.invites(sourceId)
            ?: return Result.failure(InvitesUnsupportedExceptionV2())
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsInvites != true) {
            return Result.failure(InvitesUnsupportedExceptionV2())
        }
        if (email != null && email.isBlank()) {
            return Result.failure(IllegalArgumentException("邮箱不能为空"))
        }
        if (maxRedemptions != null && maxRedemptions <= 0) {
            return Result.failure(IllegalArgumentException("最大使用次数必须大于 0"))
        }
        if (expiresDays != null && expiresDays <= 0) {
            return Result.failure(IllegalArgumentException("有效期必须大于 0 天"))
        }
        val now = nowMs()
        val expiresAt: Instant? = expiresDays?.let { days ->
            Instant.fromEpochMilliseconds(now + days.days.inWholeMilliseconds)
        }
        return try {
            connector.create(
                email = email?.trim()?.takeIf { it.isNotEmpty() },
                maxRedemptions = maxRedemptions,
                expiresAt = expiresAt,
            ).map { it.toInviteV2(now) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun revoke(sourceId: String, inviteId: String): Result<Unit> {
        val connector = registry.invites(sourceId)
            ?: return Result.failure(InvitesUnsupportedExceptionV2())
        if (sourceRepository.getSource(sourceId)?.capabilities?.supportsInvites != true) {
            return Result.failure(InvitesUnsupportedExceptionV2())
        }
        if (inviteId.isBlank()) {
            return Result.failure(IllegalArgumentException("邀请 ID 不能为空"))
        }
        return try {
            connector.revoke(inviteId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override fun copy(text: String) = onCopy(text)
}

@OptIn(ExperimentalTime::class)
private fun InviteLink.toInviteV2(nowMs: Long): InviteV2 = InviteV2(
    id = id,
    email = email?.takeIf { it.isNotBlank() },
    url = url?.takeIf { it.isNotBlank() },
    redeemedCount = redeemedCount.coerceAtLeast(0),
    maxRedemptions = maxRedemptions?.takeIf { it > 0 },
    createdLabel = createdAt
        ?.takeIf { it.toEpochMilliseconds() > 0L }
        ?.let { relativeTimeLabelV2(nowMs, it.toEpochMilliseconds()) },
    expiresLabel = expiresAt?.let { expires ->
        val remaining = expires.toEpochMilliseconds() - nowMs
        if (remaining <= 0L) {
            "已过期"
        } else {
            "${(remaining / 86_400_000L).coerceAtLeast(1L)} 天后过期"
        }
    },
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
