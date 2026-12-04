package ai.saniou.thread.v2.social

import androidx.compose.runtime.Immutable

/**
 * One add/edit form. [id] is null for a new source; an edit keeps the account id
 * so saving updates the existing registration instead of creating a duplicate.
 */
@Immutable
data class SocialSourceFormV2(
    val id: String? = null,
    val displayName: String = "",
    val baseUrl: String = "",
    val accessToken: String = "",
) {
    val isNew: Boolean get() = id == null

    companion object {
        fun forAccount(account: SocialSourceAccountV2): SocialSourceFormV2 = SocialSourceFormV2(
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
data class SocialSourcesStateV2(
    val accounts: List<SocialSourceAccountV2> = emptyList(),
    val loading: Boolean = true,
    val loadError: String? = null,
    val form: SocialSourceFormV2? = null,
    val saving: Boolean = false,
    val formError: String? = null,
    val pendingRemovalId: String? = null,
    val removingId: String? = null,
    val togglingIds: Set<String> = emptySet(),
    val notice: String? = null,
    val actionError: String? = null,
) {
    fun account(id: String?): SocialSourceAccountV2? =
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
sealed interface SocialSourcesEventV2 {
    data object Retry : SocialSourcesEventV2

    data object StartAdd : SocialSourcesEventV2
    data class StartEdit(val id: String) : SocialSourcesEventV2

    data class DisplayNameChanged(val value: String) : SocialSourcesEventV2
    data class BaseUrlChanged(val value: String) : SocialSourcesEventV2
    data class AccessTokenChanged(val value: String) : SocialSourcesEventV2
    data object CancelForm : SocialSourcesEventV2
    data object Save : SocialSourcesEventV2

    data class Toggle(val id: String, val enabled: Boolean) : SocialSourcesEventV2

    data class RequestRemove(val id: String) : SocialSourcesEventV2
    data object CancelRemove : SocialSourcesEventV2
    data class ConfirmRemove(val id: String) : SocialSourcesEventV2

    data object DismissNotice : SocialSourcesEventV2

    data class Loaded(val accounts: List<SocialSourceAccountV2>) : SocialSourcesEventV2
    data class LoadFailed(val message: String) : SocialSourcesEventV2

    data class SaveSucceeded(val account: SocialSourceAccountV2) : SocialSourcesEventV2
    data class SaveFailed(val message: String) : SocialSourcesEventV2

    data class ToggleSucceeded(val id: String, val enabled: Boolean) : SocialSourcesEventV2
    data class ToggleFailed(val id: String, val message: String) : SocialSourcesEventV2

    data class RemoveSucceeded(val id: String) : SocialSourcesEventV2
    data class RemoveFailed(val id: String, val message: String) : SocialSourcesEventV2
}

/** One-shot I/O requested by [SocialSourcesReducerV2]. */
sealed interface SocialSourcesEffectV2 {
    data object Load : SocialSourcesEffectV2
    data class Save(val draft: SocialSourceDraftV2) : SocialSourcesEffectV2
    data class SetEnabled(val id: String, val enabled: Boolean) : SocialSourcesEffectV2
    data class Remove(val id: String) : SocialSourcesEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SocialSourcesReductionV2(
    val state: SocialSourcesStateV2,
    val effects: List<SocialSourcesEffectV2> = emptyList(),
)

internal fun SocialSourcesStateV2.reduction(
    vararg effects: SocialSourcesEffectV2,
): SocialSourcesReductionV2 = SocialSourcesReductionV2(this, effects.toList())
