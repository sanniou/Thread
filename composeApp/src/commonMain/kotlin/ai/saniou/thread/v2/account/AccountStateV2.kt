package ai.saniou.thread.v2.account

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.user.LoginStrategy
import androidx.compose.runtime.Immutable

/** One source that can own accounts, as the account sheet needs it. */
@Immutable
data class AccountSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val supportsLogin: Boolean = false,
    /** The source can invalidate a stored credential on its own server. */
    val supportsRevoke: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Account source needs an id" }
    }
}

/**
 * One stored account, already joined to its source by the adapter.
 *
 * [displayName] is derived from real account fields only (`alias`, then `uid`,
 * then the local row id) — the sheet never invents a nickname.
 */
@Immutable
data class AccountV2(
    val id: String,
    val sourceId: String,
    val displayName: String,
    val detail: String? = null,
    val isCurrent: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Account needs an id" }
        require(sourceId.isNotBlank()) { "Account needs a source id" }
    }
}

/** Which surface the app-level account overlay is showing. */
enum class AccountSheetModeV2 { Closed, List, Login }

/**
 * Why the overlay was opened. The shell maps `Details` / `Manage` / `Switch` to
 * the list and `SignOut` to a prefilled destructive confirm.
 */
enum class AccountFocusV2 { Accounts, SignOut }

/** Removed account plus its position, so a failed sign-out can restore the row. */
@Immutable
data class RemovedAccountV2(
    val sourceId: String,
    val index: Int,
    val account: AccountV2,
)

/** The current account before an optimistic switch; used to roll the marker back. */
@Immutable
data class SwitchRollbackV2(
    val sourceId: String,
    val previousCurrentId: String?,
    val targetId: String,
)

/**
 * A QR / pasted cookie handoff being imported into [sourceId].
 *
 * The parsed payload is not kept here: [draft] is exactly what the reader pasted, and the
 * reducer parses it on submit so an invalid payload never becomes an effect.
 */
@Immutable
data class AccountQrImportV2(
    val sourceId: String,
    val draft: String = "",
    val error: String? = null,
    val submitting: Boolean = false,
) {
    init {
        require(sourceId.isNotBlank()) { "QR import needs a source" }
    }
}

/**
 * What a source said about a stored credential.
 *
 * [Unsupported] and [Failed] are distinct from [Expired] on purpose: only the server that
 * issued a credential may declare it dead. A source without a "who am I" probe, or a request
 * that never landed, leaves the account as it was.
 */
sealed interface AccountVerificationV2 {
    data object Valid : AccountVerificationV2
    data class Expired(val message: String) : AccountVerificationV2
    data class Unsupported(val message: String) : AccountVerificationV2
    data class Failed(val message: String) : AccountVerificationV2
}

/**
 * The single immutable state of the account sheet.
 *
 * Accounts are grouped by source because every section of the sheet (source tabs,
 * empty state, current marker) reads one source at a time. The repository flow is
 * authoritative: every [AccountEventV2.AccountsLoaded] replaces the whole map.
 *
 * Secrets never live in this state: [pendingCopy] holds one credential for exactly the frame
 * that writes it to the clipboard, and the row/sheet renders only [notice].
 */
@Immutable
data class AccountStateV2(
    val sources: List<AccountSourceV2> = emptyList(),
    val accountsBySource: Map<String, List<AccountV2>> = emptyMap(),
    val selectedSourceId: String = "",
    val mode: AccountSheetModeV2 = AccountSheetModeV2.Closed,
    val focus: AccountFocusV2 = AccountFocusV2.Accounts,
    val loginStrategy: LoginStrategy? = null,
    val loaded: Boolean = false,
    val submitting: Boolean = false,
    val errorMessage: String? = null,
    val pendingSignOut: AccountV2? = null,
    val pendingSwitch: AccountV2? = null,
    val lastRemoved: RemovedAccountV2? = null,
    val lastSwitch: SwitchRollbackV2? = null,
    /** Accounts whose credential the server refused, with its own message. */
    val expired: Map<String, String> = emptyMap(),
    /** Accounts with a verification request in flight. */
    val verifying: Set<String> = emptySet(),
    /** Set right after [AccountEventV2.Open]; the first account load then verifies once. */
    val verifyOnLoad: Boolean = false,
    /** Copy confirm currently open (the raw credential is never read before the confirm). */
    val copyTarget: AccountV2? = null,
    /** The credential awaiting a clipboard write; cleared by [AccountEventV2.CopyHandled]. */
    val pendingCopy: String? = null,
    /** Muted, non-error feedback ("已复制"). */
    val notice: String? = null,
    /** QR / pasted-cookie import sub-sheet, null when closed. */
    val qrImport: AccountQrImportV2? = null,
    /** Account being replaced by a fresh login; removed once the new one is stored. */
    val reauthFor: AccountV2? = null,
    /** Account whose server-side revocation is awaiting confirmation. */
    val revokeTarget: AccountV2? = null,
) {
    val isOpen: Boolean get() = mode != AccountSheetModeV2.Closed

    val selectedSource: AccountSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val selectedAccounts: List<AccountV2>
        get() = accountsFor(selectedSourceId)

    /** One current account per source, in source order. */
    val currentAccounts: List<AccountV2>
        get() = accountsBySource.values.flatten().filter { it.isCurrent }

    val selectedCurrentAccount: AccountV2?
        get() = currentAccountFor(selectedSourceId)

    val canLogin: Boolean
        get() = selectedSource?.supportsLogin == true

    /** Every account the server has refused, in source order. */
    val expiredAccounts: List<AccountV2>
        get() = accountsBySource.values.flatten().filter { expired.containsKey(it.id) }

    /**
     * A QR handoff only carries a cookie, so the entry exists exactly for sources whose login
     * form asks for one (`LoginStrategy.Manual` with a `cookie` field). Tieba logs in through a
     * WebView and Discourse through an API key; showing the button there would be a dead control.
     */
    val canImportCookiePayload: Boolean
        get() {
            val strategy = loginStrategy as? LoginStrategy.Manual ?: return false
            return strategy.fields.any { it.key == COOKIE_FIELD }
        }

    fun source(sourceId: String): AccountSourceV2? =
        sources.firstOrNull { it.id == sourceId }

    fun accountsFor(sourceId: String): List<AccountV2> =
        accountsBySource[sourceId].orEmpty()

    fun currentAccountFor(sourceId: String): AccountV2? =
        accountsFor(sourceId).firstOrNull { it.isCurrent }

    fun account(accountId: String): AccountV2? =
        accountsBySource.values.asSequence().flatten().firstOrNull { it.id == accountId }

    fun isExpired(accountId: String): Boolean = expired.containsKey(accountId)

    fun expiryMessage(accountId: String): String? = expired[accountId]

    private companion object {
        /** The field key every cookie-import login form declares (`NmbSource.loginStrategy`). */
        const val COOKIE_FIELD = "cookie"
    }
}

