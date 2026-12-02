package ai.saniou.thread.app

import ai.saniou.thread.feature.challenge.UiChallengeHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Narrow collaborators of [ChallengeStateHolder]. The per-request `onResult` callback already
 * lives on the [UiChallengeHandler.ChallengeRequest]; this only needs the event stream and a way
 * to persist accepted cookies back into the challenge handler's cookie store.
 */
data class ChallengeDependencies(
    val challengeEvents: Flow<UiChallengeHandler.ChallengeRequest>,
    /** Forwards accepted cookies (and success flag) to the owner of the cookie store. */
    val forwardResult: suspend (sourceId: String, success: Boolean, cookies: String?) -> Unit,
)

/**
 * Owns the shell challenge surface: mirrors incoming verification requests and applies the
 * complete/dismiss outcomes. Plain class: no Compose/Voyager, runs on the injected [scope].
 *
 * Behavior preserved from `AppStateHolder`:
 * - a new challenge request replaces the current one;
 * - dismiss reports failure through the request callback and clears the surface;
 * - complete persists the cookies, reports success, then clears the surface;
 * - acting with no pending challenge is a no-op.
 */
class ChallengeStateHolder(
    private val dependencies: ChallengeDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<UiChallengeHandler.ChallengeRequest?>(null)
    val state: StateFlow<UiChallengeHandler.ChallengeRequest?> = _state.asStateFlow()

    private var job: Job? = null

    /** Starts the challenge event collector. Idempotent. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            dependencies.challengeEvents.collect { request ->
                _state.value = request
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun dismiss() {
        val request = _state.value ?: return
        request.onResult(false)
        _state.value = null
    }

    fun complete(cookies: String) {
        val request = _state.value ?: return
        scope.launch {
            dependencies.forwardResult(request.sourceId, true, cookies)
            request.onResult(true)
            _state.value = null
        }
    }
}
