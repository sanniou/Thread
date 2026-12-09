package ai.saniou.thread.feature.invites

/**
 * Pure invite reducer: validation and state only, every connector call is an
 * effect. Validation is honest — the sheet never sends a malformed email or a
 * non-positive redemption limit and silently succeeds.
 */
object InvitesReducer {
    internal const val MAX_REDEMPTIONS_LIMIT = 10_000
    internal const val MAX_EXPIRES_DAYS = 3_650

    private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun reduce(state: InvitesState, event: InvitesEvent): InvitesReduction =
        when (event) {
            InvitesEvent.Load -> state.copy(
                phase = InvitesPhase.Loading,
                error = null,
                actionError = null,
            ).reduction(InvitesEffect.Load(state.sourceId))

            is InvitesEvent.Loaded -> state.copy(
                phase = InvitesPhase.Ready,
                invites = event.invites,
                error = null,
            ).reduction()

            is InvitesEvent.LoadFailed -> state.copy(
                phase = InvitesPhase.Error,
                error = event.message.ifBlank { "加载邀请列表失败" },
            ).reduction()

            is InvitesEvent.EmailChanged -> state.copy(
                draft = state.draft.copy(email = event.value),
                createError = null,
            ).reduction()

            is InvitesEvent.MaxRedemptionsChanged -> state.copy(
                draft = state.draft.copy(maxRedemptions = event.value),
                createError = null,
            ).reduction()

            is InvitesEvent.ExpiresDaysChanged -> state.copy(
                draft = state.draft.copy(expiresDays = event.value),
                createError = null,
            ).reduction()

            InvitesEvent.Create -> onCreate(state)
            is InvitesEvent.Created -> state.copy(
                invites = (listOf(event.invite) + state.invites)
                    .distinctBy { it.id },
                // Creating succeeds even when the pending list could not be read:
                // keep the failure visible instead of claiming a complete list.
                phase = if (state.phase == InvitesPhase.Error) {
                    InvitesPhase.Error
                } else {
                    InvitesPhase.Ready
                },
                creating = false,
                createError = null,
                draft = InviteDraft(),
                bannerMessage = "邀请链接已创建",
                actionError = null,
            ).reduction()

            is InvitesEvent.CreateFailed -> state.copy(
                creating = false,
                createError = event.message.ifBlank { "创建邀请失败" },
            ).reduction()

            is InvitesEvent.CopyUrl -> {
                val url = event.url?.takeIf { it.isNotBlank() }
                if (url == null) {
                    state.copy(
                        actionError = "该邀请没有可复制的链接",
                    ).reduction()
                } else {
                    state.copy(
                        bannerMessage = "已复制邀请链接",
                        actionError = null,
                    ).reduction(InvitesEffect.Copy(url))
                }
            }

            is InvitesEvent.RequestRevoke -> state.copy(
                pendingRevokeId = event.inviteId.takeIf { it.isNotBlank() },
                actionError = null,
            ).reduction()

            InvitesEvent.CancelRevoke -> state.copy(pendingRevokeId = null).reduction()

            is InvitesEvent.ConfirmRevoke -> onConfirmRevoke(state, event.inviteId)
            is InvitesEvent.Revoked -> state.copy(
                invites = state.invites.filterNot { it.id == event.inviteId },
                pendingRevokeId = null,
                revokingId = null,
                bannerMessage = "邀请已撤销",
                actionError = null,
            ).reduction()

            is InvitesEvent.RevokeFailed -> state.copy(
                pendingRevokeId = null,
                revokingId = null,
                actionError = event.message.ifBlank { "撤销邀请失败" },
            ).reduction()

            InvitesEvent.Retry -> state.copy(
                phase = InvitesPhase.Loading,
                error = null,
                actionError = null,
            ).reduction(InvitesEffect.Load(state.sourceId))

            InvitesEvent.DismissBanner -> state.copy(
                bannerMessage = null,
                actionError = null,
            ).reduction()
        }

    private fun onCreate(state: InvitesState): InvitesReduction {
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
            InvitesEffect.Create(
                sourceId = state.sourceId,
                email = email.takeIf { it.isNotEmpty() },
                maxRedemptions = maxRedemptions.toIntOrNull(),
                expiresDays = expiresDays.toIntOrNull(),
            ),
        )
    }

    private fun onConfirmRevoke(
        state: InvitesState,
        inviteId: String,
    ): InvitesReduction {
        if (inviteId.isBlank() || state.revokingId != null) return state.reduction()
        return state.copy(
            pendingRevokeId = null,
            revokingId = inviteId,
            actionError = null,
        ).reduction(InvitesEffect.Revoke(state.sourceId, inviteId))
    }

    private fun InvitesState.reduction(vararg effects: InvitesEffect): InvitesReduction =
        InvitesReduction(this, effects.toList())
}
