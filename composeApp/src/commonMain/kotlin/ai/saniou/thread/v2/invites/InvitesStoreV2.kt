package ai.saniou.thread.v2.invites

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Executes [InvitesEffectV2]s and owns the invite sheet state. */
class InvitesStoreV2(
    private val dependencies: InvitesDependenciesV2,
    private val scope: CoroutineScope,
    initialState: InvitesStateV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<InvitesStateV2> = mutableState.asStateFlow()

    private var started = false
    private var loadJob: Job? = null

    fun start() {
        if (started) return
        started = true
        dispatch(InvitesEventV2.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: InvitesEventV2) {
        val reduction = InvitesReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: InvitesEffectV2) {
        when (effect) {
            is InvitesEffectV2.Load -> load(effect)
            is InvitesEffectV2.Create -> create(effect)
            is InvitesEffectV2.Copy -> dependencies.copy(effect.text)
            is InvitesEffectV2.Revoke -> revoke(effect)
        }
    }

    private fun load(effect: InvitesEffectV2.Load) {
        loadJob?.cancel()
        loadJob = scope.launch {
            dependencies.list(effect.sourceId).fold(
                onSuccess = { invites -> dispatch(InvitesEventV2.Loaded(invites)) },
                onFailure = { error ->
                    dispatch(
                        InvitesEventV2.LoadFailed(error.message ?: "加载邀请列表失败"),
                    )
                },
            )
        }
    }

    private fun create(effect: InvitesEffectV2.Create) {
        scope.launch {
            dependencies.create(
                sourceId = effect.sourceId,
                email = effect.email,
                maxRedemptions = effect.maxRedemptions,
                expiresDays = effect.expiresDays,
            ).fold(
                onSuccess = { invite -> dispatch(InvitesEventV2.Created(invite)) },
                onFailure = { error ->
                    dispatch(InvitesEventV2.CreateFailed(error.message ?: "创建邀请失败"))
                },
            )
        }
    }

    private fun revoke(effect: InvitesEffectV2.Revoke) {
        scope.launch {
            dependencies.revoke(effect.sourceId, effect.inviteId).fold(
                onSuccess = { dispatch(InvitesEventV2.Revoked(effect.inviteId)) },
                onFailure = { error ->
                    dispatch(InvitesEventV2.RevokeFailed(error.message ?: "撤销邀请失败"))
                },
            )
        }
    }
}
