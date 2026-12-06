package ai.saniou.thread.network

/**
 * A real request through a candidate forward proxy, used by Settings → 网络 → 测试代理.
 *
 * The point is that the result is evidence: the probe dials the proxy, sends an HTTP request
 * and reports the status code or the transport error. Nothing is inferred from the fact that
 * the fields are filled in, and the saved proxy is not touched by the test.
 */
data class ProxyProbeRequest(
    val proxy: HttpProxyConfig,
    /** Absolute https URL the probe fetches through [proxy]. */
    val url: String = DEFAULT_PROBE_URL,
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    companion object {
        /** A real page of the forum this app is built around; any status proves the tunnel. */
        const val DEFAULT_PROBE_URL: String = "https://linux.do/"
        const val DEFAULT_TIMEOUT_MILLIS: Long = 12_000
    }
}

/** Outcome of a real probe; [statusCode] is `null` when the tunnel failed before a response. */
data class ProxyProbeResult(
    val success: Boolean,
    val statusCode: Int?,
    val latencyMillis: Long,
    val detail: String,
)

fun interface ProxyProbe {
    suspend fun probe(request: ProxyProbeRequest): ProxyProbeResult
}

/**
 * Platform probe, or `null` when the engine cannot be told to use a proxy (iOS/browser own
 * proxying). Settings renders "当前平台无法测试代理" instead of a fake success.
 */
expect fun platformProxyProbe(): ProxyProbe?
