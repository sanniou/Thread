package ai.saniou.thread.network

import ai.saniou.thread.network.doh.DohHealthStore
import ai.saniou.thread.network.doh.DohHostLookup
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.edge.MeasuredEdgeSelector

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
    val timeouts: NetworkTimeouts = NetworkTimeouts.Default,
    /**
     * Per-source request-timeout overrides. A missing entry means "use [timeouts]"; the
     * engine resolves the timeout by the client's own source id, so one global value and a
     * per-source exception can coexist without rebuilding any client.
     */
    val sourceTimeouts: Map<String, NetworkTimeouts> = emptyMap(),
    val rateLimit: NetworkRateLimit = NetworkRateLimit.Default,
    val edgeSelection: EdgeSelectionPolicy = EdgeSelectionPolicy.Off,
) {
    val dohEnabled: Boolean
        get() = doh.providers.isNotEmpty()

    /** Timeouts that apply to a request made by [sourceId] (`null` for shared/probe clients). */
    fun timeoutsFor(sourceId: String?): NetworkTimeouts =
        sourceId?.let(sourceTimeouts::get) ?: timeouts

    companion object {
        val System: NetworkPolicy = NetworkPolicy()
    }
}

/**
 * Connect / request / socket budgets applied by the `HttpTimeout` plugin.
 *
 * [connectMillis] bounds the TCP+TLS handshake, [socketMillis] bounds an idle socket between
 * reads and [requestMillis] bounds the whole call. All three are long on purpose: a feed page
 * on a slow link must not be aborted, while a dead host still fails in a bounded time.
 * Values are validated here so a corrupt setting cannot produce a negative timeout (which
 * Ktor would turn into "no timeout at all").
 */
data class NetworkTimeouts(
    val connectMillis: Long = DEFAULT_CONNECT_MILLIS,
    val requestMillis: Long = DEFAULT_REQUEST_MILLIS,
    val socketMillis: Long = DEFAULT_SOCKET_MILLIS,
) {
    init {
        require(connectMillis in MIN_MILLIS..MAX_MILLIS) {
            "connectMillis must be in $MIN_MILLIS..$MAX_MILLIS, was $connectMillis"
        }
        require(requestMillis in MIN_MILLIS..MAX_MILLIS) {
            "requestMillis must be in $MIN_MILLIS..$MAX_MILLIS, was $requestMillis"
        }
        require(socketMillis in MIN_MILLIS..MAX_MILLIS) {
            "socketMillis must be in $MIN_MILLIS..$MAX_MILLIS, was $socketMillis"
        }
    }

    companion object {
        const val MIN_MILLIS: Long = 1_000
        const val MAX_MILLIS: Long = 300_000

        /** OkHttp's own defaults are 10s connect / 10s read; 15/60s keeps a slow feed readable. */
        const val DEFAULT_CONNECT_MILLIS: Long = 15_000
        const val DEFAULT_REQUEST_MILLIS: Long = 60_000
        const val DEFAULT_SOCKET_MILLIS: Long = 60_000

        val Default: NetworkTimeouts = NetworkTimeouts()

        /** `null` when [requestMillis] is outside the accepted range, so a bad setting means "default". */
        fun ofSource(requestMillis: Int?): NetworkTimeouts? {
            val value = requestMillis?.toLong() ?: return null
            if (value !in MIN_MILLIS..MAX_MILLIS) return null
            return NetworkTimeouts(
                connectMillis = DEFAULT_CONNECT_MILLIS,
                requestMillis = value,
                socketMillis = maxOf(value, DEFAULT_SOCKET_MILLIS),
            )
        }
    }
}

/**
 * Per-host admission control for outgoing requests.
 *
 * [maxConcurrentPerHost] caps in-flight requests to one host; [maxRequestsPerWindow] with
 * [windowMillis] is a rolling window (0 disables the window, which is the default because a
 * feed page legitimately fans out). Both are enforced by [RequestScheduler] inside the
 * client's plugin chain, so nothing can bypass it by constructing its own request.
 */
data class NetworkRateLimit(
    val maxConcurrentPerHost: Int = DEFAULT_CONCURRENCY,
    val maxRequestsPerWindow: Int = 0,
    val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
) {
    init {
        require(maxConcurrentPerHost in MIN_CONCURRENCY..MAX_CONCURRENCY) {
            "maxConcurrentPerHost must be in $MIN_CONCURRENCY..$MAX_CONCURRENCY, was $maxConcurrentPerHost"
        }
        require(maxRequestsPerWindow >= 0) { "maxRequestsPerWindow must not be negative" }
        require(windowMillis in MIN_WINDOW_MILLIS..MAX_WINDOW_MILLIS) {
            "windowMillis must be in $MIN_WINDOW_MILLIS..$MAX_WINDOW_MILLIS, was $windowMillis"
        }
    }

    val windowEnabled: Boolean
        get() = maxRequestsPerWindow > 0

    companion object {
        const val MIN_CONCURRENCY: Int = 1
        const val MAX_CONCURRENCY: Int = 8
        const val DEFAULT_CONCURRENCY: Int = 4
        const val DEFAULT_WINDOW_MILLIS: Long = 10_000
        const val MIN_WINDOW_MILLIS: Long = 1_000
        const val MAX_WINDOW_MILLIS: Long = 60_000

        val Default: NetworkRateLimit = NetworkRateLimit()

        /** `null` when either value is out of range; the caller then keeps [Default]. */
        fun of(concurrency: Int?, requestsPerWindow: Int?): NetworkRateLimit? {
            val concurrent = concurrency ?: return null
            val window = requestsPerWindow ?: 0
            if (concurrent !in MIN_CONCURRENCY..MAX_CONCURRENCY) return null
            if (window < 0) return null
            return NetworkRateLimit(
                maxConcurrentPerHost = concurrent,
                maxRequestsPerWindow = window,
            )
        }
    }
}

