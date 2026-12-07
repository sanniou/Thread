package ai.saniou.thread.v2.account

import ai.saniou.thread.v2.auth.AuthCookiePayloadParseV2
import ai.saniou.thread.v2.auth.AuthCookiePayloadV2Codec

/**
 * Transitions that talk to the server about an existing credential.
 *
 * Kept out of `AccountReducerV2.kt` only for size; they follow the same rules as the rest of
 * the reducer: a request is an effect, an answer is an event, and nothing is claimed before the
 * server spoke. The raw credential never leaves [AccountStateV2.pendingCopy] — the copy confirm
 * is the only gateway, and the value is cleared by [AccountEventV2.CopyHandled].
 */

/**
 * Records what the source said about one account.
 *
 * Only [AccountVerificationV2.Expired] adds a banner. `Unsupported` is silent (the source never
 * promised a probe) and `Failed` is a transport problem, so it is surfaced as a dismissible
 * error while the account keeps working.
 */
/** Feedback line shown after the clipboard write succeeded. */
internal const val COPY_NOTICE = "登录凭据已复制到剪贴板"

internal fun verificationFinished(
    state: AccountStateV2,
    event: AccountEventV2.VerificationFinished,
): AccountReductionV2 {
    val verifying = state.verifying - event.accountId
    return when (val result = event.result) {
        AccountVerificationV2.Valid -> state.copy(
            verifying = verifying,
            expired = state.expired - event.accountId,
        ).reduction()

        is AccountVerificationV2.Expired -> state.copy(
            verifying = verifying,
            expired = state.expired + (event.accountId to result.message),
        ).reduction()

        is AccountVerificationV2.Unsupported -> state.copy(verifying = verifying).reduction()

        is AccountVerificationV2.Failed -> state.copy(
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
    state: AccountStateV2,
    accountId: String,
): AccountReductionV2 {
    // Reachable from the closed overlay too: the shell's expiry strip dispatches this directly
    // and expects the login host to appear without opening the list first.
    if (state.mode !in setOf(AccountSheetModeV2.List, AccountSheetModeV2.Closed)) {
        return state.reduction()
    }
    val account = state.account(accountId) ?: return state.reduction()
    if (state.source(account.sourceId)?.supportsLogin != true) {
        return state.copy(errorMessage = "该来源暂不支持重新登录").reduction()
    }
    return state.copy(
        mode = AccountSheetModeV2.Login,
        focus = AccountFocusV2.Accounts,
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
    ).reduction(AccountEffectV2.ResolveStrategy(account.sourceId))
}

internal fun requestCredentialCopy(
    state: AccountStateV2,
    accountId: String,
): AccountReductionV2 {
    if (state.mode != AccountSheetModeV2.List) return state.reduction()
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
internal fun confirmCredentialCopy(state: AccountStateV2): AccountReductionV2 {
    val account = state.copyTarget ?: return state.reduction()
    if (state.account(account.id) == null) return state.copy(copyTarget = null).reduction()
    return state.copy(copyTarget = null, errorMessage = null)
        .reduction(AccountEffectV2.LoadCredential(account))
}

internal fun credentialLoaded(
    state: AccountStateV2,
    event: AccountEventV2.CredentialLoaded,
): AccountReductionV2 {
    if (event.value.isBlank()) {
        return state.copy(errorMessage = "该账户没有可复制的凭据").reduction()
    }
    return state.copy(pendingCopy = event.value, errorMessage = null).reduction()
}

internal fun startQrImport(state: AccountStateV2): AccountReductionV2 {
    if (state.mode != AccountSheetModeV2.List) return state.reduction()
    if (!state.canImportCookiePayload) {
        return state.copy(errorMessage = "该来源不支持二维码导入").reduction()
    }
    return state.copy(
        qrImport = AccountQrImportV2(sourceId = state.selectedSourceId),
        errorMessage = null,
        notice = null,
    ).reduction()
}

/**
 * Decodes the pasted payload and, only when it is the documented `{name, cookie}` shape, asks
 * the login port to store it. The server probe inside the login connector is what decides
 * whether the credential is real; this reducer never reports success.
 */
internal fun submitQrImport(state: AccountStateV2): AccountReductionV2 {
    val qr = state.qrImport ?: return state.reduction()
    if (qr.submitting) return state.reduction()
    return when (val parsed = AuthCookiePayloadV2Codec.parse(qr.draft)) {
        is AuthCookiePayloadParseV2.Invalid -> state.copy(
            qrImport = qr.copy(error = parsed.reason),
        ).reduction()

        is AuthCookiePayloadParseV2.Parsed -> state.copy(
            qrImport = qr.copy(submitting = true, error = null),
            errorMessage = null,
        ).reduction(
            AccountEffectV2.QrImport(
                sourceId = qr.sourceId,
                inputs = AuthCookiePayloadV2Codec.loginInputs(parsed.payload),
            ),
        )
    }
}

/**
 * Starts the server-side revocation confirm.
 *
 * Only offered for sources that declare [AccountSourceV2.supportsRevoke]; the reducer refuses
 * otherwise rather than sending a request whose route may not exist.
 */
internal fun requestRevoke(state: AccountStateV2, accountId: String): AccountReductionV2 {
    if (state.mode != AccountSheetModeV2.List) return state.reduction()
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

internal fun confirmRevoke(state: AccountStateV2): AccountReductionV2 {
    val account = state.revokeTarget ?: return state.reduction()
    if (state.account(account.id) == null) return state.copy(revokeTarget = null).reduction()
    return state.copy(revokeTarget = null, errorMessage = null)
        .reduction(AccountEffectV2.Revoke(account))
}
