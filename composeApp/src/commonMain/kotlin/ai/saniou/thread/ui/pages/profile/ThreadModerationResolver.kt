package ai.saniou.thread.ui.pages.profile

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.profile.PendingPost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Resolves whether one signed-in account may see 举报与审核, and what it may do there.
 *
 * Split from [ThreadProfileLoader] because the answer is a *capability* question rather than a
 * profile read, and the loader is already the largest file in this package.
 */
internal class ThreadModerationResolver(
    private val accountRepository: AccountRepository,
    private val connectorRegistry: ConnectorRegistry,
) {
    /**
     * The owner's moderation queue for [sourceId], or `null` when this account cannot serve it.
     *
     * Four facts must all hold, and each is checkable rather than assumed: the source declares
     * `supportsPendingPosts`, a `UserProfileConnector` is registered (the queue lives on that
     * connector), a signed-in account resolves to a real username the route accepts, and the
     * server's own profile payload marks that account as staff (`moderator` or `admin`). A null
     * answer removes the 举报与审核 section instead of painting a queue that can only fail.
     *
     * The queue stays *self*-scoped even for staff: the connectors expose no staff-wide review
     * list, so [ThreadModerationSupport.staffLabel] only lets the panel say that plainly.
     */
    suspend fun support(sourceId: String? = null): ThreadModerationSupport? {
        val accounts = accountRepository.getCurrentAccounts().first()
        val account = accounts.firstOrNull { sourceId == null || it.sourceId == sourceId }
            ?: return null
        val source = connectorRegistry.source(account.sourceId) ?: return null
        if (!source.capabilities.supportsPendingPosts) return null
        val connector = connectorRegistry.userProfile(account.sourceId) ?: return null
        val candidates = account.accountLookupNames()
        if (candidates.isEmpty()) return null
        val profile = try {
            firstProfile(connector, candidates)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            // No profile card means no server-declared role, and the staff flag is the gate.
            return null
        }
        val staffLabel = when {
            profile.admin -> "管理员"
            profile.moderator -> "版主"
            else -> return null
        }
        val username = profile.username.takeIf { it.isNotBlank() }
            ?: candidates.firstOrNull()
            ?: return null
        return ThreadModerationSupport(
            sourceId = account.sourceId,
            username = username,
            staffLabel = staffLabel,
            load = {
                val nowMs = Clock.System.now().toEpochMilliseconds()
                connector.getPendingPosts(username).map { posts ->
                    posts.map { post ->
                        PendingPost.from(
                            post = post,
                            timeLabel = post.createdAt?.let { created ->
                                relativeTimeLabel(nowMs, created.toEpochMilliseconds())
                            },
                        )
                    }
                }
            },
            withdraw = { reviewableId -> connector.withdrawPendingPost(reviewableId) },
        )
    }

    /** The first identity the account carries that the server answers a profile for. */
    private suspend fun firstProfile(
        connector: UserProfileConnector,
        candidates: List<String>,
    ) = candidates.firstNotNullOfOrNull { candidate ->
        connector.getProfile(candidate).getOrNull()
    } ?: throw IllegalStateException("没有匹配到该账号的资料")
}

/** Every identity an account really carries, in the order the connectors try them. */
internal fun Account.accountLookupNames(): List<String> =
    listOfNotNull(alias, uid)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
