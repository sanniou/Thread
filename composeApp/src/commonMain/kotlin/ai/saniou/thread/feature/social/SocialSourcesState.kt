package ai.saniou.thread.feature.social

import androidx.compose.runtime.Immutable

/**
 * One add/edit form. [id] is null for a new source; an edit keeps the account id
 * so saving updates the existing registration instead of creating a duplicate.
 */
@Immutable
data class SocialSourceForm(
    val id: String? = null,
    val displayName: String = "",
    val baseUrl: String = "",
    val accessToken: String = "",
) {
    val isNew: Boolean get() = id == null

    companion object {
        fun forAccount(account: SocialSourceAccount): SocialSourceForm = SocialSourceForm(
            id = account.id,
            displayName = account.name,
            baseUrl = account.baseUrl,
            // A stored token is never read back into the UI; blank means "keep it".
            accessToken = "",
        )
    }
}

/**
 * State of the "管理社交来源" sheet.
 *
 * [accounts] is the real repository list (enabled and disabled). [form] is the
 * inline add/edit step; [pendingRemovalId] is the inline delete confirmation.
 * Errors from the dependency are surfaced in [formError] / [actionError], never
 * converted into a fake success.
 */
@Immutable
data class SocialSourcesState(
    val accounts: List<SocialSourceAccount> = emptyList(),
    val loading: Boolean = true,
    val loadError: String? = null,
    val form: SocialSourceForm? = null,
    val saving: Boolean = false,
    val formError: String? = null,
    val pendingRemovalId: String? = null,
    val removingId: String? = null,
    val togglingIds: Set<String> = emptySet(),
    val notice: String? = null,
    val actionError: String? = null,
) {
    fun account(id: String?): SocialSourceAccount? =
        id?.let { wanted -> accounts.firstOrNull { it.id == wanted } }

    /** Local gate only; the adapter still validates before touching the repository. */
    val canSave: Boolean
        get() {
            val form = form ?: return false
            return !saving &&
                form.displayName.isNotBlank() &&
                form.baseUrl.isNotBlank() &&
                (!form.isNew || form.accessToken.isNotBlank())
        }
}

/** Events of the source-management sheet; every mutation flows through the reducer. */
sealed interface SocialSourcesEvent {
    data object Retry : SocialSourcesEvent

    data object StartAdd : SocialSourcesEvent
    data class StartEdit(val id: String) : SocialSourcesEvent

    data class DisplayNameChanged(val value: String) : SocialSourcesEvent
    data class BaseUrlChanged(val value: String) : SocialSourcesEvent
    data class AccessTokenChanged(val value: String) : SocialSourcesEvent
    data object CancelForm : SocialSourcesEvent
    data object Save : SocialSourcesEvent

    data class Toggle(val id: String, val enabled: Boolean) : SocialSourcesEvent

    data class RequestRemove(val id: String) : SocialSourcesEvent
    data object CancelRemove : SocialSourcesEvent
    data class ConfirmRemove(val id: String) : SocialSourcesEvent

    data object DismissNotice : SocialSourcesEvent

    data class Loaded(val accounts: List<SocialSourceAccount>) : SocialSourcesEvent
    data class LoadFailed(val message: String) : SocialSourcesEvent

    data class SaveSucceeded(val account: SocialSourceAccount) : SocialSourcesEvent
    data class SaveFailed(val message: String) : SocialSourcesEvent

    data class ToggleSucceeded(val id: String, val enabled: Boolean) : SocialSourcesEvent
    data class ToggleFailed(val id: String, val message: String) : SocialSourcesEvent

    data class RemoveSucceeded(val id: String) : SocialSourcesEvent
    data class RemoveFailed(val id: String, val message: String) : SocialSourcesEvent
}

/** One-shot I/O requested by [SocialSourcesReducer]. */
sealed interface SocialSourcesEffect {
    data object Load : SocialSourcesEffect
    data class Save(val draft: SocialSourceDraft) : SocialSourcesEffect
    data class SetEnabled(val id: String, val enabled: Boolean) : SocialSourcesEffect
    data class Remove(val id: String) : SocialSourcesEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialSourcesReduction(
    val state: SocialSourcesState,
    val effects: List<SocialSourcesEffect> = emptyList(),
)

internal fun SocialSourcesState.reduction(
    vararg effects: SocialSourcesEffect,
): SocialSourcesReduction = SocialSourcesReduction(this, effects.toList())
