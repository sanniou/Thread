package ai.saniou.thread.ui.shell

import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Pages that can only fail on a network read consult this instead of starting a request
 * they know cannot finish. It is provided by the workspace; a preview without a probe
 * keeps `false`, so no page invents an offline state.
 */
val LocalThreadOffline = staticCompositionLocalOf { false }

/**
 * Emits once per real OFFLINE → ONLINE transition. UNKNOWN → ONLINE is the first probe
 * succeeding, not a reconnect, and does not request a refresh; repeated ONLINE
 * observations are not transitions either.
 */
fun Flow<ConnectivityState>.reconnectSignals(): Flow<Unit> = flow {
    var previous: ConnectivityStatus? = null
    collect { state ->
        if (previous == ConnectivityStatus.OFFLINE && state.status == ConnectivityStatus.ONLINE) {
            emit(Unit)
        }
        previous = state.status
    }
}
