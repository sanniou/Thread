package ai.saniou.thread.v2.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Executes [AccountEffectV2]s and owns the account-sheet state.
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
class AccountStoreV2(
    private val dependencies: AccountDependenciesV2,
    private val scope: CoroutineScope,
    initialState: AccountStateV2 = AccountStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<AccountStateV2> = mutableState.asStateFlow()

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

    fun dispatch(event: AccountEventV2) {
        if (event is AccountEventV2.Close || event is AccountEventV2.CancelLogin) {
            cancelLogin()
        }
        val reduction = AccountReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: AccountEffectV2) {
        when (effect) {
            is AccountEffectV2.ResolveStrategy -> dispatch(
                AccountEventV2.StrategyLoaded(effect.sourceId, dependencies.strategy(effect.sourceId)),
            )

            AccountEffectV2.RefreshSources -> loadSources()
            AccountEffectV2.RefreshAccounts -> subscribeAccounts()
            is AccountEffectV2.Switch -> scope.launch {
                dependencies.switchAccount(effect.account.sourceId, effect.account.id).fold(
                    onSuccess = {
                        dispatch(AccountEventV2.SwitchSucceeded(effect.account.id))
                    },
                    onFailure = {
                        dispatch(AccountEventV2.SwitchFailed(it.message ?: "切换账户失败"))
                    },
                )
            }

            is AccountEffectV2.SignOut -> scope.launch {
                dependencies.signOut(effect.account.sourceId, effect.account.id).fold(
                    onSuccess = {
                        dispatch(AccountEventV2.SignOutSucceeded(effect.account.id))
                    },
                    onFailure = {
                        dispatch(AccountEventV2.SignOutFailed(it.message ?: "退出登录失败"))
                    },
                )
            }

            is AccountEffectV2.Login -> submitLogin(effect)
            is AccountEffectV2.QrImport -> submitQrImport(effect)
            is AccountEffectV2.Verify -> verify(effect.account)
            is AccountEffectV2.LoadCredential -> loadCredential(effect.account)
            is AccountEffectV2.Revoke -> revoke(effect.account)
        }
    }

    private fun verify(account: AccountV2) {
        scope.launch {
            val result = runCatching {
                dependencies.verifyAccount(account.sourceId, account.id)
            }.getOrElse { error ->
                AccountVerificationV2.Failed(error.message ?: "网络错误")
            }
            dispatch(AccountEventV2.VerificationFinished(account.id, result))
        }
    }

    private fun loadCredential(account: AccountV2) {
        scope.launch {
            dependencies.credential(account.sourceId, account.id).fold(
                onSuccess = { value ->
                    dispatch(AccountEventV2.CredentialLoaded(account.id, value))
                },
                onFailure = {
                    dispatch(AccountEventV2.CopyFailed(it.message ?: "无法读取登录凭据"))
                },
            )
        }
    }

    private fun revoke(account: AccountV2) {
        scope.launch {
            dependencies.revoke(account.sourceId, account.id).fold(
                onSuccess = { dispatch(AccountEventV2.RevokeSucceeded(account.id)) },
                onFailure = {
                    dispatch(AccountEventV2.RevokeFailed(it.message ?: "站点未确认注销"))
                },
            )
        }
    }

    private fun loadSources() {
        runCatching { dependencies.sources() }.fold(
            onSuccess = { dispatch(AccountEventV2.SourcesLoaded(it)) },
            onFailure = { dispatch(AccountEventV2.AccountsFailed(it.message ?: "无法读取来源列表")) },
        )
    }

    private fun subscribeAccounts() {
        accountsJob?.cancel()
        accountsJob = scope.launch {
            dependencies.observeAccounts()
                .catch { error ->
                    dispatch(AccountEventV2.AccountsFailed(error.message ?: "无法读取账户"))
                }
                .collect { accounts -> dispatch(AccountEventV2.AccountsLoaded(accounts)) }
        }
    }

    private fun submitLogin(effect: AccountEffectV2.Login) {
        loginJob?.cancel()
        loginGeneration += 1
        val generation = loginGeneration
        loginJob = scope.launch {
            val result = dependencies.login(effect.sourceId, effect.inputs)
            if (generation != loginGeneration) return@launch
            result.fold(
                onSuccess = { dispatch(AccountEventV2.LoginSucceeded(it)) },
                onFailure = {
                    dispatch(AccountEventV2.LoginFailed(it.message ?: "登录失败"))
                },
            )
        }
    }

    /**
     * QR/paste import runs through the same login port (and therefore the same server probe),
     * but it must report into the QR sub-sheet: a rejection keeps the payload editable instead
     * of closing the account overlay.
     */
    private fun submitQrImport(effect: AccountEffectV2.QrImport) {
        loginJob?.cancel()
        loginGeneration += 1
        val generation = loginGeneration
        loginJob = scope.launch {
            val result = dependencies.login(effect.sourceId, effect.inputs)
            if (generation != loginGeneration) return@launch
            result.fold(
                onSuccess = { dispatch(AccountEventV2.LoginSucceeded(it)) },
                onFailure = {
                    dispatch(AccountEventV2.QrImportRejected(it.message ?: "导入失败"))
                },
            )
        }
    }

    private fun cancelLogin() {
        loginJob?.cancel()
        loginJob = null
        loginGeneration += 1
    }
}
