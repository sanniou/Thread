package ai.saniou.thread.network.vpn

/**
 * The subset of a network adapter the classifier needs.
 *
 * A plain data class instead of `java.net.NetworkInterface` on purpose: the classifier is
 * pure and can be tested on every target with hand-written adapter lists, including the
 * Windows/macOS names the JVM cannot produce in CI.
 */
data class NetworkInterfaceInfo(
    val name: String,
    val displayName: String? = null,
    val isUp: Boolean = true,
    val isLoopback: Boolean = false,
    val isPointToPoint: Boolean = false,
)

/** The tunnel families the classifier recognises; the label is what Settings shows. */
enum class TunnelKind(val label: String) {
    WireGuard("WireGuard"),
    Tailscale("Tailscale"),
    ZeroTier("ZeroTier"),
    IpSec("IPSec/IKEv2"),
    Ppp("PPP"),
    Utun("utun"),
    Tun("tun"),
    Tap("tap"),
    Vpn("VPN"),
    PointToPoint("点对点"),
}

/** One adapter classified as a tunnel. */
data class TunnelAdapter(
    val name: String,
    val displayName: String?,
    val kind: TunnelKind,
)

/** Enumerates the host's adapters. Returns an empty list on failure, never throws. */
fun interface TunnelDetector {
    fun detect(): List<TunnelAdapter>
}

/**
 * Name/display-name heuristics for VPN and TUN adapters, plus `isPointToPoint`.
 *
 * The reference's Windows detector is a substring list (`vpn`, `tun`, `tap`, `wintun`,
 * `wireguard`, `openvpn`, `clash`, `sing-box`, `tailscale`, `zerotier`, `nordlynx`,
 * `mullvad`, `outline`, `hysteria`, `sstp`, `l2tp`, `pptp`, `ikev2`, `warp`) over
 * `NetworkInterface.list()` (`CFluxDo/lib/services/network/windows_vpn_adapter_detector.dart`).
 * This classifier keeps that list but is stricter where a substring would misfire:
 *
 * - bridges, veth pairs, docker/vmnet/vbox adapters and Apple's `awdl`/`llw`/`anpi` are
 *   skipped before any marker is considered, so a container network is not a VPN;
 * - `wg`/`zt` are matched as whole interface names, not as substrings of unrelated ones;
 * - an adapter must be up and not loopback; a downed tunnel is not protecting anything.
 */
object VpnTunnelClassifier {

    private val ignoredPrefixes = listOf(
        "docker", "veth", "br-", "virbr", "vmnet", "vboxnet", "bridge",
        "awdl", "llw", "anpi", "gif", "stf",
    )

    private val genericMarkers = listOf(
        "vpn", "clash", "sing-box", "singbox", "v2ray", "xray",
        "hysteria", "outline", "warp", "nordlynx", "mullvad", "proton",
    )

    private val wireGuardName = Regex("""^wg\d+$""")
    private val zeroTierName = Regex("""^zt[a-z0-9]{4,}$""")

    /** `null` when the adapter is not a tunnel. */
    fun classify(info: NetworkInterfaceInfo): TunnelKind? {
        if (!info.isUp || info.isLoopback) return null
        val name = info.name.trim().lowercase()
        if (name.isEmpty()) return null
        if (ignoredPrefixes.any { name.startsWith(it) }) return null

        val display = info.displayName?.trim()?.lowercase().orEmpty()
        val haystack = "$name $display"
        return when {
            "tailscale" in haystack -> TunnelKind.Tailscale
            "zerotier" in haystack || zeroTierName.matches(name) -> TunnelKind.ZeroTier
            "wireguard" in haystack || "wintun" in haystack ||
                wireGuardName.matches(name) -> TunnelKind.WireGuard
            "ipsec" in haystack || "ikev" in haystack -> TunnelKind.IpSec
            name.startsWith("utun") -> TunnelKind.Utun
            "openvpn" in haystack || "tap-windows" in haystack || name.startsWith("tun") ->
                TunnelKind.Tun
            name.startsWith("tap") -> TunnelKind.Tap
            name.startsWith("ppp") || "pptp" in haystack || "l2tp" in haystack ||
                "sstp" in haystack -> TunnelKind.Ppp
            genericMarkers.any { it in haystack } -> TunnelKind.Vpn
            info.isPointToPoint -> TunnelKind.PointToPoint
            else -> null
        }
    }

    /** Every adapter the classifier recognises, de-duplicated by interface name. */
    fun detect(interfaces: List<NetworkInterfaceInfo>): List<TunnelAdapter> =
        interfaces.mapNotNull { info ->
            classify(info)?.let { kind ->
                TunnelAdapter(name = info.name, displayName = info.displayName, kind = kind)
            }
        }.distinctBy(TunnelAdapter::name)
}

/** The platform's adapter enumeration, or `null` when this target cannot inspect adapters. */
expect fun platformTunnelDetector(): TunnelDetector?
