package ai.saniou.thread.data.network

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.network.DohPolicy
import ai.saniou.thread.network.HttpProxyConfig
import ai.saniou.thread.network.HttpProxyType
import ai.saniou.thread.network.NetworkPolicy
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.doh.DohHealthStore
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohProviderCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
 * real last-used provider and latency.
 */
class SettingsNetworkPolicyStore(
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
    private val health: DohHealthStore = DohHealthStore(),
) : NetworkPolicyProvider {

    private val state = MutableStateFlow(NetworkPolicy.System)

    /** Latest applied policy; exposed for tests and diagnostics. */
    val policy: StateFlow<NetworkPolicy> = state.asStateFlow()

    private var observation = scope.launch {
        combine(
            observeString(NetworkSettingsKeys.PROVIDER),
            observeString(NetworkSettingsKeys.CUSTOM_URL),
            observeString(NetworkSettingsKeys.PROXY_TYPE),
            observeString(NetworkSettingsKeys.PROXY_HOST),
            observeInt(NetworkSettingsKeys.PROXY_PORT),
        ) { providerKey, customUrl, proxyType, proxyHost, proxyPort ->
            buildPolicy(providerKey, customUrl, proxyType, proxyHost, proxyPort)
        }
            .catch { /* A corrupt key keeps the last good policy instead of blanking transport. */ }
            .collect { state.value = it }
    }

    override fun current(): NetworkPolicy = state.value

    override fun dohHealth(): DohHealthStore = health

    /** Stops observing settings; the app graph keeps this instance for its whole lifetime. */
    fun close() {
        observation.cancel()
        scope.cancel()
    }

    private fun observeString(key: String) = settingsRepository
        .observeValue<String>(key)
        .catch { emit(null) }

    private fun observeInt(key: String) = settingsRepository
        .observeValue<Int>(key)
        .catch { emit(null) }

    companion object {

        /** Pure mapping, unit-testable without a repository or a coroutine scope. */
        fun buildPolicy(
            providerKey: String?,
            customUrl: String?,
            proxyTypeKey: String?,
            proxyHost: String?,
            proxyPort: Int?,
        ): NetworkPolicy {
            val selected = selectedProvider(providerKey, customUrl)
            return NetworkPolicy(
                doh = DohPolicy(DohProviderCatalog.engineChain(selected)),
                proxy = proxyConfig(proxyTypeKey, proxyHost, proxyPort),
            )
        }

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
        ): HttpProxyConfig? {
            val type = when (typeKey?.trim()?.lowercase()) {
                "http" -> HttpProxyType.Http
                "socks" -> HttpProxyType.Socks
                else -> return null
            }
            return HttpProxyConfig.of(type, host.orEmpty(), port ?: 0)
        }
    }
}
