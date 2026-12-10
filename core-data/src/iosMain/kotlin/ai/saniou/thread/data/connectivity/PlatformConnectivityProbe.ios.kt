package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe
import ai.saniou.thread.domain.model.connectivity.ConnectivityProbeResult
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus

/**
 * Darwin reachability is not exposed through a stable common Kotlin API in this graph.
 * Returning UNKNOWN keeps the shell honest: no banner and no "online" claim until a
 * platform probe is wired.
 */
internal actual fun createPlatformConnectivityProbe(): ConnectivityProbe = ConnectivityProbe {
    ConnectivityProbeResult(
        status = ConnectivityStatus.UNKNOWN,
        detail = "iOS 尚未接入网络探测",
    )
}
