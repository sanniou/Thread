package ai.saniou.thread.v2.invites

import androidx.compose.runtime.Immutable

/** Whole-sheet phase for the pending-invite read. */
enum class InvitesPhaseV2 { Loading, Ready, Error }

/**
 * One pending invite, already display-ready.
 *
 * [email] is null for reusable links. [url] stays nullable because Discourse
 * only returns the full link to accounts with invite-detail permission; the copy
 * action is hidden in that case instead of copying an invented URL.
 */
@Immutable
data class InviteV2(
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
data class InviteDraftV2(
    val email: String = "",
    val maxRedemptions: String = "",
    val expiresDays: String = "30",
)

/**
 * The single immutable state of the invite sheet. The sheet is open exactly when
 * the host composes it; this state only owns the connector outcome.
 */
@Immutable
data class InvitesStateV2(
    val sourceId: String,
    val sourceName: String = "",
    val phase: InvitesPhaseV2 = InvitesPhaseV2.Loading,
    val invites: List<InviteV2> = emptyList(),
    val error: String? = null,
    val draft: InviteDraftV2 = InviteDraftV2(),
    val creating: Boolean = false,
    val createError: String? = null,
    val pendingRevokeId: String? = null,
    val revokingId: String? = null,
    val bannerMessage: String? = null,
    val actionError: String? = null,
) {
    val canCreate: Boolean get() = !creating && phase != InvitesPhaseV2.Loading
}

/** Sheet events; every mutation goes through [InvitesReducerV2]. */
sealed interface InvitesEventV2 {
    data object Load : InvitesEventV2

    data class Loaded(val invites: List<InviteV2>) : InvitesEventV2

    data class LoadFailed(val message: String) : InvitesEventV2

    data class EmailChanged(val value: String) : InvitesEventV2

    data class MaxRedemptionsChanged(val value: String) : InvitesEventV2

    data class ExpiresDaysChanged(val value: String) : InvitesEventV2

    data object Create : InvitesEventV2

    data class Created(val invite: InviteV2) : InvitesEventV2

    data class CreateFailed(val message: String) : InvitesEventV2

    data class CopyUrl(val url: String?) : InvitesEventV2

    data class RequestRevoke(val inviteId: String) : InvitesEventV2

    data object CancelRevoke : InvitesEventV2

    data class ConfirmRevoke(val inviteId: String) : InvitesEventV2

    data class Revoked(val inviteId: String) : InvitesEventV2

    data class RevokeFailed(val message: String) : InvitesEventV2

    data object Retry : InvitesEventV2

    data object DismissBanner : InvitesEventV2
}

/** One-shot side effects executed by [InvitesStoreV2]. */
sealed interface InvitesEffectV2 {
    data class Load(val sourceId: String) : InvitesEffectV2

    data class Create(
        val sourceId: String,
        val email: String?,
        val maxRedemptions: Int?,
        val expiresDays: Int?,
    ) : InvitesEffectV2

    data class Copy(val text: String) : InvitesEffectV2

    data class Revoke(val sourceId: String, val inviteId: String) : InvitesEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class InvitesReductionV2(
    val state: InvitesStateV2,
    val effects: List<InvitesEffectV2> = emptyList(),
)
