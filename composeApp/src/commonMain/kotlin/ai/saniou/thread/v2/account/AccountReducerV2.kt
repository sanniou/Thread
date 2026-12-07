package ai.saniou.thread.v2.account

/**
 * Pure account-sheet reducer.
 *
 * Every repository call is returned as an [AccountEffectV2], so tests assert the
 * state transition and the requested I/O separately. Account observation is the
 * source of truth: [AccountEventV2.AccountsLoaded] replaces the grouped map, and
 * optimistic switch/sign-out keep a rollback record until the effect settles. Verification,
 * copy, revoke and QR transitions live in `AccountReducerCredentialV2.kt`.
 */
object AccountReducerV2 {

    fun reduce(state: AccountStateV2, event: AccountEventV2): AccountReductionV2 = when (event) {
        is AccountEventV2.Open -> open(state, event)
        is AccountEventV2.SourcesLoaded -> sourcesLoaded(state, event.sources)
        is AccountEventV2.AccountsLoaded -> accountsLoaded(state, event.accounts)
        is AccountEventV2.AccountsFailed -> state.copy(
            loaded = true,
            errorMessage = event.message,
        ).reduction()

        is AccountEventV2.SelectSource -> selectSource(state, event.sourceId)
        is AccountEventV2.StrategyLoaded -> onStrategyLoaded(state, event)

        AccountEventV2.StartLogin -> startLogin(state)
        AccountEventV2.CancelLogin -> state.copy(
            mode = AccountSheetModeV2.List,
            submitting = false,
            errorMessage = null,
            reauthFor = null,
        ).reduction()

        is AccountEventV2.SubmitLogin -> submitLogin(state, event)
        is AccountEventV2.LoginSucceeded -> loginSucceeded(state, event)
        is AccountEventV2.LoginFailed -> state.copy(
            submitting = false,
            errorMessage = event.message,
        ).reduction()

        is AccountEventV2.RequestSwitch -> requestSwitch(state, event.accountId)
        AccountEventV2.ConfirmSwitch -> confirmSwitch(state)
        is AccountEventV2.SwitchSucceeded -> switchSucceeded(state, event.accountId)
        is AccountEventV2.SwitchFailed -> switchFailed(state, event.message)

        is AccountEventV2.RequestSignOut -> requestSignOut(state, event.accountId)
        AccountEventV2.ConfirmSignOut -> confirmSignOut(state)
        is AccountEventV2.SignOutSucceeded -> state.copy(
            lastRemoved = null,
            submitting = false,
        ).reduction()

        is AccountEventV2.SignOutFailed -> signOutFailed(state, event.message)

        is AccountEventV2.VerificationFinished -> verificationFinished(state, event)
        is AccountEventV2.RequestReauthenticate -> requestReauthenticate(state, event.accountId)
        is AccountEventV2.RequestRevoke -> requestRevoke(state, event.accountId)
        AccountEventV2.ConfirmRevoke -> confirmRevoke(state)
        AccountEventV2.CancelRevoke -> state.copy(revokeTarget = null).reduction()
        is AccountEventV2.RevokeSucceeded -> state.copy(
            revokeTarget = null,
            notice = "已在站点注销该凭据；本机记录仍保留，可点「退出」删除。",
        ).reduction()

        is AccountEventV2.RevokeFailed -> state.copy(
            revokeTarget = null,
            errorMessage = event.message,
        ).reduction()

        is AccountEventV2.RequestCredentialCopy -> requestCredentialCopy(state, event.accountId)
        AccountEventV2.ConfirmCredentialCopy -> confirmCredentialCopy(state)
        AccountEventV2.CancelCredentialCopy -> state.copy(copyTarget = null).reduction()
        is AccountEventV2.CredentialLoaded -> credentialLoaded(state, event)
        AccountEventV2.CopyHandled -> state.copy(
            pendingCopy = null,
            notice = COPY_NOTICE,
        ).reduction()

        is AccountEventV2.CopyFailed -> state.copy(
            pendingCopy = null,
            errorMessage = event.message,
        ).reduction()

        AccountEventV2.StartQrImport -> startQrImport(state)
        is AccountEventV2.QrDraftChanged -> state.qrImport?.let { qr ->
            state.copy(qrImport = qr.copy(draft = event.text, error = null)).reduction()
        } ?: state.reduction()

        AccountEventV2.SubmitQrImport -> submitQrImport(state)
        is AccountEventV2.QrImportRejected -> state.qrImport?.let { qr ->
            state.copy(qrImport = qr.copy(submitting = false, error = event.message)).reduction()
        } ?: state.reduction()

        AccountEventV2.CancelQrImport -> state.copy(qrImport = null).reduction()
        AccountEventV2.DismissNotice -> state.copy(notice = null).reduction()

        AccountEventV2.CancelConfirm -> state.copy(
            pendingSignOut = null,
            pendingSwitch = null,
            copyTarget = null,
            revokeTarget = null,
        ).reduction()

        AccountEventV2.DismissError -> state.copy(errorMessage = null).reduction()
        AccountEventV2.Close -> state.copy(
            mode = AccountSheetModeV2.Closed,
            focus = AccountFocusV2.Accounts,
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
            reauthFor = null,
            revokeTarget = null,
        ).reduction()
    }

