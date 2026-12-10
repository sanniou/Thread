package ai.saniou.thread.feature.account

/**
 * Pure account-sheet reducer.
 *
 * Every repository call is returned as an [AccountEffect], so tests assert the
 * state transition and the requested I/O separately. Account observation is the
 * source of truth: [AccountEvent.AccountsLoaded] replaces the grouped map, and
 * optimistic switch/sign-out keep a rollback record until the effect settles. Verification,
 * copy, revoke and QR transitions live in `AccountReducerCredential.kt`.
 */
object AccountReducer {

    fun reduce(state: AccountState, event: AccountEvent): AccountReduction {
        AccountSiteCookieReducer.reduce(state, event)?.let { return it }
        return when (event) {
        is AccountEvent.Open -> open(state, event)
        is AccountEvent.SourcesLoaded -> sourcesLoaded(state, event.sources)
        is AccountEvent.AccountsLoaded -> accountsLoaded(state, event.accounts)
        is AccountEvent.AccountsFailed -> state.copy(
            loaded = true,
            errorMessage = event.message,
        ).reduction()
        is AccountEvent.SelectSource -> selectSource(state, event.sourceId)
        is AccountEvent.StrategyLoaded -> onStrategyLoaded(state, event)
        AccountEvent.StartLogin -> startLogin(state)
        AccountEvent.CancelLogin -> state.copy(
            mode = AccountSheetMode.List,
            submitting = false,
            errorMessage = null,
            reauthFor = null,
        ).reduction()
        is AccountEvent.SubmitLogin -> submitLogin(state, event)
        is AccountEvent.LoginSucceeded -> loginSucceeded(state, event)
        is AccountEvent.LoginFailed -> state.copy(
            submitting = false,
            errorMessage = event.message,
        ).reduction()
        is AccountEvent.RequestSwitch -> requestSwitch(state, event.accountId)
        AccountEvent.ConfirmSwitch -> confirmSwitch(state)
        is AccountEvent.SwitchSucceeded -> switchSucceeded(state, event.accountId)
        is AccountEvent.SwitchFailed -> switchFailed(state, event.message)
        is AccountEvent.RequestSignOut -> requestSignOut(state, event.accountId)
        AccountEvent.ConfirmSignOut -> confirmSignOut(state)
        is AccountEvent.SignOutSucceeded -> state.copy(
            lastRemoved = null,
            submitting = false,
        ).reduction()

        is AccountEvent.SignOutFailed -> signOutFailed(state, event.message)

        is AccountEvent.VerificationFinished -> verificationFinished(state, event)
        is AccountEvent.RequestReauthenticate -> requestReauthenticate(state, event.accountId)
        is AccountEvent.RequestRevoke -> requestRevoke(state, event.accountId)
        AccountEvent.ConfirmRevoke -> confirmRevoke(state)
        AccountEvent.CancelRevoke -> state.copy(revokeTarget = null).reduction()
        is AccountEvent.RevokeSucceeded -> state.copy(
            revokeTarget = null,
            notice = "已在站点注销该凭据；本机记录仍保留，可点「退出」删除。",
        ).reduction()

        is AccountEvent.RevokeFailed -> state.copy(
            revokeTarget = null,
            errorMessage = event.message,
        ).reduction()
        is AccountEvent.RequestCredentialCopy -> requestCredentialCopy(state, event.accountId)
        AccountEvent.ConfirmCredentialCopy -> confirmCredentialCopy(state)
        AccountEvent.CancelCredentialCopy -> state.copy(copyTarget = null).reduction()
        is AccountEvent.CredentialLoaded -> credentialLoaded(state, event)
        AccountEvent.CopyHandled -> state.copy(
            pendingCopy = null,
            notice = COPY_NOTICE,
        ).reduction()

        is AccountEvent.CopyFailed -> state.copy(
            pendingCopy = null,
            errorMessage = event.message,
        ).reduction()
        AccountEvent.StartQrImport -> startQrImport(state)
        is AccountEvent.QrDraftChanged -> state.qrImport?.let { qr ->
            state.copy(qrImport = qr.copy(draft = event.text, error = null)).reduction()
        } ?: state.reduction()

        AccountEvent.SubmitQrImport -> submitQrImport(state)
        is AccountEvent.QrImportRejected -> state.qrImport?.let { qr ->
            state.copy(qrImport = qr.copy(submitting = false, error = event.message)).reduction()
        } ?: state.reduction()
        AccountEvent.CancelQrImport -> state.copy(qrImport = null).reduction()
        AccountEvent.DismissNotice -> state.copy(notice = null).reduction()

        AccountEvent.CancelConfirm -> state.copy(
            pendingSignOut = null,
            pendingSwitch = null,
            copyTarget = null,
            revokeTarget = null,
        ).reduction()
        AccountEvent.DismissError -> state.copy(errorMessage = null).reduction()
        AccountEvent.Close -> state.copy(
            mode = AccountSheetMode.Closed,
            focus = AccountFocus.Accounts,
            loginStrategy = null,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            lastRemoved = null,
            lastSwitch = null,
            verifying = emptySet(),
            verifyOnLoad = false,
            copyTarget = null,
            pendingCopy = null,
            notice = null,
            qrImport = null,
            siteCookies = null,
            reauthFor = null,
            revokeTarget = null,
        ).reduction()
        // The site-cookie events are routed by AccountSiteCookieReducer before this when.
        else -> state.reduction()
    }
    }

