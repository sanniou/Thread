package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityListener
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbeResult
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultConnectivityRepositoryTest {

    @Test
    fun staysUnknownUntilTheFirstProbeCompletes() = runTest {
        val probe = FakeProbe(ConnectivityProbeResult(ConnectivityStatus.ONLINE))
        val repository = DefaultConnectivityRepository(probe, backgroundScope)

        assertEquals(ConnectivityStatus.UNKNOWN, repository.state.value.status)
        assertEquals(null, repository.state.value.lastCheckedAt)
    }

    @Test
    fun checkNowMovesThroughOnlineAndOffline() = runTest {
        val probe = FakeProbe(ConnectivityProbeResult(ConnectivityStatus.ONLINE, "en0"))
        val repository = DefaultConnectivityRepository(probe, backgroundScope)

        val online = repository.checkNow()
        assertEquals(ConnectivityStatus.ONLINE, online.status)
        assertEquals("en0", online.detail)
        assertNotNull(online.lastCheckedAt)

        probe.result = ConnectivityProbeResult(ConnectivityStatus.OFFLINE, "no interface")
        val offline = repository.checkNow()
        assertEquals(ConnectivityStatus.OFFLINE, offline.status)
        assertEquals("no interface", offline.detail)
    }

    @Test
    fun aThrowingProbeIsOfflineNeverOnline() = runTest {
        val repository = DefaultConnectivityRepository(
            probe = ConnectivityProbe { error("boom") },
            scope = backgroundScope,
        )

        val state = repository.checkNow()

        assertEquals(ConnectivityStatus.OFFLINE, state.status)
        assertTrue(state.detail.orEmpty().isNotBlank())
    }

    @Test
    fun listenersSeeEachSettledCheck() = runTest {
        val probe = FakeProbe(ConnectivityProbeResult(ConnectivityStatus.OFFLINE))
        val repository = DefaultConnectivityRepository(probe, backgroundScope)
        val seen = mutableListOf<ConnectivityState>()
        val unsubscribe = repository.addListener(ConnectivityListener { seen += it })

        repository.checkNow()
        probe.result = ConnectivityProbeResult(ConnectivityStatus.ONLINE)
        repository.checkNow()
        unsubscribe()
        probe.result = ConnectivityProbeResult(ConnectivityStatus.OFFLINE)
        repository.checkNow()

        assertEquals(
            listOf(ConnectivityStatus.OFFLINE, ConnectivityStatus.ONLINE),
            seen.map { it.status },
        )
    }

    @Test
    fun startIsIdempotentAndPollsOnTheInterval() = runTest {
        val probe = FakeProbe(ConnectivityProbeResult(ConnectivityStatus.ONLINE))
        val repository = DefaultConnectivityRepository(probe, backgroundScope, intervalMillis = 1_000L)

        repository.start()
        runCurrent()
        repository.start()
        runCurrent()
        assertEquals(1, probe.calls)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(2, probe.calls)

        repository.stop()
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(2, probe.calls)
    }

    private class FakeProbe(var result: ConnectivityProbeResult) : ConnectivityProbe {
        var calls = 0
        override suspend fun probe(): ConnectivityProbeResult {
            calls += 1
            return result
        }
    }
}
