package ai.saniou.thread.ui.shell

import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ReconnectRefreshTest {

    @Test
    fun onlyARealOfflineToOnlineTransitionRequestsARefresh() = runTest {
        val states = MutableStateFlow(ConnectivityState(status = ConnectivityStatus.UNKNOWN))
        val events = mutableListOf<Unit>()
        val job = launch { states.reconnectSignals().collect { events += it } }
        runCurrent()

        // The first probe succeeding is not a reconnect.
        states.value = ConnectivityState(status = ConnectivityStatus.ONLINE)
        runCurrent()
        assertEquals(0, events.size)

        // Repeated ONLINE observations are not transitions.
        states.value = ConnectivityState(status = ConnectivityStatus.ONLINE)
        runCurrent()
        assertEquals(0, events.size)

        states.value = ConnectivityState(status = ConnectivityStatus.OFFLINE)
        runCurrent()
        assertEquals(0, events.size)

        states.value = ConnectivityState(status = ConnectivityStatus.ONLINE)
        runCurrent()
        assertEquals(1, events.size)

        // A second full cycle emits again; a probe that cannot decide does not.
        states.value = ConnectivityState(status = ConnectivityStatus.UNKNOWN)
        runCurrent()
        states.value = ConnectivityState(status = ConnectivityStatus.ONLINE)
        runCurrent()
        assertEquals(1, events.size)

        job.cancel()
    }
}
