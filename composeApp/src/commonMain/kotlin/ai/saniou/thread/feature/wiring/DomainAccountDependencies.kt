package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Account as DomainAccount
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.CredentialRejectedException
import ai.saniou.thread.feature.account.AccountDependencies
import ai.saniou.thread.feature.account.AccountSource
import ai.saniou.thread.feature.account.SiteCookie
import ai.saniou.thread.feature.account.Account
import ai.saniou.thread.feature.account.AccountVerification
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/**
 * Production account port.
 *
 * - sources come from [SourceRepository]'s catalog and keep their real names and
 *   accents (spec §2.5);
 * - accounts are the union of every source's [AccountRepository.getAccounts]
 *   flow, so a DB write (login/sign-out/switch) re-emits without a manual refresh;
 * - login delegates to [LoginRepository], which persists the returned account;
 * - verification and credential reads are resolved per account at call time, so the
 *   probe/copy always uses what is stored right now.
 *
 * No account is synthesized here: an empty repository emits an empty list and the
 * sheet renders its login empty state.
 */
class DomainAccountDependencies(
    private val accountRepository: AccountRepository,
    private val loginRepository: LoginRepository,
    private val sourceRepository: SourceRepository,
    /** NMB's site-owned cookie list; null keeps every other graph honest. */
    private val nmbXdApi: ai.saniou.thread.data.source.nmb.remote.NmbXdApi? = null,
) : AccountDependencies {

    override fun sources(): List<AccountSource> =
        sourceRepository.getAvailableSources().map { source ->
            source.toAccountSource(
                supportsRevoke = loginRepository.supportsRevoke(source.id),
                supportsSiteCookies = source.id == "nmb" && nmbXdApi != null,
            )
        }

    override fun strategy(sourceId: String): LoginStrategy? =
        sourceRepository.getSource(sourceId)?.loginStrategy

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAccounts(): Flow<List<Account>> =
        sourceRepository.observeAvailableSources().flatMapLatest { sources ->
            if (sources.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(sources.map { source -> accountRepository.getAccounts(source.id) }) { perSource ->
                    perSource.flatMap { accounts -> accounts }.map(DomainAccount::toAccount)
                }
            }
        }

    override suspend fun switchAccount(sourceId: String, accountId: String): Result<Unit> =
        runCatching { accountRepository.switchAccount(sourceId, accountId) }

    override suspend fun signOut(sourceId: String, accountId: String): Result<Unit> =
        runCatching { accountRepository.deleteAccount(accountId) }

    override suspend fun login(sourceId: String, inputs: Map<String, String>): Result<Account> =
        runCatching { loginRepository.login(sourceId, inputs).toAccount() }

    /**
     * Reads NMB's own cookie list (`Member/User/Cookie/index.html`).
     *
     * The response's `success` is the site's verdict, not a transport detail: a refusal is
     * reported with its own message instead of becoming an empty list. Values are the
     * credentials and are handed straight to the login probe; the sheet never prints them.
     */
    override suspend fun siteCookies(sourceId: String): Result<List<SiteCookie>> = runCatching {
        if (sourceId != "nmb") {
            throw UnsupportedOperationException("来源 $sourceId 没有站点饼干列表")
        }
        val api = nmbXdApi ?: throw UnsupportedOperationException("当前图未接入 NMB 饼干接口")
        val response = api.getCookiesList()
        if (!response.success) {
            throw IllegalStateException(response.message.ifBlank { "站点拒绝读取饼干" })
        }
        response.cookies.map { cookie ->
            SiteCookie(id = cookie.id, name = cookie.name, value = cookie.value)
        }
    }

    /**
     * Re-checks the stored credential through the source's own login connector.
     *
     * The account is read from the repository at call time rather than carried in the UI state,
     * so the probe presents exactly what is stored. The three outcomes stay distinct: a server
     * refusal is [AccountVerification.Expired] (banner + re-login), a connector without a probe
     * is [AccountVerification.Unsupported] (silence), and anything else is a transport failure
     * that must not be mistaken for an expired login.
     */
    override suspend fun verifyAccount(
        sourceId: String,
        accountId: String,
    ): AccountVerification {
        val account = storedAccount(sourceId, accountId)
            ?: return AccountVerification.Failed("账户不存在")
        return loginRepository.verify(account).fold(
            onSuccess = { AccountVerification.Valid },
            onFailure = { error ->
                when (error) {
                    is CredentialRejectedException -> AccountVerification.Expired(
                        error.message ?: "登录已失效，请重新登录",
                    )

                    is UnsupportedOperationException -> AccountVerification.Unsupported(
                        error.message ?: "该来源无法校验登录状态",
                    )

                    else -> AccountVerification.Failed(error.message ?: "网络错误")
                }
            },
        )
    }

    /**
     * The stored raw credential, for the explicit copy action only.
     *
     * Read straight from the repository (not from the sheet's state) so the UI never holds it
     * and a stale row cannot hand out a credential that was replaced in the meantime.
     */
    override suspend fun credential(sourceId: String, accountId: String): Result<String> =
        runCatching {
            val value = storedAccount(sourceId, accountId)?.value.orEmpty()
            require(value.isNotBlank()) { "该账户没有可复制的凭据" }
            value
        }

    /**
     * Invalidates the stored credential on the source's server. The local row is untouched: that
     * is [signOut]'s job, and conflating the two would make an unconfirmed revoke look like a
     * successful sign-out.
     */
    override suspend fun revoke(sourceId: String, accountId: String): Result<Unit> {
        val account = storedAccount(sourceId, accountId)
            ?: return Result.failure(IllegalStateException("账户不存在"))
        return loginRepository.revoke(account)
    }

    private suspend fun storedAccount(sourceId: String, accountId: String): DomainAccount? =
        accountRepository.getAccounts(sourceId).first().firstOrNull { it.id == accountId }
}

/** Source identity for the account sheet; the accent table owns the color mapping. */
fun Source.toAccountSource(
    supportsRevoke: Boolean = false,
    supportsSiteCookies: Boolean = false,
): AccountSource = AccountSource(
    id = id,
    name = name,
    accent = SourceIdentityTable.accentFor(id),
    supportsLogin = capabilities.supportsLogin,
    supportsRevoke = supportsRevoke,
    supportsSiteCookies = supportsSiteCookies,
)

/**
 * Real account fields only: alias, then uid, then the local row id. The cookie or
 * token in [DomainAccount.value] is never used as a label.
 */
fun DomainAccount.toAccount(): Account {
    val alias = alias?.trim()?.takeIf { it.isNotEmpty() }
    val uid = uid?.trim()?.takeIf { it.isNotEmpty() }
    return Account(
        id = id,
        sourceId = sourceId,
        displayName = alias ?: uid ?: id,
        detail = uid?.takeIf { alias != null }?.let { "UID $it" },
        isCurrent = isCurrent,
    )
}