    private fun open(state: AccountStateV2, event: AccountEventV2.Open): AccountReductionV2 {
        val requested = event.sourceId?.takeIf { id -> state.source(id) != null }
        val fallback = state.selectedSourceId.takeIf { id -> state.source(id) != null }
        val sourceId = requested ?: fallback ?: state.sources.firstOrNull()?.id.orEmpty()
        val next = state.copy(
            mode = AccountSheetModeV2.List,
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
        val withConfirm = if (event.focus == AccountFocusV2.SignOut) {
            next.copy(pendingSignOut = next.currentAccountFor(sourceId))
        } else {
            next
        }
        val effects = buildList {
            add(AccountEffectV2.RefreshSources)
            add(AccountEffectV2.RefreshAccounts)
            if (sourceId.isNotBlank()) add(AccountEffectV2.ResolveStrategy(sourceId))
        }
        return withConfirm.reduction(effects)
    }

    private fun sourcesLoaded(
        state: AccountStateV2,
        sources: List<AccountSourceV2>,
    ): AccountReductionV2 {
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
            listOf(AccountEffectV2.ResolveStrategy(selected))
        } else {
            emptyList()
        }
        return next.reduction(effects)
    }

    private fun accountsLoaded(
        state: AccountStateV2,
        accounts: List<AccountV2>,
    ): AccountReductionV2 {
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
        ).reduction(toVerify.map { AccountEffectV2.Verify(it) })
    }

    private fun selectSource(state: AccountStateV2, sourceId: String): AccountReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        if (state.source(sourceId) == null) return state.reduction()
        val next = state.copy(
            selectedSourceId = sourceId,
            loginStrategy = null,
            focus = AccountFocusV2.Accounts,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            qrImport = null,
            notice = null,
        )
        return next.reduction(AccountEffectV2.ResolveStrategy(sourceId))
    }

    private fun onStrategyLoaded(
        state: AccountStateV2,
        event: AccountEventV2.StrategyLoaded,
    ): AccountReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return state.copy(loginStrategy = event.strategy).reduction()
    }

    private fun startLogin(state: AccountStateV2): AccountReductionV2 {
        if (state.mode != AccountSheetModeV2.List) return state.reduction()
        val source = state.selectedSource
            ?: return state.copy(errorMessage = "请先选择来源").reduction()
        if (!source.supportsLogin) {
            return state.copy(errorMessage = "该来源暂不支持登录").reduction()
        }
        val next = state.copy(
            mode = AccountSheetModeV2.Login,
            focus = AccountFocusV2.Accounts,
            submitting = false,
            errorMessage = null,
            pendingSignOut = null,
            pendingSwitch = null,
            qrImport = null,
            notice = null,
        )
        val effects = if (state.loginStrategy == null) {
            listOf(AccountEffectV2.ResolveStrategy(source.id))
        } else {
            emptyList()
        }
        return next.reduction(effects)
    }

    private fun submitLogin(
        state: AccountStateV2,
        event: AccountEventV2.SubmitLogin,
    ): AccountReductionV2 {
        if (state.mode != AccountSheetModeV2.Login || state.submitting) return state.reduction()
        val sourceId = state.selectedSourceId
        if (sourceId.isBlank()) return state.reduction()
        return state.copy(submitting = true, errorMessage = null)
            .reduction(AccountEffectV2.Login(sourceId, event.inputs))
    }

    private fun loginSucceeded(
        state: AccountStateV2,
        event: AccountEventV2.LoginSucceeded,
    ): AccountReductionV2 {
        val sourceId = event.account.sourceId.takeIf { it.isNotBlank() }
            ?: state.selectedSourceId
        // A re-login replaces the row it was started from: the new credential is stored first,
        // then the stale one is deleted, so a failed delete can never lose the working account.
        val stale = state.reauthFor?.takeIf {
            it.sourceId == event.account.sourceId && it.id != event.account.id
        }
        val next = state.copy(
            mode = AccountSheetModeV2.Closed,
            focus = AccountFocusV2.Accounts,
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
            add(AccountEffectV2.RefreshAccounts)
            stale?.let { add(AccountEffectV2.SignOut(it)) }
        }
        return next.reduction(effects)
    }

    private fun requestSwitch(state: AccountStateV2, accountId: String): AccountReductionV2 {
        if (state.mode != AccountSheetModeV2.List) return state.reduction()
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

    private fun confirmSwitch(state: AccountStateV2): AccountReductionV2 {
        val account = state.pendingSwitch ?: return state.reduction()
        val sourceAccounts = state.accountsFor(account.sourceId)
        if (sourceAccounts.none { it.id == account.id }) {
            return state.copy(pendingSwitch = null).reduction()
        }
        val rollback = SwitchRollbackV2(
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
        return next.reduction(AccountEffectV2.Switch(account))
    }

    /**
     * A switch is not finished when the marker moves: the account has to answer for itself.
     * The verification effect is emitted here so the first authenticated request after a switch
     * is a probe of the account that was just selected.
     */
    private fun switchSucceeded(state: AccountStateV2, accountId: String): AccountReductionV2 {
        val account = state.account(accountId)
            ?: return state.copy(lastSwitch = null, errorMessage = null).reduction()
        return state.copy(
            lastSwitch = null,
            errorMessage = null,
        ).reduction(AccountEffectV2.Verify(account))
    }

    private fun switchFailed(state: AccountStateV2, message: String): AccountReductionV2 {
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

    private fun requestSignOut(state: AccountStateV2, accountId: String): AccountReductionV2 {
        if (state.mode != AccountSheetModeV2.List) return state.reduction()
        val account = state.account(accountId) ?: return state.reduction()
        return state.copy(
            selectedSourceId = account.sourceId,
            pendingSignOut = account,
            pendingSwitch = null,
            errorMessage = null,
        ).reduction()
    }

    private fun confirmSignOut(state: AccountStateV2): AccountReductionV2 {
        val account = state.pendingSignOut ?: return state.reduction()
        val sourceAccounts = state.accountsFor(account.sourceId)
        val index = sourceAccounts.indexOfFirst { it.id == account.id }
        if (index < 0) return state.copy(pendingSignOut = null).reduction()
        return state.copy(
            accountsBySource = state.accountsBySource +
                (account.sourceId to sourceAccounts.filterNot { it.id == account.id }),
            pendingSignOut = null,
            lastRemoved = RemovedAccountV2(account.sourceId, index, account),
            errorMessage = null,
        ).reduction(AccountEffectV2.SignOut(account))
    }

    private fun signOutFailed(state: AccountStateV2, message: String): AccountReductionV2 {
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

internal fun AccountStateV2.reduction(
    vararg effects: AccountEffectV2,
): AccountReductionV2 = AccountReductionV2(this, effects.toList())

internal fun AccountStateV2.reduction(
    effects: List<AccountEffectV2>,
): AccountReductionV2 = AccountReductionV2(this, effects)
