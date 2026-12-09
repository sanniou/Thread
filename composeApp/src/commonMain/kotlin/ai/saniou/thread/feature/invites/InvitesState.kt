package ai.saniou.thread.feature.invites

import androidx.compose.runtime.Immutable

/** Whole-sheet phase for the pending-invite read. */
enum class InvitesPhase { Loading, Ready, Error }

/**
 * One pending invite, already display-ready.
 *
 * [email] is null for reusable links. [url] stays nullable because Discourse
 * only returns the full link to accounts with invite-detail permission; the copy
 * action is hidden in that case instead of copying an invented URL.
 */
@Immutable
data class Invite(
    val id: String,
    val email: String? = null,
    val url: String? = null,
    val redeemedCount: Int = 0,
    val maxRedemptions: Int? = null,
    val createdLabel: String? = null,
    val expiresLabel: String? = null,
) {
    val title: String get() = email?.takeIf { it.isNotBlank() } ?: "公开邀请链接"

    val isEmailInvite: Boolean get() = !email.isNullOrBlank()

    val canCopy: Boolean get() = !url.isNullOrBlank()

    /** Uses the source's redemption limit when it reports one. */
    val redemptionLabel: String
        get() = maxRedemptions?.let { "已使用 $redeemedCount / $it" } ?: "已使用 $redeemedCount 次"

    val metaLine: String
        get() = listOfNotNull(
            redemptionLabel,
            expiresLabel?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
}

/** Create-form draft. Blank optional fields mean "let the source decide". */
@Immutable
data class InviteDraft(
    val email: String = "",
    val maxRedemptions: String = "",
    val expiresDays: String = "30",
)

/**
 * The single immutable state of the invite sheet. The sheet is open exactly when
 * the host composes it; this state only owns the connector outcome.
 */
@Immutable
data class InvitesState(
    val sourceId: String,
    val sourceName: String = "",
    val phase: InvitesPhase = InvitesPhase.Loading,
    val invites: List<Invite> = emptyList(),
    val error: String? = null,
    val draft: InviteDraft = InviteDraft(),
    val creating: Boolean = false,
    val createError: String? = null,
    val pendingRevokeId: String? = null,
    val revokingId: String? = null,
    val bannerMessage: String? = null,
    val actionError: String? = null,
) {
    val canCreate: Boolean get() = !creating && phase != InvitesPhase.Loading
}

/** Sheet events; every mutation goes through [InvitesReducer]. */
sealed interface InvitesEvent {
    data object Load : InvitesEvent

    data class Loaded(val invites: List<Invite>) : InvitesEvent

    data class LoadFailed(val message: String) : InvitesEvent

    data class EmailChanged(val value: String) : InvitesEvent

    data class MaxRedemptionsChanged(val value: String) : InvitesEvent

    data class ExpiresDaysChanged(val value: String) : InvitesEvent

    data object Create : InvitesEvent

    data class Created(val invite: Invite) : InvitesEvent

    data class CreateFailed(val message: String) : InvitesEvent

    data class CopyUrl(val url: String?) : InvitesEvent

    data class RequestRevoke(val inviteId: String) : InvitesEvent

    data object CancelRevoke : InvitesEvent

    data class ConfirmRevoke(val inviteId: String) : InvitesEvent

    data class Revoked(val inviteId: String) : InvitesEvent

    data class RevokeFailed(val message: String) : InvitesEvent

    data object Retry : InvitesEvent

    data object DismissBanner : InvitesEvent
}

/** One-shot side effects executed by [InvitesStore]. */
sealed interface InvitesEffect {
    data class Load(val sourceId: String) : InvitesEffect

    data class Create(
        val sourceId: String,
        val email: String?,
        val maxRedemptions: Int?,
        val expiresDays: Int?,
    ) : InvitesEffect

    data class Copy(val text: String) : InvitesEffect

    data class Revoke(val sourceId: String, val inviteId: String) : InvitesEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class InvitesReduction(
    val state: InvitesState,
    val effects: List<InvitesEffect> = emptyList(),
)