/** What to do with a redirect that leaves the original host. */
enum class CrossHostRedirect {
    /** Drop `Authorization`/`Cookie`/`Proxy-Authorization` before following. */
    StripCredentials,

    /** Do not follow at all; the 3xx response is returned to the caller. */
    Stop,
}

/**
 * Redirect policy enforced by the client plugin chain (the OkHttp engine's own redirect
 * follower is disabled, otherwise it would decide for us).
 *
 * [maxHops] bounds the chain; a request that exceeds it gets the last 3xx response instead of
 * an exception, so callers see the real server answer. Only `GET`/`HEAD` are replayed, and a
 * `307`/`308` carrying a body is not replayed at all (the body may be a one-shot stream);
 * both rules exist so a redirect can never turn a POST into a duplicate POST.
 */
data class NetworkRedirectPolicy(
    val maxHops: Int = DEFAULT_MAX_HOPS,
    val crossHost: CrossHostRedirect = CrossHostRedirect.StripCredentials,
    val allowHttpsDowngrade: Boolean = false,
) {
    init {
        require(maxHops in 0..MAX_HOPS) { "maxHops must be in 0..$MAX_HOPS, was $maxHops" }
    }

    companion object {
        const val MAX_HOPS: Int = 10
        const val DEFAULT_MAX_HOPS: Int = 5

        val Default: NetworkRedirectPolicy = NetworkRedirectPolicy()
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

/**
 * Measured ordering of a host's resolved addresses (`network.edgeSelect`).
 *
 * [enabled] is the persisted switch and is `false` by default: a disabled policy must
 * leave the resolver's list exactly as it was. [pauseOnVpn] is the independent
 * `network.vpnGuard` switch; the engine never reads it directly, it only tells the VPN
 * guard whether a tunnel should suspend [enabled].
 */
data class EdgeSelectionPolicy(
    val enabled: Boolean = false,
    val pauseOnVpn: Boolean = false,
) {
    companion object {
        val Off: EdgeSelectionPolicy = EdgeSelectionPolicy()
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
    /** Optional basic-auth user for the proxy; blank means "no credentials". */
    val username: String? = null,
    val password: String? = null,
) {
    init {
        require(host.isNotBlank()) { "Proxy host must not be blank" }
        require(host.none { it.isWhitespace() }) { "Proxy host must not contain whitespace" }
        require(!host.contains("://") && !host.contains('/')) {
            "Proxy host must be a bare hostname or IP, not a URL: $host"
        }
        require(port in 1..MAX_PORT) { "Proxy port must be in 1..$MAX_PORT, was $port" }
    }

    /** True when the proxy should answer a 407 with basic credentials. */
    val hasCredentials: Boolean
        get() = !username.isNullOrBlank()

    companion object {
        const val MAX_PORT: Int = 65_535

        /** `null` when [host]/[port] do not form a usable proxy, so a half-typed value never breaks requests. */
        fun of(
            type: HttpProxyType,
            host: String,
            port: Int,
            username: String? = null,
            password: String? = null,
        ): HttpProxyConfig? {
            val trimmed = host.trim()
            if (trimmed.isEmpty()) return null
            if (port !in 1..MAX_PORT) return null
            if (trimmed.any { it.isWhitespace() } || trimmed.contains("://") || trimmed.contains('/')) {
                return null
            }
            val user = username?.trim()?.takeIf(String::isNotEmpty)
            // A password without a user is not a credential pair; drop it instead of
            // sending a header nobody can validate.
            return HttpProxyConfig(
                type = type,
                host = trimmed,
                port = port,
                username = user,
                password = if (user == null) null else password.orEmpty(),
            )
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

    /**
     * A shared DoH lookup, so every engine created from this provider resolves through one
     * resolver and one cache. Returning `null` (the default) makes each engine build its own,
     * which is correct for tests and for graphs that never surface a cache viewer.
     */
    fun dohLookup(): DohHostLookup? = null

    /**
     * The shared measured-ordering cache, or `null` when this target cannot probe
     * (Darwin/browser). Settings renders the same instance, so the order it lists is the
     * order the engine applied.
     */
    fun edgeSelector(): MeasuredEdgeSelector? = null

    companion object {
        val System: NetworkPolicyProvider = object : NetworkPolicyProvider {
            override fun current(): NetworkPolicy = NetworkPolicy.System
        }
    }
}
