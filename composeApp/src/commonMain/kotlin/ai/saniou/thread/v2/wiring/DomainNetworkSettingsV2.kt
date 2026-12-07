package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.doh.DohHealthSnapshot
import ai.saniou.thread.network.doh.DohHealthStore
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohRecordType
import ai.saniou.thread.network.doh.DohResolver
import ai.saniou.thread.network.doh.JsonDohResolver
import ai.saniou.thread.network.doh.addressData
import ai.saniou.thread.v2.settings.DOH_TEST_HOSTNAME
import ai.saniou.thread.v2.settings.DohTestResult
import ai.saniou.thread.v2.settings.SOURCE_TIMEOUT_IDS_V2
import ai.saniou.thread.v2.settings.NetworkDohProviderV2
import ai.saniou.thread.v2.settings.NetworkProxyTypeV2
import ai.saniou.thread.v2.settings.NetworkSettingsKeysV2
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import ai.saniou.thread.v2.settings.NetworkValidationV2
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Clock

/**
 * Production network slice of Settings: `SettingsRepository` keys plus a real DoH
 * resolver over [SaniouHttpClient].
 *
 * Scope: the test really performs an RFC 8484 query, so a "success" row is evidence
 * the endpoint answered. The same persisted keys are read by
 * `SettingsNetworkPolicyStore`, which is the resolver/proxy collaborator of every
 * production HTTP client, so a saved provider also changes engine name resolution.
 * [observeDohHealth] exposes that store's real attempt log for the diagnostics line.
 *
 * Client lifecycle: the Ktor client is created by the default [resolverFactory] on the
 * first test and closed by [close], which
 * [ai.saniou.thread.v2.settings.SettingsStoreV2.stop] calls. A page that never runs a
 * test never opens a socket.
 *
 * Each test builds a fresh [JsonDohResolver] (one provider, empty cache) so pressing
 * "\u6d4b\u8bd5\u89e3\u6790" always measures a real round trip instead of replaying a cached answer.
 *
 * @param clientFactory owns the Ktor client; overridable for tests.
 * @param resolverFactory the DoH seam. The default builds a real [JsonDohResolver] over
 *   the shared client; tests inject a fake [DohResolver] and assert which [DohProvider]
 *   the adapter asked for, without any HTTP. It is a factory (not a resolver instance)
 *   so no client/cache is created until a test actually runs.
 * @param clock wall clock used only for the latency number.
 */