    private fun open(state: AccountState, event: AccountEvent.Open): AccountReduction {
        val requested = event.sourceId?.takeIf { id -> state.source(id) != null }
        val fallback = state.selectedSourceId.takeIf { id -> state.source(id) != null }
        val sourceId = requested ?: fallback ?: state.sources.firstOrNull()?.id.orEmpty()
        val next = state.copy(
            mode = AccountSheetMode.List,
            focus = event.focus,
            selectedSourceId = sourceId,
            loginStrategy = null,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            lastRemoved = null,
            lastSwitch = null,
            // One probe per open: the first account emission verifies the current accounts,
            // so a credential revoked on the server shows up as an expiry banner on arrival.
            verifyOnLoad = true,
            copyTarget = null,
            pendingCopy = null,
            notice = null,
            qrImport = null,
            reauthFor = null,
            revokeTarget = null,
        )
        val withConfirm = if (event.focus == AccountFocus.SignOut) {
            next.copy(pendingSignOut = next.currentAccountFor(sourceId))
        } else {
            next
        }
        val effects = buildList {
            add(AccountEffect.RefreshSources)
            add(AccountEffect.RefreshAccounts)
            if (sourceId.isNotBlank()) add(AccountEffect.ResolveStrategy(sourceId))
        }
        return withConfirm.reduction(effects)
    }

    private fun sourcesLoaded(
        state: AccountState,
        sources: List<AccountSource>,
    ): AccountReduction {
        val known = sources.mapTo(HashSet()) { it.id }
        val selectionChanged = state.selectedSourceId !in known
        val selected = when {
            !selectionChanged -> state.selectedSourceId
            else -> sources.firstOrNull()?.id.orEmpty()
        }
        val next = state.copy(
            sources = sources,
            selectedSourceId = selected,
            // A source list refresh must not keep a strategy that belongs to a
            // source the user can no longer select.
            loginStrategy = state.loginStrategy.takeUnless { selectionChanged },
        )
        val effects = if (selectionChanged && selected.isNotBlank()) {
            listOf(AccountEffect.ResolveStrategy(selected))
        } else {
            emptyList()
        }
        return next.reduction(effects)
    }

    private fun accountsLoaded(
        state: AccountState,
        accounts: List<Account>,
    ): AccountReduction {
        // Preserve the repository order: it is the account `sort` column, which
        // the user controls in the legacy manager.
        val grouped = accounts
            .filter { it.sourceId.isNotBlank() }
            .groupBy { it.sourceId }
        val liveIds = accounts.mapTo(HashSet()) { it.id }
        val next = state.copy(
            accountsBySource = grouped,
            loaded = true,
            // A row that no longer exists cannot be expired.
            expired = state.expired.filterKeys { it in liveIds },
            verifying = state.verifying.filterTo(HashSet()) { it in liveIds },
            verifyOnLoad = false,
        )
        val toVerify = if (state.verifyOnLoad) {
            next.currentAccounts.filterNot { it.id in next.verifying }
        } else {
            emptyList()
        }
        return next.copy(
            verifying = next.verifying + toVerify.map { it.id },
        ).reduction(toVerify.map { AccountEffect.Verify(it) })
    }

