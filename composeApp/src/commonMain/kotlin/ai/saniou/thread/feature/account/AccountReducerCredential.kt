package ai.saniou.thread.feature.account

import ai.saniou.thread.feature.auth.AuthCookiePayloadParse
import ai.saniou.thread.feature.auth.AuthCookiePayloadCodec

/**
 * Transitions that talk to the server about an existing credential.
 *
 * Kept out of `AccountReducer.kt` only for size; they follow the same rules as the rest of
 * the reducer: a request is an effect, an answer is an event, and nothing is claimed before the
 * server spoke. The raw credential never leaves [AccountState.pendingCopy] — the copy confirm
 * is the only gateway, and the value is cleared by [AccountEvent.CopyHandled].
 */

/**
 * Records what the source said about one account.
 *
 * Only [AccountVerification.Expired] adds a banner. `Unsupported` is silent (the source never
 * promised a probe) and `Failed` is a transport problem, so it is surfaced as a dismissible
 * error while the account keeps working.
 */
/** Feedback line shown after the clipboard write succeeded. */
internal const val COPY_NOTICE = "登录凭据已复制到剪贴板"

internal fun verificationFinished(
    state: AccountState,
    event: AccountEvent.VerificationFinished,
): AccountReduction {
    val verifying = state.verifying - event.accountId
    return when (val result = event.result) {
        AccountVerification.Valid -> state.copy(
            verifying = verifying,
            expired = state.expired - event.accountId,
        ).reduction()

        is AccountVerification.Expired -> state.copy(
            verifying = verifying,
            expired = state.expired + (event.accountId to result.message),
        ).reduction()

        is AccountVerification.Unsupported -> state.copy(verifying = verifying).reduction()

        is AccountVerification.Failed -> state.copy(
            verifying = verifying,
            errorMessage = "无法确认登录状态：${result.message}",
        ).reduction()
    }
}

/**
 * Starts a login that will replace [accountId] once the new credential is stored.
 *
 * The stale row is deleted only after the login succeeds (`loginSucceeded`), so a failed
 * re-login leaves the original account untouched instead of signing the reader out.
 */
internal fun requestReauthenticate(
    state: AccountState,
    accountId: String,
): AccountReduction {
    // Reachable from the closed overlay too: the shell's expiry strip dispatches this directly
    // and expects the login host to appear without opening the list first.
    if (state.mode !in setOf(AccountSheetMode.List, AccountSheetMode.Closed)) {
        return state.reduction()
    }
    val account = state.account(accountId) ?: return state.reduction()
    if (state.source(account.sourceId)?.supportsLogin != true) {
        return state.copy(errorMessage = "该来源暂不支持重新登录").reduction()
    }
    return state.copy(
        mode = AccountSheetMode.Login,
        focus = AccountFocus.Accounts,
        selectedSourceId = account.sourceId,
        loginStrategy = null,
        submitting = false,
        errorMessage = null,
        pendingSignOut = null,
        pendingSwitch = null,
        copyTarget = null,
        qrImport = null,
        notice = null,
        reauthFor = account,
    ).reduction(AccountEffect.ResolveStrategy(account.sourceId))
}

internal fun requestCredentialCopy(
    state: AccountState,
    accountId: String,
): AccountReduction {
    if (state.mode != AccountSheetMode.List) return state.reduction()
    val account = state.account(accountId) ?: return state.reduction()
    return state.copy(
        copyTarget = account,
        pendingSignOut = null,
        pendingSwitch = null,
        errorMessage = null,
        notice = null,
    ).reduction()
}

/** The confirm passed; the port is asked for the raw value only now. */
internal fun confirmCredentialCopy(state: AccountState): AccountReduction {
    val account = state.copyTarget ?: return state.reduction()
    if (state.account(account.id) == null) return state.copy(copyTarget = null).reduction()
    return state.copy(copyTarget = null, errorMessage = null)
        .reduction(AccountEffect.LoadCredential(account))
}

internal fun credentialLoaded(
    state: AccountState,
    event: AccountEvent.CredentialLoaded,
): AccountReduction {
    if (event.value.isBlank()) {
        return state.copy(errorMessage = "该账户没有可复制的凭据").reduction()
    }
    return state.copy(pendingCopy = event.value, errorMessage = null).reduction()
}

internal fun startQrImport(state: AccountState): AccountReduction {
    if (state.mode != AccountSheetMode.List) return state.reduction()
    if (!state.canImportCookiePayload) {
        return state.copy(errorMessage = "该来源不支持二维码导入").reduction()
    }
    return state.copy(
        qrImport = AccountQrImport(sourceId = state.selectedSourceId),
        errorMessage = null,
        notice = null,
    ).reduction()
}

/**
 * Decodes the pasted payload and, only when it is the documented `{name, cookie}` shape, asks
 * the login port to store it. The server probe inside the login connector is what decides
 * whether the credential is real; this reducer never reports success.
 */
internal fun submitQrImport(state: AccountState): AccountReduction {
    val qr = state.qrImport ?: return state.reduction()
    if (qr.submitting) return state.reduction()
    return when (val parsed = AuthCookiePayloadCodec.parse(qr.draft)) {
        is AuthCookiePayloadParse.Invalid -> state.copy(
            qrImport = qr.copy(error = parsed.reason),
        ).reduction()

        is AuthCookiePayloadParse.Parsed -> state.copy(
            qrImport = qr.copy(submitting = true, error = null),
            errorMessage = null,
        ).reduction(
            AccountEffect.QrImport(
                sourceId = qr.sourceId,
                inputs = AuthCookiePayloadCodec.loginInputs(parsed.payload),
            ),
        )
    }
}

/**
 * Starts the server-side revocation confirm.
 *
 * Only offered for sources that declare [AccountSource.supportsRevoke]; the reducer refuses
 * otherwise rather than sending a request whose route may not exist.
 */
internal fun requestRevoke(state: AccountState, accountId: String): AccountReduction {
    if (state.mode != AccountSheetMode.List) return state.reduction()
    val account = state.account(accountId) ?: return state.reduction()
    if (state.source(account.sourceId)?.supportsRevoke != true) {
        return state.copy(errorMessage = "该来源不支持在站点注销凭据").reduction()
    }
    return state.copy(
        revokeTarget = account,
        copyTarget = null,
        pendingSignOut = null,
        pendingSwitch = null,
        errorMessage = null,
        notice = null,
    ).reduction()
}

internal fun confirmRevoke(state: AccountState): AccountReduction {
    val account = state.revokeTarget ?: return state.reduction()
    if (state.account(account.id) == null) return state.copy(revokeTarget = null).reduction()
    return state.copy(revokeTarget = null, errorMessage = null)
        .reduction(AccountEffect.Revoke(account))
}