class DomainNetworkSettingsV2(
    private val settingsRepository: SettingsRepository,
    private val clientFactory: () -> HttpClient = { SaniouHttpClient() },
    private val resolverFactory: ((DohProvider) -> DohResolver)? = null,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val testHostname: String = DOH_TEST_HOSTNAME,
    private val engineHealth: DohHealthStore? = null,
    /** Overridable for tests: the real one dials the candidate proxy from a fresh engine. */
    private val proxyProbe: ai.saniou.thread.network.ProxyProbe? =
        ai.saniou.thread.network.platformProxyProbe(),
) {
    private val lazyClient = lazy(clientFactory)

    /** Engine resolution attempts from the shared policy store; empty when not wired. */
    fun observeDohHealth(): Flow<DohHealthSnapshot> = engineHealth?.snapshot ?: emptyFlow()

    /**
     * Reads the persisted keys one by one. A single unreadable/corrupt key falls back to
     * its default instead of blanking the whole section; only a repository failure
     * (thrown before any value is read) becomes [Result.failure].
     */
    suspend fun load(): Result<NetworkSettingsV2> = runCatching {
        NetworkSettingsV2(
            provider = NetworkDohProviderV2.fromStorageKey(readString(NetworkSettingsKeysV2.PROVIDER)),
            customUrl = readString(NetworkSettingsKeysV2.CUSTOM_URL)?.trim().orEmpty(),
            imageCdnEnabled = readBoolean(NetworkSettingsKeysV2.IMAGE_CDN) ?: false,
            imageCdnBase = readString(NetworkSettingsKeysV2.IMAGE_CDN_BASE)?.trim().orEmpty(),
            proxyType = NetworkProxyTypeV2.fromStorageKey(readString(NetworkSettingsKeysV2.PROXY_TYPE)),
            proxyHost = readString(NetworkSettingsKeysV2.PROXY_HOST)?.trim().orEmpty(),
            proxyPort = readInt(NetworkSettingsKeysV2.PROXY_PORT) ?: 0,
            proxyUsername = readString(NetworkSettingsKeysV2.PROXY_USERNAME)?.trim().orEmpty(),
            proxyPassword = readString(NetworkSettingsKeysV2.PROXY_PASSWORD).orEmpty(),
            timeoutConnectMillis = readInt(NetworkSettingsKeysV2.TIMEOUT_CONNECT)?.toLong()
                ?: NetworkSettingsV2().timeoutConnectMillis,
            timeoutRequestMillis = readInt(NetworkSettingsKeysV2.TIMEOUT_REQUEST)?.toLong()
                ?: NetworkSettingsV2().timeoutRequestMillis,
            sourceTimeoutMillis = SOURCE_TIMEOUT_IDS_V2.mapNotNull { (id, _) ->
                readInt(NetworkSettingsKeysV2.SOURCE_TIMEOUT_PREFIX + id)?.let { id to it.toLong() }
            }.toMap(),
            rateConcurrency = readInt(NetworkSettingsKeysV2.RATE_CONCURRENCY)
                ?: NetworkSettingsV2().rateConcurrency,
            rateWindowRequests = readInt(NetworkSettingsKeysV2.RATE_WINDOW_REQUESTS)
                ?: NetworkSettingsV2().rateWindowRequests,
            edgeSelectionEnabled = readBoolean(NetworkSettingsKeysV2.EDGE_SELECT) ?: false,
            vpnGuardEnabled = readBoolean(NetworkSettingsKeysV2.VPN_GUARD) ?: false,
        )
    }

    /**
     * Validates first, then writes the keys in order. There is no cross-key
     * transaction: a failure halfway leaves the earlier keys written, and the page
     * rolls its optimistic state back to the last confirmed snapshot.
     */
    suspend fun save(settings: NetworkSettingsV2): Result<Unit> = runCatching {
        settings.customUrlError?.let { throw IllegalArgumentException(it) }
        settings.cdnBaseError?.let { throw IllegalArgumentException(it) }
        settings.proxyError?.let { throw IllegalArgumentException(it) }
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROVIDER, settings.provider.storageKey)
        settingsRepository.saveValue(NetworkSettingsKeysV2.CUSTOM_URL, settings.customUrl.trim())
        settingsRepository.saveValue(NetworkSettingsKeysV2.IMAGE_CDN, settings.imageCdnEnabled)
        settingsRepository.saveValue(NetworkSettingsKeysV2.IMAGE_CDN_BASE, settings.imageCdnBase.trim())
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROXY_TYPE, settings.proxyType.storageKey)
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROXY_HOST, settings.proxyHost.trim())
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROXY_PORT, settings.proxyPort)
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROXY_USERNAME, settings.proxyUsername.trim())
        settingsRepository.saveValue(NetworkSettingsKeysV2.PROXY_PASSWORD, settings.proxyPassword)
        settingsRepository.saveValue(
            NetworkSettingsKeysV2.TIMEOUT_CONNECT,
            settings.timeoutConnectMillis.toInt(),
        )
        settingsRepository.saveValue(
            NetworkSettingsKeysV2.TIMEOUT_REQUEST,
            settings.timeoutRequestMillis.toInt(),
        )
        // Every known source gets a key, including 0 = "follow the global value", so
        // clearing an override is a write, not a delete that the observer might miss.
        SOURCE_TIMEOUT_IDS_V2.forEach { (id, _) ->
            settingsRepository.saveValue(
                NetworkSettingsKeysV2.SOURCE_TIMEOUT_PREFIX + id,
                (settings.sourceTimeoutMillis[id] ?: 0L).toInt(),
            )
        }
        settingsRepository.saveValue(NetworkSettingsKeysV2.RATE_CONCURRENCY, settings.rateConcurrency)
        settingsRepository.saveValue(
            NetworkSettingsKeysV2.RATE_WINDOW_REQUESTS,
            settings.rateWindowRequests,
        )
        settingsRepository.saveValue(
            NetworkSettingsKeysV2.EDGE_SELECT,
            settings.edgeSelectionEnabled,
        )
        settingsRepository.saveValue(
            NetworkSettingsKeysV2.VPN_GUARD,
            settings.vpnGuardEnabled,
        )
    }

    /**
     * Real request through a candidate proxy.
     *
     * The platform probe is a dedicated OkHttp engine built from [proxy] (never the saved
     * policy), so pressing 测试代理 verifies exactly what is on screen. A target without a
     * probe (iOS/browser) reports that instead of a fake success.
     */
    suspend fun testProxy(
        proxy: ai.saniou.thread.network.HttpProxyConfig,
    ): Result<ai.saniou.thread.network.ProxyProbeResult> = runCatching {
        val probe = proxyProbe
            ?: throw IllegalStateException("当前平台无法通过候选代理发请求")
        probe.probe(ai.saniou.thread.network.ProxyProbeRequest(proxy))
    }

    suspend fun testDoh(
        provider: NetworkDohProviderV2,
        customUrl: String,
    ): Result<DohTestResult> = runCatching {
        val doh = provider.toDohProvider(customUrl)
            ?: throw IllegalStateException("先选择一个 DoH 服务再测试")
        if (doh.endpointHostname == testHostname) {
            // JsonDohResolver would skip this provider to avoid resolving itself.
            throw IllegalStateException("$testHostname 由该端点托管，无法用它自己解析")
        }
        val resolver = resolverFor(doh)
        val startedAt = clock()
        val answers = resolver.resolve(testHostname, DohRecordType.A).getOrElse { throw it }
        val elapsed = (clock() - startedAt).coerceAtLeast(0L)
        val addresses = answers.addressData()
        if (addresses.isEmpty()) {
            throw IllegalStateException("${doh.name} 没有返回 $testHostname 的 A 记录")
        }
        DohTestResult(
            providerLabel = doh.name,
            hostname = testHostname,
            addresses = addresses,
            latencyMillis = elapsed,
        )
    }

    /**
     * The default is the real resolver over the shared client; tests inject a fake so
     * they can assert which provider was used without any HTTP.
     */
    private fun resolverFor(provider: DohProvider): DohResolver =
        resolverFactory?.invoke(provider)
            ?: JsonDohResolver(httpClient = lazyClient.value, providers = listOf(provider))

    /** Idempotent; closes the lazily created client only if a test actually opened one. */
    fun close() {
        if (lazyClient.isInitialized()) runCatching { lazyClient.value.close() }
    }

    private suspend fun readString(key: String): String? =
        runCatching { settingsRepository.getValue<String>(key) }.getOrNull()

    private suspend fun readBoolean(key: String): Boolean? =
        runCatching { settingsRepository.getValue<Boolean>(key) }.getOrNull()

    private suspend fun readInt(key: String): Int? =
        runCatching { settingsRepository.getValue<Int>(key) }.getOrNull()
}

