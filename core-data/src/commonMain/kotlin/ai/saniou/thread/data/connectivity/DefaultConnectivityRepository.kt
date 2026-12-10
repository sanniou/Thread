package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityListener
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbeResult
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import ai.saniou.thread.domain.repository.ConnectivityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * Polling connectivity owner.
 *
 * The first probe runs immediately on [start]; until it settles the state is UNKNOWN, not
 * ONLINE. A probe that throws is treated as OFFLINE with the failure's own text: the app
 * could not verify a connection, so it must not claim one. Probes are serialized so a
 * banner retry cannot race the periodic loop.
 */
class DefaultConnectivityRepository(
    private val probe: ConnectivityProbe,
    private val scope: CoroutineScope,
    private val intervalMillis: Long = DEFAULT_INTERVAL_MILLIS,
    private val clock: Clock = Clock.System,
) : ConnectivityRepository {
    private val mutableState = MutableStateFlow(ConnectivityState())
    override val state: StateFlow<ConnectivityState> = mutableState.asStateFlow()
    private val listeners = mutableListOf<ConnectivityListener>()
    private val checkMutex = Mutex()
    private var polling: Job? = null

    override fun start() {
        if (polling?.isActive == true) return
        polling = scope.launch {
            while (isActive) {
                checkNow()
                delay(intervalMillis)
            }
        }
    }

    override fun stop() {
        polling?.cancel()
        polling = null
    }

    override fun addListener(listener: ConnectivityListener): () -> Unit {
        listeners += listener
        return { listeners -= listener }
    }

    override suspend fun checkNow(): ConnectivityState = checkMutex.withLock {
        val result = try {
            probe.probe()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            ConnectivityProbeResult(
                status = ConnectivityStatus.OFFLINE,
                detail = failure.message?.takeIf(String::isNotBlank) ?: "网络探测失败",
            )
        }
        val next = ConnectivityState(
            status = result.status,
            lastCheckedAt = clock.now(),
            detail = result.detail,
        )
        mutableState.value = next
        listeners.toList().forEach { listener ->
            runCatching { listener.onStateChanged(next) }
        }
        next
    }

    companion object {
        const val DEFAULT_INTERVAL_MILLIS = 30_000L
    }
}
