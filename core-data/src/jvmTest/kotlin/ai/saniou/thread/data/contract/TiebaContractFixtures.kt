package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Deterministic Tieba credentials for contract fixtures. Never use production cookies here;
 * every value is a synthetic marker that a test can assert without leaking a credential.
 */
internal fun fixtureTiebaParameterProvider(
    bduss: String = "fixture-bduss",
    stoken: String = "fixture-stoken",
    uid: String = "fixture-uid",
    tbs: String = "fixture-tbs",
): TiebaParameterProvider = TiebaParameterProvider(FixtureAccountRepository()).apply {
    updateCredentials(bduss = bduss, stoken = stoken, uid = uid, tbs = tbs)
}

private class FixtureAccountRepository : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
