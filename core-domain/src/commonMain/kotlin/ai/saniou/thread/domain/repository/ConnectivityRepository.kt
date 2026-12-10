package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.connectivity.ConnectivityListener
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's one connectivity source.
 *
 * Lifecycle is idempotent: [start] launches the periodic probe once and [stop] cancels it.
 * [checkNow] is the banner's 重试 action and also the first probe: before it completes the
 * state stays [ai.saniou.thread.domain.model.connectivity.ConnectivityStatus.UNKNOWN].
 *
 * [addListener] returns the unsubscribe action. The StateFlow remains the primary surface;
 * listeners exist for non-Compose hosts that only need edge notifications.
 */
interface ConnectivityRepository {
    val state: StateFlow<ConnectivityState>

    fun start()
    fun stop()

    fun addListener(listener: ConnectivityListener): () -> Unit

    suspend fun checkNow(): ConnectivityState
}
