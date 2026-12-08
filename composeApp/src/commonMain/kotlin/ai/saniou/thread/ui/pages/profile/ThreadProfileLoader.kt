package ai.saniou.thread.ui.pages.profile

import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import kotlinx.coroutines.flow.first

/**
 * Resolves the signed-in account's public profile through its source connector.
 *
 * A signed-in account whose source has no profile connector yields a dependency with a
 * null profile, which the page renders as "无资料" instead of an invented card. Loading
 * is on demand: the page is only built when the reader opens it.
 */
class ThreadProfileLoader(
    private val accountRepository: AccountRepository,
    private val connectorRegistry: ConnectorRegistry,
) {
    suspend fun load(): ThreadProfileDependencies {
        val account = accountRepository.getCurrentAccounts().first().firstOrNull()
            ?: return ThreadProfileDependencies(sourceName = "")
        val connector = connectorRegistry.userProfile(account.sourceId)
            ?: return ThreadProfileDependencies(sourceName = account.sourceId)
        val username = account.alias ?: account.uid
            ?: return ThreadProfileDependencies(sourceName = account.sourceId)
        val profile = connector.getProfile(username).getOrNull()
        return ThreadProfileDependencies(
            profile = profile,
            sourceName = account.sourceId,
        )
    }
}
