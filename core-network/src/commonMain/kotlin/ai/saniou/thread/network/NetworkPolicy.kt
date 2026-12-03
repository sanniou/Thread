package ai.saniou.thread.network

import ai.saniou.thread.network.doh.DohHealthStore
import ai.saniou.thread.network.doh.DohProvider

/**
 * Transport policy the HTTP engine reads for every request.
 *
 * This type is deliberately a plain snapshot: the engine asks a [NetworkPolicyProvider]
 * for the *current* value each time it resolves a host or selects a proxy, so saving a
 * setting applies to the next request without rebuilding clients or restarting the app.
 * `System` is the default and means "exactly what the platform engine does today".
 */
data class NetworkPolicy(
    val doh: DohPolicy = DohPolicy.Off,
    val proxy: HttpProxyConfig? = null,
) {
    val dohEnabled: Boolean
        get() = doh.providers.isNotEmpty()

    companion object {
        val System: NetworkPolicy = NetworkPolicy()
    }
}

/**
 * Ordered DoH provider chain. The first entry is the one the user selected; the rest are
 * the built-in fallbacks [JsonDohResolver][ai.saniou.thread.network.doh.JsonDohResolver]
 * walks when an earlier provider fails. An empty list means DoH is off.
 */
data class DohPolicy(val providers: List<DohProvider>) {
    init {
        require(providers.distinctBy { it.endpoint }.size == providers.size) {
            "DoH chain must not repeat an endpoint"
        }
    }

    companion object {
        val Off: DohPolicy = DohPolicy(emptyList())
    }
}

enum class HttpProxyType {
    Http,
    Socks,
}

/**
 * A forward proxy for every request made by the engine.
 *
 * Only host/port/type are modelled: OkHttp supports HTTP and SOCKS proxies natively,
 * while the Darwin and JS engines hand proxying to the platform and cannot be
 * configured from Ktor (documented in the Network settings section).
 */
data class HttpProxyConfig(
    val type: HttpProxyType,
    val host: String,
    val port: Int,
) {
    init {
        require(host.isNotBlank()) { "Proxy host must not be blank" }
        require(host.none { it.isWhitespace() }) { "Proxy host must not contain whitespace" }
        require(!host.contains("://") && !host.contains('/')) {
            "Proxy host must be a bare hostname or IP, not a URL: $host"
        }
        require(port in 1..MAX_PORT) { "Proxy port must be in 1..$MAX_PORT, was $port" }
    }

    companion object {
        const val MAX_PORT: Int = 65_535

        /** `null` when [host]/[port] do not form a usable proxy, so a half-typed value never breaks requests. */
        fun of(type: HttpProxyType, host: String, port: Int): HttpProxyConfig? {
            val trimmed = host.trim()
            if (trimmed.isEmpty()) return null
            if (port !in 1..MAX_PORT) return null
            if (trimmed.any { it.isWhitespace() } || trimmed.contains("://") || trimmed.contains('/')) {
                return null
            }
            return HttpProxyConfig(type = type, host = trimmed, port = port)
        }
    }
}

/**
 * The single seam the HTTP engine depends on. Production binds
 * `ai.saniou.thread.data.network.SettingsNetworkPolicyStore`, which mirrors the persisted
 * settings; tests pass a fixed implementation.
 *
 * [dohHealth] is a collaborator, not configuration: the engine's resolver records every
 * provider attempt there so Settings can show the real last-used provider and latency.
 */
interface NetworkPolicyProvider {
    fun current(): NetworkPolicy

    fun dohHealth(): DohHealthStore = DohHealthStore.NoOp

    companion object {
        val System: NetworkPolicyProvider = object : NetworkPolicyProvider {
            override fun current(): NetworkPolicy = NetworkPolicy.System
        }
    }
}
