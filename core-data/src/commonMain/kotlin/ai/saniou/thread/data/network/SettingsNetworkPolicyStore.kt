package ai.saniou.thread.data.network

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.network.DohPolicy
import ai.saniou.thread.network.HttpProxyConfig
import ai.saniou.thread.network.HttpProxyType
import ai.saniou.thread.network.NetworkPolicy
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.NetworkRateLimit
import ai.saniou.thread.network.NetworkTimeouts
import ai.saniou.thread.network.doh.DohCacheAdmin
import ai.saniou.thread.network.doh.DohCacheEntry
import ai.saniou.thread.network.doh.DohHealthStore
import ai.saniou.thread.network.doh.DohHostLookup
import ai.saniou.thread.network.doh.DohHostResolver
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohProviderCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Production [NetworkPolicyProvider]: mirrors the persisted Network settings into the
 * transport policy the HTTP engine reads on every request.
 *
 * It observes the same `SettingsRepository` keys the Settings page writes, so:
 * - the app starts on [NetworkPolicy.System] and switches to the saved DoH chain / proxy as
 *   soon as the first emission arrives (no restart, no extra bootstrap step);
 * - saving a setting in the page applies to the next connection, because the engine reads
 *   `current()` per lookup instead of capturing it at client construction.
 *
 * Invalid persisted values never become a policy: a malformed custom URL or a proxy with a
 * missing host/port simply yields "off", which is the platform default rather than a crash.
 *
 * [health] is shared with the engine's resolver so the Settings diagnostics can show the
 * real last-used provider and latency. [dohLookup] is a single shared resolver, so every
 * client feeds one cache and the cache viewer shows what is really answering lookups.
 */