/** Account overlay events; all mutations go through [AccountReducerV2]. */
sealed interface AccountEventV2 {
    data class Open(
        val sourceId: String? = null,
        val focus: AccountFocusV2 = AccountFocusV2.Accounts,
    ) : AccountEventV2

    data class SourcesLoaded(val sources: List<AccountSourceV2>) : AccountEventV2
    data class AccountsLoaded(val accounts: List<AccountV2>) : AccountEventV2
    data class AccountsFailed(val message: String) : AccountEventV2

    data class SelectSource(val sourceId: String) : AccountEventV2
    data class StrategyLoaded(val sourceId: String, val strategy: LoginStrategy?) : AccountEventV2

    data object StartLogin : AccountEventV2
    data object CancelLogin : AccountEventV2
    data class SubmitLogin(val inputs: Map<String, String>) : AccountEventV2
    data class LoginSucceeded(val account: AccountV2) : AccountEventV2
    data class LoginFailed(val message: String) : AccountEventV2

    data class RequestSwitch(val accountId: String) : AccountEventV2
    data object ConfirmSwitch : AccountEventV2
    data class SwitchSucceeded(val accountId: String) : AccountEventV2
    data class SwitchFailed(val message: String) : AccountEventV2

    data class RequestSignOut(val accountId: String) : AccountEventV2
    data object ConfirmSignOut : AccountEventV2
    data class SignOutSucceeded(val accountId: String) : AccountEventV2
    data class SignOutFailed(val message: String) : AccountEventV2

    /** Server answer for one account; [AccountVerificationV2.Expired] drives the banner. */
    data class VerificationFinished(
        val accountId: String,
        val result: AccountVerificationV2,
    ) : AccountEventV2

    /** Opens the login form for the source of the expired account and replaces it on success. */
    data class RequestReauthenticate(val accountId: String) : AccountEventV2

    /** Asks the source to invalidate the credential on the server (not a local sign-out). */
    data class RequestRevoke(val accountId: String) : AccountEventV2
    data object ConfirmRevoke : AccountEventV2
    data object CancelRevoke : AccountEventV2
    data class RevokeSucceeded(val accountId: String) : AccountEventV2
    data class RevokeFailed(val message: String) : AccountEventV2

    data class RequestCredentialCopy(val accountId: String) : AccountEventV2
    data object ConfirmCredentialCopy : AccountEventV2
    data object CancelCredentialCopy : AccountEventV2
    data class CredentialLoaded(val accountId: String, val value: String) : AccountEventV2
    data object CopyHandled : AccountEventV2
    data class CopyFailed(val message: String) : AccountEventV2

    data object StartQrImport : AccountEventV2
    data class QrDraftChanged(val text: String) : AccountEventV2
    data object SubmitQrImport : AccountEventV2
    data class QrImportRejected(val message: String) : AccountEventV2
    data object CancelQrImport : AccountEventV2

    data object DismissNotice : AccountEventV2
    data object CancelConfirm : AccountEventV2
    data object DismissError : AccountEventV2
    data object Close : AccountEventV2
}

/** One-shot side effects executed by [AccountStoreV2]. */
sealed interface AccountEffectV2 {
    data class ResolveStrategy(val sourceId: String) : AccountEffectV2
    data object RefreshSources : AccountEffectV2
    data object RefreshAccounts : AccountEffectV2
    data class Switch(val account: AccountV2) : AccountEffectV2
    data class SignOut(val account: AccountV2) : AccountEffectV2
    data class Login(val sourceId: String, val inputs: Map<String, String>) : AccountEffectV2
    data class Verify(val account: AccountV2) : AccountEffectV2
    data class LoadCredential(val account: AccountV2) : AccountEffectV2
    data class Revoke(val account: AccountV2) : AccountEffectV2
    data class QrImport(val sourceId: String, val inputs: Map<String, String>) : AccountEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class AccountReductionV2(
    val state: AccountStateV2,
    val effects: List<AccountEffectV2> = emptyList(),
)
