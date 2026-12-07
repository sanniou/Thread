package ai.saniou.thread.network.vpn

import java.net.NetworkInterface

/**
 * JVM/Android adapter enumeration.
 *
 * `NetworkInterface` is the only cross-platform source here, and it is enough: the
 * classifier only needs the interface name, the OS display name and the two booleans.
 * Every per-adapter read is guarded because `isUp`/`isPointToPoint` are declared to throw
 * `SocketException` on a vanished adapter; one bad adapter must not hide the rest.
 */
actual fun platformTunnelDetector(): TunnelDetector? = JvmTunnelDetector()

internal class JvmTunnelDetector : TunnelDetector {

    override fun detect(): List<TunnelAdapter> = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .mapNotNull(::toInfo)
            .let(VpnTunnelClassifier::detect)
    }.getOrElse { emptyList() }

    private fun toInfo(networkInterface: NetworkInterface): NetworkInterfaceInfo? =
        runCatching {
            NetworkInterfaceInfo(
                name = networkInterface.name,
                displayName = networkInterface.displayName,
                isUp = networkInterface.isUp,
                isLoopback = networkInterface.isLoopback,
                isPointToPoint = networkInterface.isPointToPoint,
            )
        }.getOrNull()
}

private fun <T> java.util.Enumeration<T>.toList(): List<T> {
    val result = ArrayList<T>()
    while (hasMoreElements()) result += nextElement()
    return result
}
