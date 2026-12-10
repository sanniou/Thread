package ai.saniou.thread.feature.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Executes [AccountEffect]s and owns the account-sheet state.
 *
 * [start] is idempotent: it loads the source catalog once and keeps one account
 * subscription alive until the store leaves composition. Opening the sheet asks
 * for a fresh subscription so a catalog that finished initializing after the
 * first frame is still picked up. Login/switch/sign-out/verify run in [scope]; the
 * reducer applies optimistic changes and rolls them back on failure.
 *
 * Verification and credential reads are launched per account and never share a job: a slow
 * probe for one account must not cancel the probe of another.
 */
class AccountStore(
    private val dependencies: AccountDependencies,
    private val scope: CoroutineScope,
    initialState: AccountState = AccountState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<AccountState> = mutableState.asStateFlow()

    private var accountsJob: Job? = null
    private var loginJob: Job? = null
    private var loginGeneration: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        loadSources()
        subscribeAccounts()
    }

    /** Cancels account/login collection; the composition scope may call this on dispose. */
    fun stop() {
        accountsJob?.cancel()
        accountsJob = null
        cancelLogin()
        started = false
    }

    fun dispatch(event: AccountEvent) {
        if (event is AccountEvent.Close || event is AccountEvent.CancelLogin) {
            cancelLogin()
        }
        val reduction = AccountReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: AccountEffect) {
        when (effect) {
            is AccountEffect.ResolveStrategy -> dispatch(
                AccountEvent.StrategyLoaded(effect.sourceId, dependencies.strategy(effect.sourceId)),
            )

            AccountEffect.RefreshSources -> loadSources()
            AccountEffect.RefreshAccounts -> subscribeAccounts()
            is AccountEffect.Switch -> scope.launch {
                dependencies.switchAccount(effect.account.sourceId, effect.account.id).fold(
                    onSuccess = {
                        dispatch(AccountEvent.SwitchSucceeded(effect.account.id))
                    },
                    onFailure = {
                        dispatch(AccountEvent.SwitchFailed(it.message ?: "切换账户失败"))
                    },
                )
            }

            is AccountEffect.SignOut -> scope.launch {
                dependencies.signOut(effect.account.sourceId, effect.account.id).fold(
                    onSuccess = {
                        dispatch(AccountEvent.SignOutSucceeded(effect.account.id))
                    },
                    onFailure = {
                        dispatch(AccountEvent.SignOutFailed(it.message ?: "退出登录失败"))
                    },
                )
            }

            is AccountEffect.Login -> submitLogin(effect)
            is AccountEffect.LoadSiteCookies -> loadSiteCookies(effect)
            is AccountEffect.SiteCookieLogin -> submitSiteCookie(effect)
            is AccountEffect.QrImport -> submitQrImport(effect)
            is AccountEffect.Verify -> verify(effect.account)
            is AccountEffect.LoadCredential -> loadCredential(effect.account)
            is AccountEffect.Revoke -> revoke(effect.account)
        }
    }

    private fun verify(account: Account) {
        scope.launch {
            val result = runCatching {
                dependencies.verifyAccount(account.sourceId, account.id)
            }.getOrElse { error ->
                AccountVerification.Failed(error.message ?: "网络错误")
            }
            dispatch(AccountEvent.VerificationFinished(account.id, result))
        }
    }

    private fun loadCredential(account: Account) {
        scope.launch {
            dependencies.credential(account.sourceId, account.id).fold(
                onSuccess = { value ->
                    dispatch(AccountEvent.CredentialLoaded(account.id, value))
                },
                onFailure = {
                    dispatch(AccountEvent.CopyFailed(it.message ?: "无法读取登录凭据"))
                },
            )
        }
    }

    private fun revoke(account: Account) {
        scope.launch {
            dependencies.revoke(account.sourceId, account.id).fold(
                onSuccess = { dispatch(AccountEvent.RevokeSucceeded(account.id)) },
                onFailure = {
                    dispatch(AccountEvent.RevokeFailed(it.message ?: "站点未确认注销"))
                },
            )
        }
    }

    private fun loadSources() {
        runCatching { dependencies.sources() }.fold(
            onSuccess = { dispatch(AccountEvent.SourcesLoaded(it)) },
            onFailure = { dispatch(AccountEvent.AccountsFailed(it.message ?: "无法读取来源列表")) },
        )
    }

    private fun subscribeAccounts() {
        accountsJob?.cancel()
        accountsJob = scope.launch {
            dependencies.observeAccounts()
                .catch { error ->
                    dispatch(AccountEvent.AccountsFailed(error.message ?: "无法读取账户"))
                }
                .collect { accounts -> dispatch(AccountEvent.AccountsLoaded(accounts)) }
        }
    }

    private fun submitLogin(effect: AccountEffect.Login) {
        loginJob?.cancel()
        loginGeneration += 1
        val generation = loginGeneration
        loginJob = scope.launch {
            val result = dependencies.login(effect.sourceId, effect.inputs)
            if (generation != loginGeneration) return@launch
            result.fold(
                onSuccess = { dispatch(AccountEvent.LoginSucceeded(it)) },
                onFailure = {
                    dispatch(AccountEvent.LoginFailed(it.message ?: "登录失败"))
                },
            )
        }
    }

    /**
     * QR/paste import runs through the same login port (and therefore the same server probe),
     * but it must report into the QR sub-sheet: a rejection keeps the payload editable instead
     * of closing the account overlay.
     */
    private fun submitQrImport(effect: AccountEffect.QrImport) {
        loginJob?.cancel()
        loginGeneration += 1
        val generation = loginGeneration
        loginJob = scope.launch {
            val result = dependencies.login(effect.sourceId, effect.inputs)
            if (generation != loginGeneration) return@launch
            result.fold(
                onSuccess = { dispatch(AccountEvent.LoginSucceeded(it)) },
                onFailure = {
                    dispatch(AccountEvent.QrImportRejected(it.message ?: "导入失败"))
                },
            )
        }
    }

    private fun loadSiteCookies(effect: AccountEffect.LoadSiteCookies) {
        scope.launch {
            dependencies.siteCookies(effect.sourceId).fold(
                onSuccess = { cookies ->
                    dispatch(AccountEvent.SiteCookiesLoaded(effect.sourceId, cookies))
                },
                onFailure = { error ->
                    dispatch(AccountEvent.SiteCookiesFailed(error.message ?: "站点饼干读取失败"))
                },
            )
        }
    }

    /** Imports a site cookie through the same login port (and its server probe). */
    private fun submitSiteCookie(effect: AccountEffect.SiteCookieLogin) {
        loginJob?.cancel()
        loginGeneration += 1
        val generation = loginGeneration
        loginJob = scope.launch {
            val result = dependencies.login(
                effect.sourceId,
                mapOf("cookie" to effect.cookie),
            )
            if (generation != loginGeneration) return@launch
            result.fold(
                onSuccess = { dispatch(AccountEvent.SiteCookieLoginSucceeded(it)) },
                onFailure = { dispatch(AccountEvent.SiteCookieLoginFailed(it.message ?: "导入失败")) },
            )
        }
    }

    private fun cancelLogin() {
        loginJob?.cancel()
        loginJob = null
        loginGeneration += 1
    }
}