class SettingsNetworkPolicyStore(
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
    private val health: DohHealthStore = DohHealthStore(),
) : NetworkPolicyProvider, DohCacheAdmin {

    private val state = MutableStateFlow(NetworkPolicy.System)

    /** Latest applied policy; exposed for tests and diagnostics. */
    val policy: StateFlow<NetworkPolicy> = state.asStateFlow()

    private val resolver = DohHostResolver(
        policy = this,
        clientFactory = {
            // Probe client with system DNS only: a DoH endpoint cannot resolve itself.
            ai.saniou.thread.network.SaniouHttpClient()
        },
    )

    private var observation = scope.launch {
        combine(
            combine(
                observeString(NetworkSettingsKeys.PROVIDER),
                observeString(NetworkSettingsKeys.CUSTOM_URL),
                observeString(NetworkSettingsKeys.PROXY_TYPE),
                observeString(NetworkSettingsKeys.PROXY_HOST),
                observeInt(NetworkSettingsKeys.PROXY_PORT),
            ) { provider, customUrl, proxyType, proxyHost, proxyPort ->
                RawPolicy(provider, customUrl, proxyType, proxyHost, proxyPort)
            },
            combine(
                observeString(NetworkSettingsKeys.PROXY_USERNAME),
                observeString(NetworkSettingsKeys.PROXY_PASSWORD),
                observeInt(NetworkSettingsKeys.TIMEOUT_CONNECT),
                observeInt(NetworkSettingsKeys.TIMEOUT_REQUEST),
            ) { user, password, connect, request ->
                RawTimeouts(user, password, connect, request)
            },
            combine(
                observeInt(NetworkSettingsKeys.RATE_CONCURRENCY),
                observeInt(NetworkSettingsKeys.RATE_WINDOW_REQUESTS),
            ) { concurrency, window -> RawRateLimit(concurrency, window) },
            observeSourceTimeouts(),
        ) { raw, extra, rate, sourceTimeouts ->
            raw.copy(
                proxyUsername = extra.proxyUsername,
                proxyPassword = extra.proxyPassword,
                timeoutConnect = extra.timeoutConnect,
                timeoutRequest = extra.timeoutRequest,
                rateConcurrency = rate.concurrency,
                rateWindow = rate.window,
                sourceTimeouts = sourceTimeouts,
            )
        }
            .map(::buildPolicy)
            .catch { /* A corrupt key keeps the last good policy instead of blanking transport. */ }
            .collect { state.value = it }
    }

    override fun current(): NetworkPolicy = state.value

    override fun dohHealth(): DohHealthStore = health

    override fun dohLookup(): DohHostLookup = resolver

    override suspend fun entries(): List<DohCacheEntry> = resolver.cacheEntries()

    override suspend fun clear() = resolver.clearCache()

    /** Stops observing settings; the app graph keeps this instance for its whole lifetime. */
    fun close() {
        observation.cancel()
        scope.cancel()
        resolver.close()
    }

    private fun observeString(key: String): Flow<String?> = settingsRepository
        .observeValue<String>(key)
        .catch { emit(null) }

    private fun observeInt(key: String): Flow<Int?> = settingsRepository
        .observeValue<Int>(key)
        .catch { emit(null) }

    private fun observeSourceTimeouts(): Flow<Map<String, Int>> {
        val flows = SOURCE_TIMEOUT_SOURCES.map { id ->
            observeInt("${NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX}$id")
                .map { value -> id to value }
        }
        return combine(flows) { values ->
            values.mapNotNull { (id, value) -> value?.let { id to it } }.toMap()
        }
    }

    internal data class RawPolicy(
        val providerKey: String?,
        val customUrl: String?,
        val proxyType: String?,
        val proxyHost: String?,
        val proxyPort: Int?,
        val proxyUsername: String? = null,
        val proxyPassword: String? = null,
        val timeoutConnect: Int? = null,
        val timeoutRequest: Int? = null,
        val rateConcurrency: Int? = null,
        val rateWindow: Int? = null,
        val sourceTimeouts: Map<String, Int> = emptyMap(),
    )

    private data class RawTimeouts(
        val proxyUsername: String?,
        val proxyPassword: String?,
        val timeoutConnect: Int?,
        val timeoutRequest: Int?,
    )

    private data class RawRateLimit(val concurrency: Int?, val window: Int?)

    companion object {

        /** Built-in sources whose request timeout can be overridden independently. */
        val SOURCE_TIMEOUT_SOURCES: List<String> = listOf("nmb", "tieba", "discourse")

        internal fun buildPolicy(raw: RawPolicy): NetworkPolicy = NetworkPolicy(
            doh = DohPolicy(DohProviderCatalog.engineChain(selectedProvider(raw.providerKey, raw.customUrl))),
            proxy = proxyConfig(
                raw.proxyType,
                raw.proxyHost,
                raw.proxyPort,
                raw.proxyUsername,
                raw.proxyPassword,
            ),
            timeouts = timeouts(raw.timeoutConnect, raw.timeoutRequest),
            sourceTimeouts = raw.sourceTimeouts.mapNotNull { (id, requestMillis) ->
                NetworkTimeouts.ofSource(requestMillis)?.let { id to it }
            }.toMap(),
            rateLimit = rateLimit(raw.rateConcurrency, raw.rateWindow),
        )

        /** Pure mapping, unit-testable without a repository or a coroutine scope. */
        fun buildPolicy(
            providerKey: String?,
            customUrl: String?,
            proxyTypeKey: String?,
            proxyHost: String?,
            proxyPort: Int?,
        ): NetworkPolicy = buildPolicy(
            RawPolicy(providerKey, customUrl, proxyTypeKey, proxyHost, proxyPort),
        )

        private fun selectedProvider(providerKey: String?, customUrl: String?): DohProvider? {
            val key = providerKey?.trim()?.lowercase()
            if (key == DohProviderCatalog.CUSTOM_KEY) {
                val endpoint = customUrl?.trim().orEmpty()
                if (endpoint.isEmpty()) return null
                return runCatching { DohProvider(name = "自定义", endpoint = endpoint) }.getOrNull()
            }
            return DohProviderCatalog.byStorageKey(key)
        }

        private fun proxyConfig(
            typeKey: String?,
            host: String?,
            port: Int?,
            username: String?,
            password: String?,
        ): HttpProxyConfig? {
            val type = when (typeKey?.trim()?.lowercase()) {
                "http" -> HttpProxyType.Http
                "socks" -> HttpProxyType.Socks
                else -> return null
            }
            return HttpProxyConfig.of(type, host.orEmpty(), port ?: 0, username, password)
        }

        private fun timeouts(connectMillis: Int?, requestMillis: Int?): NetworkTimeouts {
            val connect = connectMillis?.toLong()?.takeIf {
                it in NetworkTimeouts.MIN_MILLIS..NetworkTimeouts.MAX_MILLIS
            } ?: NetworkTimeouts.DEFAULT_CONNECT_MILLIS
            val request = requestMillis?.toLong()?.takeIf {
                it in NetworkTimeouts.MIN_MILLIS..NetworkTimeouts.MAX_MILLIS
            } ?: NetworkTimeouts.DEFAULT_REQUEST_MILLIS
            return NetworkTimeouts(
                connectMillis = connect,
                requestMillis = request,
                socketMillis = maxOf(request, NetworkTimeouts.DEFAULT_SOCKET_MILLIS),
            )
        }

        private fun rateLimit(concurrency: Int?, window: Int?): NetworkRateLimit =
            NetworkRateLimit.of(concurrency ?: NetworkRateLimit.DEFAULT_CONCURRENCY, window)
                ?: NetworkRateLimit.Default
    }
}
