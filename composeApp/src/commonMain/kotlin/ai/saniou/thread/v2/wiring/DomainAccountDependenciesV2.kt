package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.account.AccountDependenciesV2
import ai.saniou.thread.v2.account.AccountSourceV2
import ai.saniou.thread.v2.account.AccountV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * Production account port.
 *
 * - sources come from [SourceRepository]'s catalog and keep their real names and
 *   accents (spec §2.5);
 * - accounts are the union of every source's [AccountRepository.getAccounts]
 *   flow, so a DB write (login/sign-out/switch) re-emits without a manual refresh;
 * - login delegates to [LoginRepository], which persists the returned account.
 *
 * No account is synthesized here: an empty repository emits an empty list and the
 * sheet renders its login empty state.
 */
class DomainAccountDependenciesV2(
    private val accountRepository: AccountRepository,
    private val loginRepository: LoginRepository,
    private val sourceRepository: SourceRepository,
) : AccountDependenciesV2 {

    override fun sources(): List<AccountSourceV2> =
        sourceRepository.getAvailableSources().map(Source::toAccountSourceV2)

    override fun strategy(sourceId: String): LoginStrategy? =
        sourceRepository.getSource(sourceId)?.loginStrategy

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAccounts(): Flow<List<AccountV2>> =
        sourceRepository.observeAvailableSources().flatMapLatest { sources ->
            if (sources.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(sources.map { source -> accountRepository.getAccounts(source.id) }) { perSource ->
                    perSource.flatMap { accounts -> accounts }.map(Account::toAccountV2)
                }
            }
        }

    override suspend fun switchAccount(sourceId: String, accountId: String): Result<Unit> =
        runCatching { accountRepository.switchAccount(sourceId, accountId) }

    override suspend fun signOut(sourceId: String, accountId: String): Result<Unit> =
        runCatching { accountRepository.deleteAccount(accountId) }

    override suspend fun login(sourceId: String, inputs: Map<String, String>): Result<AccountV2> =
        runCatching { loginRepository.login(sourceId, inputs).toAccountV2() }
}

/** Source identity for the account sheet; the accent table owns the color mapping. */
fun Source.toAccountSourceV2(): AccountSourceV2 = AccountSourceV2(
    id = id,
    name = name,
    accent = SourceIdentityTableV2.accentFor(id),
    supportsLogin = capabilities.supportsLogin,
)

/**
 * Real account fields only: alias, then uid, then the local row id. The cookie or
 * token in [Account.value] is never used as a label.
 */
fun Account.toAccountV2(): AccountV2 {
    val alias = alias?.trim()?.takeIf { it.isNotEmpty() }
    val uid = uid?.trim()?.takeIf { it.isNotEmpty() }
    return AccountV2(
        id = id,
        sourceId = sourceId,
        displayName = alias ?: uid ?: id,
        detail = uid?.takeIf { alias != null }?.let { "UID $it" },
        isCurrent = isCurrent,
    )
}
