package ai.saniou.thread.feature.account

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.user.LoginStrategy
import androidx.compose.runtime.Immutable

/** One source that can own accounts, as the account sheet needs it. */
@Immutable
data class AccountSource(
    val id: String,
    val name: String,
    val accent: ThreadSource,
    val supportsLogin: Boolean = false,
    /** The source can invalidate a stored credential on its own server. */
    val supportsRevoke: Boolean = false,
    /** True when the site exposes its own cookie list (NMB 饼干管理). */
    val supportsSiteCookies: Boolean = false,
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
data class Account(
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
enum class AccountSheetMode { Closed, List, Login }

/**
 * Why the overlay was opened. The shell maps `Details` / `Manage` / `Switch` to
 * the list and `SignOut` to a prefilled destructive confirm.
 */
enum class AccountFocus { Accounts, SignOut }

/** Removed account plus its position, so a failed sign-out can restore the row. */
@Immutable
data class RemovedAccount(
    val sourceId: String,
    val index: Int,
    val account: Account,
)

/** The current account before an optimistic switch; used to roll the marker back. */
@Immutable
data class SwitchRollback(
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
data class AccountQrImport(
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
sealed interface AccountVerification {
    data object Valid : AccountVerification
    data class Expired(val message: String) : AccountVerification
    data class Unsupported(val message: String) : AccountVerification
    data class Failed(val message: String) : AccountVerification
}

/**
 * The single immutable state of the account sheet.
 *
 * Accounts are grouped by source because every section of the sheet (source tabs,
 * empty state, current marker) reads one source at a time. The repository flow is
 * authoritative: every [AccountEvent.AccountsLoaded] replaces the whole map.
 *
 * Secrets never live in this state: [pendingCopy] holds one credential for exactly the frame
 * that writes it to the clipboard, and the row/sheet renders only [notice].
 */
@Immutable
data class AccountState(
    val sources: List<AccountSource> = emptyList(),
    val accountsBySource: Map<String, List<Account>> = emptyMap(),
    val selectedSourceId: String = "",
    val mode: AccountSheetMode = AccountSheetMode.Closed,
    val focus: AccountFocus = AccountFocus.Accounts,
    val loginStrategy: LoginStrategy? = null,
    val loaded: Boolean = false,
    val submitting: Boolean = false,
    val errorMessage: String? = null,
    val pendingSignOut: Account? = null,
    val pendingSwitch: Account? = null,
    val lastRemoved: RemovedAccount? = null,
    val lastSwitch: SwitchRollback? = null,
    /** Accounts whose credential the server refused, with its own message. */
    val expired: Map<String, String> = emptyMap(),
    /** Accounts with a verification request in flight. */
    val verifying: Set<String> = emptySet(),
    /** Set right after [AccountEvent.Open]; the first account load then verifies once. */
    val verifyOnLoad: Boolean = false,
    /** Copy confirm currently open (the raw credential is never read before the confirm). */
    val copyTarget: Account? = null,
    /** The credential awaiting a clipboard write; cleared by [AccountEvent.CopyHandled]. */
    val pendingCopy: String? = null,
    /** Muted, non-error feedback ("已复制"). */
    val notice: String? = null,
    /** QR / pasted-cookie import sub-sheet, null when closed. */
    val qrImport: AccountQrImport? = null,
    /** Site-owned cookie list (NMB 饼干管理) being imported; null when closed. */
    val siteCookies: AccountSiteCookieSheet? = null,
    /** Account being replaced by a fresh login; removed once the new one is stored. */
    val reauthFor: Account? = null,
    /** Account whose server-side revocation is awaiting confirmation. */
    val revokeTarget: Account? = null,
) {
    val isOpen: Boolean get() = mode != AccountSheetMode.Closed

    val selectedSource: AccountSource?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val selectedAccounts: List<Account>
        get() = accountsFor(selectedSourceId)

    /** One current account per source, in source order. */
    val currentAccounts: List<Account>
        get() = accountsBySource.values.flatten().filter { it.isCurrent }

    val selectedCurrentAccount: Account?
        get() = currentAccountFor(selectedSourceId)

    val canLogin: Boolean
        get() = selectedSource?.supportsLogin == true

    /** Every account the server has refused, in source order. */
    val expiredAccounts: List<Account>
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

    fun source(sourceId: String): AccountSource? =
        sources.firstOrNull { it.id == sourceId }

    fun accountsFor(sourceId: String): List<Account> =
        accountsBySource[sourceId].orEmpty()

    fun currentAccountFor(sourceId: String): Account? =
        accountsFor(sourceId).firstOrNull { it.isCurrent }

    fun account(accountId: String): Account? =
        accountsBySource.values.asSequence().flatten().firstOrNull { it.id == accountId }

    fun isExpired(accountId: String): Boolean = expired.containsKey(accountId)

    fun expiryMessage(accountId: String): String? = expired[accountId]

    private companion object {
        /** The field key every cookie-import login form declares (`NmbSource.loginStrategy`). */
        const val COOKIE_FIELD = "cookie"
    }
}

/** Account overlay events; all mutations go through [AccountReducer]. */
sealed interface AccountEvent {
    data class Open(
        val sourceId: String? = null,
        val focus: AccountFocus = AccountFocus.Accounts,
    ) : AccountEvent

    data class SourcesLoaded(val sources: List<AccountSource>) : AccountEvent
    data class AccountsLoaded(val accounts: List<Account>) : AccountEvent
    data class AccountsFailed(val message: String) : AccountEvent

    data class SelectSource(val sourceId: String) : AccountEvent
    data class StrategyLoaded(val sourceId: String, val strategy: LoginStrategy?) : AccountEvent

    data object StartLogin : AccountEvent
    data object CancelLogin : AccountEvent
    data class SubmitLogin(val inputs: Map<String, String>) : AccountEvent
    data class LoginSucceeded(val account: Account) : AccountEvent
    data class LoginFailed(val message: String) : AccountEvent

    data class RequestSwitch(val accountId: String) : AccountEvent
    data object ConfirmSwitch : AccountEvent
    data class SwitchSucceeded(val accountId: String) : AccountEvent
    data class SwitchFailed(val message: String) : AccountEvent

    data class RequestSignOut(val accountId: String) : AccountEvent
    data object ConfirmSignOut : AccountEvent
    data class SignOutSucceeded(val accountId: String) : AccountEvent
    data class SignOutFailed(val message: String) : AccountEvent

    /** Server answer for one account; [AccountVerification.Expired] drives the banner. */
    data class VerificationFinished(
        val accountId: String,
        val result: AccountVerification,
    ) : AccountEvent

    /** Opens the login form for the source of the expired account and replaces it on success. */
    data class RequestReauthenticate(val accountId: String) : AccountEvent

    /** Asks the source to invalidate the credential on the server (not a local sign-out). */
    data class RequestRevoke(val accountId: String) : AccountEvent
    data object ConfirmRevoke : AccountEvent
    data object CancelRevoke : AccountEvent
    data class RevokeSucceeded(val accountId: String) : AccountEvent
    data class RevokeFailed(val message: String) : AccountEvent

    data class RequestCredentialCopy(val accountId: String) : AccountEvent
    data object ConfirmCredentialCopy : AccountEvent
    data object CancelCredentialCopy : AccountEvent
    data class CredentialLoaded(val accountId: String, val value: String) : AccountEvent
    data object CopyHandled : AccountEvent
    data class CopyFailed(val message: String) : AccountEvent

    data object StartQrImport : AccountEvent
    data class QrDraftChanged(val text: String) : AccountEvent
    data object SubmitQrImport : AccountEvent
    data class QrImportRejected(val message: String) : AccountEvent
    data object CancelQrImport : AccountEvent

    /** QR / pasted-cookie import sub-sheet opened, closed by [AccountEvent.CancelQrImport]. */
    data object StartSiteCookieImport : AccountEvent
    data object CancelSiteCookieImport : AccountEvent
    data class SiteCookiesLoaded(
        val sourceId: String,
        val cookies: List<SiteCookie>,
    ) : AccountEvent
    data class SiteCookiesFailed(val message: String) : AccountEvent
    data class ImportSiteCookie(val cookieId: String) : AccountEvent
    data class SiteCookieLoginSucceeded(val account: Account) : AccountEvent
    data class SiteCookieLoginFailed(val message: String) : AccountEvent

    data object DismissNotice : AccountEvent
    data object CancelConfirm : AccountEvent
    data object DismissError : AccountEvent
    data object Close : AccountEvent
}

/** One-shot side effects executed by [AccountStore]. */
sealed interface AccountEffect {
    data class ResolveStrategy(val sourceId: String) : AccountEffect
    data object RefreshSources : AccountEffect
    data object RefreshAccounts : AccountEffect
    data class Switch(val account: Account) : AccountEffect
    data class SignOut(val account: Account) : AccountEffect
    data class Login(val sourceId: String, val inputs: Map<String, String>) : AccountEffect
    data class Verify(val account: Account) : AccountEffect
    data class LoadCredential(val account: Account) : AccountEffect
    data class Revoke(val account: Account) : AccountEffect
    data class QrImport(val sourceId: String, val inputs: Map<String, String>) : AccountEffect
    data class LoadSiteCookies(val sourceId: String) : AccountEffect
    data class SiteCookieLogin(
        val sourceId: String,
        val cookie: String,
    ) : AccountEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class AccountReduction(
    val state: AccountState,
    val effects: List<AccountEffect> = emptyList(),
)
