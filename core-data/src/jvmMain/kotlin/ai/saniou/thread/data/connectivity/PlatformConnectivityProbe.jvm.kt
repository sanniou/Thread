package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbeResult
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * JVM/Android probe: a non-loopback interface that is up and carries an address.
 *
 * This answers "is there a network link", which is the one fact both platforms expose
 * without a request. It does not claim the internet is reachable; an actual request that
 * fails is still reported by its own source, and the banner says 离线 for the link only.
 */
internal actual fun createPlatformConnectivityProbe(): ConnectivityProbe = ConnectivityProbe {
    withContext(Dispatchers.IO) {
        val active = runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
                .firstOrNull { candidate ->
                    runCatching {
                        candidate.isUp &&
                            !candidate.isLoopback &&
                            candidate.inetAddresses.toList().any { address ->
                                !address.isLoopbackAddress && address.address != null
                            }
                    }.getOrDefault(false)
                }
        }.getOrNull()
        if (active != null) {
            ConnectivityProbeResult(
                status = ConnectivityStatus.ONLINE,
                detail = "网络接口 ${active.name} 已启用",
            )
        } else {
            ConnectivityProbeResult(
                status = ConnectivityStatus.OFFLINE,
                detail = "没有可用的网络接口",
            )
        }
    }
}