    private fun selectSource(state: AccountState, sourceId: String): AccountReduction {
        if (sourceId == state.selectedSourceId) return state.reduction()
        if (state.source(sourceId) == null) return state.reduction()
        val next = state.copy(
            selectedSourceId = sourceId,
            loginStrategy = null,
            focus = AccountFocus.Accounts,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            qrImport = null,
            notice = null,
        )
        return next.reduction(AccountEffect.ResolveStrategy(sourceId))
    }

    private fun onStrategyLoaded(
        state: AccountState,
        event: AccountEvent.StrategyLoaded,
    ): AccountReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return state.copy(loginStrategy = event.strategy).reduction()
    }

    private fun startLogin(state: AccountState): AccountReduction {
        if (state.mode != AccountSheetMode.List) return state.reduction()
        val source = state.selectedSource
            ?: return state.copy(errorMessage = "请先选择来源").reduction()
        if (!source.supportsLogin) {
            return state.copy(errorMessage = "该来源暂不支持登录").reduction()
        }
        val next = state.copy(
            mode = AccountSheetMode.Login,
            focus = AccountFocus.Accounts,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            qrImport = null,
            notice = null,
        )
        val effects = if (state.loginStrategy == null) {
            listOf(AccountEffect.ResolveStrategy(source.id))
        } else {
            emptyList()
        }
        return next.reduction(effects)
    }

    private fun submitLogin(
        state: AccountState,
        event: AccountEvent.SubmitLogin,
    ): AccountReduction {
        if (state.mode != AccountSheetMode.Login || state.submitting) return state.reduction()
        val sourceId = state.selectedSourceId
        if (sourceId.isBlank()) return state.reduction()
        return state.copy(submitting = true, errorMessage = null)
            .reduction(AccountEffect.Login(sourceId, event.inputs))
    }

    private fun loginSucceeded(
        state: AccountState,
        event: AccountEvent.LoginSucceeded,
    ): AccountReduction {
        val sourceId = event.account.sourceId.takeIf { it.isNotBlank() }
            ?: state.selectedSourceId
        // A re-login replaces the row it was started from: the new credential is stored first,
        // then the stale one is deleted, so a failed delete can never lose the working account.
        val stale = state.reauthFor?.takeIf {
            it.sourceId == event.account.sourceId && it.id != event.account.id
        }
        val next = state.copy(
            mode = AccountSheetMode.Closed,
            focus = AccountFocus.Accounts,
            selectedSourceId = sourceId,
            loginStrategy = null,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            lastRemoved = null,
            lastSwitch = null,
            expired = state.expired - setOfNotNull(event.account.id, state.reauthFor?.id),
            qrImport = null,
            reauthFor = null,
        )
        val effects = buildList {
            add(AccountEffect.RefreshAccounts)
            stale?.let { add(AccountEffect.SignOut(it)) }
        }
        return next.reduction(effects)
    }

    private fun requestSwitch(state: AccountState, accountId: String): AccountReduction {
        if (state.mode != AccountSheetMode.List) return state.reduction()
        val account = state.account(accountId) ?: return state.reduction()
        if (account.isCurrent) return state.reduction()
        return state.copy(
            selectedSourceId = account.sourceId,
            loginStrategy = if (account.sourceId == state.selectedSourceId) {
                state.loginStrategy
            } else {
                null
            },
            pendingSwitch = account,
            pendingSignOut = null,
            errorMessage = null,
        ).reduction()
    }

    private fun confirmSwitch(state: AccountState): AccountReduction {
        val account = state.pendingSwitch ?: return state.reduction()
        val sourceAccounts = state.accountsFor(account.sourceId)
        if (sourceAccounts.none { it.id == account.id }) {
            return state.copy(pendingSwitch = null).reduction()
        }
        val rollback = SwitchRollback(
            sourceId = account.sourceId,
            previousCurrentId = sourceAccounts.firstOrNull { it.isCurrent }?.id,
            targetId = account.id,
        )
        val updated = sourceAccounts.map { row ->
            row.copy(isCurrent = row.id == account.id)
        }
        val next = state.copy(
            accountsBySource = state.accountsBySource + (account.sourceId to updated),
            selectedSourceId = account.sourceId,
            pendingSwitch = null,
            pendingSignOut = null,
            lastSwitch = rollback,
            errorMessage = null,
            verifying = state.verifying + account.id,
        )
        return next.reduction(AccountEffect.Switch(account))
    }

    /**
     * A switch is not finished when the marker moves: the account has to answer for itself.
     * The verification effect is emitted here so the first authenticated request after a switch
     * is a probe of the account that was just selected.
     */
    private fun switchSucceeded(state: AccountState, accountId: String): AccountReduction {
        val account = state.account(accountId)
            ?: return state.copy(lastSwitch = null, errorMessage = null).reduction()
        return state.copy(
            lastSwitch = null,
            errorMessage = null,
        ).reduction(AccountEffect.Verify(account))
    }

    private fun switchFailed(state: AccountState, message: String): AccountReduction {
        val rollback = state.lastSwitch
        val restored = rollback?.let { record ->
            state.accountsBySource[record.sourceId]?.map { row ->
                when (row.id) {
                    record.previousCurrentId -> row.copy(isCurrent = true)
                    record.targetId -> row.copy(isCurrent = false)
                    else -> row
                }
            }
        }
        return state.copy(
            accountsBySource = if (restored != null) {
                state.accountsBySource + (rollback.sourceId to restored)
            } else {
                state.accountsBySource
            },
            lastSwitch = null,
            pendingSwitch = null,
            verifying = state.verifying - rollback?.targetId.orEmpty(),
            errorMessage = message,
        ).reduction()
    }

    private fun requestSignOut(state: AccountState, accountId: String): AccountReduction {
        if (state.mode != AccountSheetMode.List) return state.reduction()
        val account = state.account(accountId) ?: return state.reduction()
        return state.copy(
            selectedSourceId = account.sourceId,
            pendingSignOut = account,
            pendingSwitch = null,
            errorMessage = null,
        ).reduction()
    }

    private fun confirmSignOut(state: AccountState): AccountReduction {
        val account = state.pendingSignOut ?: return state.reduction()
        val sourceAccounts = state.accountsFor(account.sourceId)
        val index = sourceAccounts.indexOfFirst { it.id == account.id }
        if (index < 0) return state.copy(pendingSignOut = null).reduction()
        return state.copy(
            accountsBySource = state.accountsBySource +
                (account.sourceId to sourceAccounts.filterNot { it.id == account.id }),
            pendingSignOut = null,
            lastRemoved = RemovedAccount(account.sourceId, index, account),
            errorMessage = null,
        ).reduction(AccountEffect.SignOut(account))
    }

    private fun signOutFailed(state: AccountState, message: String): AccountReduction {
        val removed = state.lastRemoved
        val restored = removed?.let { record ->
            val sourceAccounts = state.accountsFor(record.sourceId)
            if (sourceAccounts.any { it.id == record.account.id }) {
                sourceAccounts
            } else {
                sourceAccounts.toMutableList().apply {
                    add(record.index.coerceIn(0, size), record.account)
                }
            }
        }
        return state.copy(
            accountsBySource = if (removed != null) {
                state.accountsBySource + (removed.sourceId to restored.orEmpty())
            } else {
                state.accountsBySource
            },
            lastRemoved = null,
            pendingSignOut = null,
            errorMessage = message,
        ).reduction()
    }
}

internal fun AccountState.reduction(
    vararg effects: AccountEffect,
): AccountReduction = AccountReduction(this, effects.toList())

internal fun AccountState.reduction(
    effects: List<AccountEffect>,
): AccountReduction = AccountReduction(this, effects)
