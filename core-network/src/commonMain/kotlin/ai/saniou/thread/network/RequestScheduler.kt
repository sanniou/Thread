package ai.saniou.thread.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock

/**
 * Per-host admission control shared by every Ktor client in the process.
 *
 * Why a scheduler instead of a per-call semaphore: the audit found only a post-hoc backoff
 * after a 429 (`PersistentRefreshHistoryRepository`), so a burst from several pages could
 * still hit one host with dozens of parallel requests. This gate sits in the client plugin
 * chain (`SaniouNetworkGuard`), which every production client installs, so no caller can
 * bypass it by building its own request.
 *
 * Two limits, both per host:
 * - concurrency: at most [NetworkRateLimit.maxConcurrentPerHost] in-flight requests;
 * - window: at most [NetworkRateLimit.maxRequestsPerWindow] starts inside a rolling
 *   [NetworkRateLimit.windowMillis] window (disabled when the count is 0).
 *
 * The window is enforced by waiting for the oldest admission to age out instead of failing
 * the request: a rate limit must slow the app down, not break it. Configuration is read per
 * call, so changing it in Settings applies to the next request; in-flight requests finish
 * under the permits they already hold.
 *
 * [clock] and [delayFor] are seams for tests, which is why the window contract can be
 * asserted without sleeping in real time.
 */
class RequestScheduler(
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val delayFor: suspend (Long) -> Unit = { delay(it) },
) {

    private val lock = Mutex()
    private val hosts = mutableMapOf<String, HostState>()

    /** Runs [block] once a permit and a window slot for [host] are available. */
    suspend fun <T> schedule(
        host: String,
        config: NetworkRateLimit,
        block: suspend () -> T,
    ): T {
        val state = stateFor(host, config)
        return state.semaphore.withPermit {
            awaitWindow(state, config)
            block()
        }
    }

    private suspend fun stateFor(host: String, config: NetworkRateLimit): HostState = lock.withLock {
        val existing = hosts[host]
        if (existing != null && existing.concurrency == config.maxConcurrentPerHost) {
            return existing
        }
        // A changed concurrency needs a new Semaphore (permits are fixed at construction).
        // Requests already holding the old permit finish under it; new ones use the new one.
        HostState(config.maxConcurrentPerHost).also { hosts[host] = it }
    }

    private suspend fun awaitWindow(state: HostState, config: NetworkRateLimit) {
        if (!config.windowEnabled) return
        while (true) {
            val wait = lock.withLock {
                val now = clock()
                state.startsInWindow.removeAll { it <= now - config.windowMillis }
                if (state.startsInWindow.size < config.maxRequestsPerWindow) {
                    state.startsInWindow += now
                    return
                }
                val oldest = state.startsInWindow.min()
                (oldest + config.windowMillis - now).coerceAtLeast(1L)
            }
            delayFor(wait)
        }
    }

    private class HostState(val concurrency: Int) {
        val semaphore = Semaphore(concurrency)
        val startsInWindow = ArrayDeque<Long>()
    }
}

/**
 * Process-wide scheduler the production clients install.
 *
 * One instance per process is deliberate: the per-host limit is about the *host*, not about
 * one Ktor client, and the app builds a client per API surface.
 */
object GlobalRequestScheduler {
    val instance: RequestScheduler = RequestScheduler()
}
