package ai.saniou.thread.v2.invites

/**
 * Pure invite reducer: validation and state only, every connector call is an
 * effect. Validation is honest — the sheet never sends a malformed email or a
 * non-positive redemption limit and silently succeeds.
 */
object InvitesReducerV2 {
    internal const val MAX_REDEMPTIONS_LIMIT = 10_000
    internal const val MAX_EXPIRES_DAYS = 3_650

    private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun reduce(state: InvitesStateV2, event: InvitesEventV2): InvitesReductionV2 =
        when (event) {
            InvitesEventV2.Load -> state.copy(
                phase = InvitesPhaseV2.Loading,
                error = null,
                actionError = null,
            ).reduction(InvitesEffectV2.Load(state.sourceId))

            is InvitesEventV2.Loaded -> state.copy(
                phase = InvitesPhaseV2.Ready,
                invites = event.invites,
                error = null,
            ).reduction()

            is InvitesEventV2.LoadFailed -> state.copy(
                phase = InvitesPhaseV2.Error,
                error = event.message.ifBlank { "加载邀请列表失败" },
            ).reduction()

            is InvitesEventV2.EmailChanged -> state.copy(
                draft = state.draft.copy(email = event.value),
                createError = null,
            ).reduction()

            is InvitesEventV2.MaxRedemptionsChanged -> state.copy(
                draft = state.draft.copy(maxRedemptions = event.value),
                createError = null,
            ).reduction()

            is InvitesEventV2.ExpiresDaysChanged -> state.copy(
                draft = state.draft.copy(expiresDays = event.value),
                createError = null,
            ).reduction()

            InvitesEventV2.Create -> onCreate(state)
            is InvitesEventV2.Created -> state.copy(
                invites = (listOf(event.invite) + state.invites)
                    .distinctBy { it.id },
                // Creating succeeds even when the pending list could not be read:
                // keep the failure visible instead of claiming a complete list.
                phase = if (state.phase == InvitesPhaseV2.Error) {
                    InvitesPhaseV2.Error
                } else {
                    InvitesPhaseV2.Ready
                },
                creating = false,
                createError = null,
                draft = InviteDraftV2(),
                bannerMessage = "邀请链接已创建",
                actionError = null,
            ).reduction()

            is InvitesEventV2.CreateFailed -> state.copy(
                creating = false,
                createError = event.message.ifBlank { "创建邀请失败" },
            ).reduction()

            is InvitesEventV2.CopyUrl -> {
                val url = event.url?.takeIf { it.isNotBlank() }
                if (url == null) {
                    state.copy(
                        actionError = "该邀请没有可复制的链接",
                    ).reduction()
                } else {
                    state.copy(
                        bannerMessage = "已复制邀请链接",
                        actionError = null,
                    ).reduction(InvitesEffectV2.Copy(url))
                }
            }

            is InvitesEventV2.RequestRevoke -> state.copy(
                pendingRevokeId = event.inviteId.takeIf { it.isNotBlank() },
                actionError = null,
            ).reduction()

            InvitesEventV2.CancelRevoke -> state.copy(pendingRevokeId = null).reduction()

            is InvitesEventV2.ConfirmRevoke -> onConfirmRevoke(state, event.inviteId)
            is InvitesEventV2.Revoked -> state.copy(
                invites = state.invites.filterNot { it.id == event.inviteId },
                pendingRevokeId = null,
                revokingId = null,
                bannerMessage = "邀请已撤销",
                actionError = null,
            ).reduction()

            is InvitesEventV2.RevokeFailed -> state.copy(
                pendingRevokeId = null,
                revokingId = null,
                actionError = event.message.ifBlank { "撤销邀请失败" },
            ).reduction()

            InvitesEventV2.Retry -> state.copy(
                phase = InvitesPhaseV2.Loading,
                error = null,
                actionError = null,
            ).reduction(InvitesEffectV2.Load(state.sourceId))

            InvitesEventV2.DismissBanner -> state.copy(
                bannerMessage = null,
                actionError = null,
            ).reduction()
        }

    private fun onCreate(state: InvitesStateV2): InvitesReductionV2 {
        if (state.creating) return state.reduction()
        val email = state.draft.email.trim()
        val maxRedemptions = state.draft.maxRedemptions.trim()
        val expiresDays = state.draft.expiresDays.trim()

        val validationError = when {
            email.isNotEmpty() && !EMAIL_PATTERN.matches(email) ->
                "请输入有效的邮箱地址，或留空创建公开链接"

            maxRedemptions.isNotEmpty() &&
                (maxRedemptions.toIntOrNull()?.takeIf { it in 1..MAX_REDEMPTIONS_LIMIT } == null) ->
                "最大使用次数需为 1–$MAX_REDEMPTIONS_LIMIT 的整数"

            expiresDays.isNotEmpty() &&
                (expiresDays.toIntOrNull()?.takeIf { it in 1..MAX_EXPIRES_DAYS } == null) ->
                "有效期需为 1–$MAX_EXPIRES_DAYS 天，或留空"

            else -> null
        }
        if (validationError != null) {
            return state.copy(createError = validationError).reduction()
        }
        return state.copy(
            creating = true,
            createError = null,
            bannerMessage = null,
            actionError = null,
        ).reduction(
            InvitesEffectV2.Create(
                sourceId = state.sourceId,
                email = email.takeIf { it.isNotEmpty() },
                maxRedemptions = maxRedemptions.toIntOrNull(),
                expiresDays = expiresDays.toIntOrNull(),
            ),
        )
    }

    private fun onConfirmRevoke(
        state: InvitesStateV2,
        inviteId: String,
    ): InvitesReductionV2 {
        if (inviteId.isBlank() || state.revokingId != null) return state.reduction()
        return state.copy(
            pendingRevokeId = null,
            revokingId = inviteId,
            actionError = null,
        ).reduction(InvitesEffectV2.Revoke(state.sourceId, inviteId))
    }

    private fun InvitesStateV2.reduction(vararg effects: InvitesEffectV2): InvitesReductionV2 =
        InvitesReductionV2(this, effects.toList())
}
