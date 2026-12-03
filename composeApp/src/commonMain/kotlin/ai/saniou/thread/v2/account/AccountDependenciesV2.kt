package ai.saniou.thread.v2.account

import ai.saniou.thread.domain.model.user.LoginStrategy
import kotlinx.coroutines.flow.Flow

/**
 * The narrow port the account overlay needs. The production adapter joins
 * [ai.saniou.thread.domain.repository.AccountRepository],
 * [ai.saniou.thread.domain.repository.LoginRepository] and
 * [ai.saniou.thread.domain.repository.SourceRepository]; previews and tests
 * supply in-memory fakes.
 *
 * Accounts are observed as one flat stream because the sheet groups them by
 * `sourceId` itself; the repository is free to emit per source.
 */
interface AccountDependenciesV2 {
    /** Sources that can own accounts, in catalog order. */
    fun sources(): List<AccountSourceV2>

    /** Login strategy for one source, or null when the source cannot log in. */
    fun strategy(sourceId: String): LoginStrategy?

    /** Live accounts across every source, current flags included. */
    fun observeAccounts(): Flow<List<AccountV2>>

    suspend fun switchAccount(sourceId: String, accountId: String): Result<Unit>

    /** Deletes the stored credential for [accountId]. */
    suspend fun signOut(sourceId: String, accountId: String): Result<Unit>

    suspend fun login(sourceId: String, inputs: Map<String, String>): Result<AccountV2>
}
