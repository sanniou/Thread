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
 *
 * Every optional member defaults to a **named failure**, never to success: a source without a
 * verification probe or without a readable credential must be told apart from one that answered.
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

    /**
     * Asks the source whether [accountId]'s stored credential still works.
     *
     * Returns [AccountVerificationV2.Unsupported] (not a failure) when the source has no
     * "who am I" endpoint, so the sheet can stay silent instead of inventing an expiry.
     */
    suspend fun verifyAccount(sourceId: String, accountId: String): AccountVerificationV2 =
        AccountVerificationV2.Unsupported("该来源无法校验登录状态")

    /**
     * The raw stored credential for the explicit copy action.
     *
     * Only called after the reader confirmed the warning dialog; the value goes straight to the
     * clipboard and is cleared from the state by [AccountEventV2.CopyHandled].
     */
    suspend fun credential(sourceId: String, accountId: String): Result<String> =
        Result.failure(UnsupportedOperationException("该来源无法导出登录凭据"))

    /**
     * Invalidates [accountId]'s credential on the source's server.
     *
     * Distinct from [signOut]: the local row survives, because the reader may still want to see
     * which account existed. Only called for sources whose [AccountSourceV2.supportsRevoke] is
     * true, and only success is reported as success.
     */
    suspend fun revoke(sourceId: String, accountId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("该来源不支持在站点注销凭据"))
}
