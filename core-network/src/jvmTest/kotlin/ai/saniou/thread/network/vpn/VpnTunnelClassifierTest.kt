package ai.saniou.thread.network.vpn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The classifier is the only place a false positive would pause acceleration for everyone,
 * so the table pins both directions: real tunnel adapters are recognised and ordinary
 * adapters (ethernet, Wi-Fi, docker bridges, down interfaces) are not.
 */
class VpnTunnelClassifierTest {

    private fun classify(
        name: String,
        displayName: String? = null,
        isUp: Boolean = true,
        isLoopback: Boolean = false,
        isPointToPoint: Boolean = false,
    ) = VpnTunnelClassifier.classify(
        NetworkInterfaceInfo(
            name = name,
            displayName = displayName,
            isUp = isUp,
            isLoopback = isLoopback,
            isPointToPoint = isPointToPoint,
        ),
    )

    @Test
    fun brandedTunnelsAreRecognisedByName() {
        assertEquals(TunnelKind.Tailscale, classify("tailscale0"))
        assertEquals(TunnelKind.ZeroTier, classify("ztabcdef12"))
        assertEquals(TunnelKind.WireGuard, classify("wg0"))
        assertEquals(TunnelKind.Utun, classify("utun3"))
        assertEquals(TunnelKind.Tun, classify("tun0"))
        assertEquals(TunnelKind.Tap, classify("tap0"))
        assertEquals(TunnelKind.Ppp, classify("ppp0"))
    }

    @Test
    fun windowsDisplayNamesAreRecognised() {
        assertEquals(
            TunnelKind.WireGuard,
            classify("Local Area Connection", "WireGuard Tunnel"),
        )
        assertEquals(
            TunnelKind.Tun,
            classify("Ethernet 2", "TAP-Windows Adapter V9"),
        )
        assertEquals(
            TunnelKind.IpSec,
            classify("Ethernet 3", "IKEv2 VPN"),
        )
        assertEquals(
            TunnelKind.Vpn,
            classify("Ethernet 4", "Clash TUN"),
        )
    }

    @Test
    fun pointToPointIsTheLastResort() {
        assertEquals(TunnelKind.PointToPoint, classify("en5", isPointToPoint = true))
    }

    @Test
    fun ordinaryAdaptersAreNotTunnels() {
        assertNull(classify("eth0"))
        assertNull(classify("en0", displayName = "Wi-Fi"))
        assertNull(classify("wlan0"))
        assertNull(classify("docker0"))
        assertNull(classify("veth1234"))
        assertNull(classify("br-9f2a1c"))
        assertNull(classify("vmnet8"))
        assertNull(classify("awdl0"))
        assertNull(classify("lo", isLoopback = true))
    }

    @Test
    fun aDownedTunnelIsNotProtectingAnything() {
        assertNull(classify("wg0", isUp = false))
        assertNull(classify("utun3", isUp = false))
    }

    @Test
    fun detectionDeduplicatesAndKeepsTheKind() {
        val adapters = VpnTunnelClassifier.detect(
            listOf(
                NetworkInterfaceInfo("eth0"),
                NetworkInterfaceInfo("tailscale0"),
                NetworkInterfaceInfo("tailscale0"),
                NetworkInterfaceInfo("wg0"),
            ),
        )

        assertEquals(listOf("tailscale0", "wg0"), adapters.map(TunnelAdapter::name))
        assertEquals(listOf(TunnelKind.Tailscale, TunnelKind.WireGuard), adapters.map(TunnelAdapter::kind))
    }
}
