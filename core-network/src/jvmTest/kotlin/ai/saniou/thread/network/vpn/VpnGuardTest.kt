package ai.saniou.thread.network.vpn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The guard decides whether measured ordering may run. Both switches must be on and a
 * tunnel must be up; anything else must leave ordering enabled or the feature would
 * silently stop working after a scan.
 */
class VpnGuardTest {

    private class FakeDetector(
        var adapters: List<TunnelAdapter> = emptyList(),
        var fail: Boolean = false,
    ) : TunnelDetector {
        var calls: Int = 0
            private set

        override fun detect(): List<TunnelAdapter> {
            calls += 1
            if (fail) error("enumeration failed")
            return adapters
        }
    }

    private val tailscale = TunnelAdapter("tailscale0", "Tailscale", TunnelKind.Tailscale)

    @Test
    fun anUnsupportedTargetReportsItself() {
        val guard = VpnGuard(detector = null)
        val snapshot = guard.refresh(guardEnabled = true, edgeSelectionEnabled = true)

        assertFalse(snapshot.supported)
        assertTrue(snapshot.tunnels.isEmpty())
        assertFalse(snapshot.edgeSelectionSuspended)
    }

    @Test
    fun suspensionNeedsBothSwitchesAndATunnel() {
        val detector = FakeDetector(listOf(tailscale))
        val guard = VpnGuard(detector = detector)

        assertTrue(guard.refresh(true, true).edgeSelectionSuspended)
        assertFalse(
            guard.refresh(guardEnabled = false, edgeSelectionEnabled = true)
                .edgeSelectionSuspended,
        )
        assertFalse(
            guard.refresh(guardEnabled = true, edgeSelectionEnabled = false)
                .edgeSelectionSuspended,
        )
        assertTrue(
            guard.refresh(guardEnabled = true, edgeSelectionEnabled = true)
                .edgeSelectionSuspended,
        )
        assertEquals("tailscale0", guard.suppressionReason())
    }

    @Test
    fun noTunnelMeansNoSuspension() {
        val guard = VpnGuard(FakeDetector(emptyList()))

        assertFalse(guard.refresh(true, true).edgeSelectionSuspended)
        assertNull(guard.suppressionReason())
    }

    @Test
    fun aFailedScanKeepsThePreviousDetection() {
        val detector = FakeDetector(listOf(tailscale))
        val guard = VpnGuard(detector)
        guard.refresh(true, true)

        detector.fail = true
        val snapshot = guard.refresh(true, true)

        assertEquals(listOf("tailscale0"), snapshot.tunnels.map(TunnelAdapter::name))
        assertTrue(snapshot.edgeSelectionSuspended, "a failing scan must fail closed")
    }

    @Test
    fun refreshIfStaleReusesAFreshScan() {
        var now = 0L
        val detector = FakeDetector(emptyList())
        val guard = VpnGuard(detector, clock = { now }, minIntervalMillis = 10_000)

        guard.refreshIfStale(true, true)
        assertEquals(1, detector.calls)

        now = 5_000
        guard.refreshIfStale(true, true)
        assertEquals(1, detector.calls, "a fresh scan is reused")

        now = 10_001
        guard.refreshIfStale(true, true)
        assertEquals(2, detector.calls, "a stale scan runs again")
    }

    @Test
    fun refreshIfStaleRunsWhenTheSwitchesChange() {
        var now = 0L
        val detector = FakeDetector(emptyList())
        val guard = VpnGuard(detector, clock = { now }, minIntervalMillis = 10_000)

        guard.refreshIfStale(guardEnabled = false, edgeSelectionEnabled = true)
        guard.refreshIfStale(guardEnabled = true, edgeSelectionEnabled = true)

        assertEquals(2, detector.calls, "turning the guard on must take effect immediately")
    }
}
