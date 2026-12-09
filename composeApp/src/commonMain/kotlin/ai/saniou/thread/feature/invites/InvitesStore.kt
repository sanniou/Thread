package ai.saniou.thread.feature.invites

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Executes [InvitesEffect]s and owns the invite sheet state. */
class InvitesStore(
    private val dependencies: InvitesDependencies,
    private val scope: CoroutineScope,
    initialState: InvitesState,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<InvitesState> = mutableState.asStateFlow()

    private var started = false
    private var loadJob: Job? = null

    fun start() {
        if (started) return
        started = true
        dispatch(InvitesEvent.Load)
    }

    fun stop() {
        loadJob?.cancel()
    }

    fun dispatch(event: InvitesEvent) {
        val reduction = InvitesReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: InvitesEffect) {
        when (effect) {
            is InvitesEffect.Load -> load(effect)
            is InvitesEffect.Create -> create(effect)
            is InvitesEffect.Copy -> dependencies.copy(effect.text)
            is InvitesEffect.Revoke -> revoke(effect)
        }
    }

    private fun load(effect: InvitesEffect.Load) {
        loadJob?.cancel()
        loadJob = scope.launch {
            dependencies.list(effect.sourceId).fold(
                onSuccess = { invites -> dispatch(InvitesEvent.Loaded(invites)) },
                onFailure = { error ->
                    dispatch(
                        InvitesEvent.LoadFailed(error.message ?: "加载邀请列表失败"),
                    )
                },
            )
        }
    }

    private fun create(effect: InvitesEffect.Create) {
        scope.launch {
            dependencies.create(
                sourceId = effect.sourceId,
                email = effect.email,
                maxRedemptions = effect.maxRedemptions,
                expiresDays = effect.expiresDays,
            ).fold(
                onSuccess = { invite -> dispatch(InvitesEvent.Created(invite)) },
                onFailure = { error ->
                    dispatch(InvitesEvent.CreateFailed(error.message ?: "创建邀请失败"))
                },
            )
        }
    }

    private fun revoke(effect: InvitesEffect.Revoke) {
        scope.launch {
            dependencies.revoke(effect.sourceId, effect.inviteId).fold(
                onSuccess = { dispatch(InvitesEvent.Revoked(effect.inviteId)) },
                onFailure = { error ->
                    dispatch(InvitesEvent.RevokeFailed(error.message ?: "撤销邀请失败"))
                },
            )
        }
    }
}