/**
 * Maps the Settings selection onto the real provider catalog.
 *
 * `null` means "DoH is off". A custom URL is validated twice: the Chinese message
 * from [NetworkValidationV2] is what the user sees, and `DohProvider`'s own
 * constructor is the authoritative parser (https, host, no query string).
 */
internal fun NetworkDohProviderV2.toDohProvider(customUrl: String): DohProvider? = when (this) {
    NetworkDohProviderV2.Off -> null
    NetworkDohProviderV2.Cloudflare -> DohProvider.Cloudflare
    NetworkDohProviderV2.Google -> DohProvider.Google
    NetworkDohProviderV2.DnsPod -> DohProvider.DnsPod
    NetworkDohProviderV2.DnsPub -> DohProvider.DnsPub
    NetworkDohProviderV2.AliDns -> DohProvider.AliDns
    NetworkDohProviderV2.Quad9 -> DohProvider.Quad9
    NetworkDohProviderV2.CanadianShield -> DohProvider.CanadianShield
    NetworkDohProviderV2.AdGuard -> DohProvider.AdGuard
    NetworkDohProviderV2.Custom -> {
        val endpoint = customUrl.trim()
        NetworkValidationV2.validateDohEndpoint(endpoint)?.let {
            throw IllegalArgumentException(it)
        }
        runCatching { DohProvider(name = "自定义", endpoint = endpoint) }
            .getOrElse { error ->
                throw IllegalArgumentException("自定义 DoH 地址不可用：${error.message}", error)
            }
    }
}
