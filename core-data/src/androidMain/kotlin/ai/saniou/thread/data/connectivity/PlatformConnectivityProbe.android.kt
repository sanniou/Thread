package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbeResult
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android shares the JVM interface enumeration; no extra permission is required. */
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
