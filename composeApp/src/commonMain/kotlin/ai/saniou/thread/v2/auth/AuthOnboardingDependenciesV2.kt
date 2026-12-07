package ai.saniou.thread.v2.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Narrow port for the first-run overlay: the source list plus one persisted flag.
 *
 * It deliberately has no login method. 登录账户 only *opens* the account overlay (which owns the
 * credentials and the server probe); this screen would otherwise become a second, weaker login
 * path that could claim success without an account row.
 */
interface AuthOnboardingDependenciesV2 {
    /** Sources that could be signed into, in catalog order. */
    fun sources(): List<AuthOnboardingSourceV2>

    /** True once the reader picked guest or login on this install. */
    suspend fun isCompleted(): Boolean

    /** Stores the choice; a failure must be surfaced, not retried silently. */
    suspend fun markCompleted()
}

/**
 * Loads the first-run decision and executes the reducer's persistence effects.
 *
 * [start] is idempotent. A store failure to *read* the flag is treated as "not completed"
 * (`runCatching`), because a fresh install and an unreadable store both have to show the
 * choice; a failure to *write* is dispatched back as an error so the overlay stays open with
 * the reason instead of pretending the decision was saved.
 */
class AuthOnboardingStoreV2(
    private val dependencies: AuthOnboardingDependenciesV2,
    private val scope: CoroutineScope,
    initialState: AuthOnboardingStateV2 = AuthOnboardingStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<AuthOnboardingStateV2> = mutableState.asStateFlow()

    private var started: Boolean = false
    private var persistJob: Job? = null

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val completed = runCatching { dependencies.isCompleted() }.getOrDefault(false)
            val sources = runCatching { dependencies.sources() }.getOrDefault(emptyList())
            dispatch(
                if (completed) {
                    AuthOnboardingEventV2.Hidden(sources)
                } else {
                    AuthOnboardingEventV2.Opened(sources)
                },
            )
        }
    }

    fun dispatch(event: AuthOnboardingEventV2) {
        val reduction = AuthOnboardingReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: AuthOnboardingEffectV2) {
        persistJob?.cancel()
        persistJob = scope.launch {
            runCatching { dependencies.markCompleted() }.fold(
                onSuccess = { dispatch(AuthOnboardingEventV2.Persisted) },
                onFailure = {
                    dispatch(AuthOnboardingEventV2.Failed(it.message ?: "无法保存选择"))
                },
            )
        }
    }
}
