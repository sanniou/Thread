package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.network.NetworkSettingsKeys
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.network.NetworkRequestLog
import ai.saniou.thread.network.ProxyProbeRequest
import ai.saniou.thread.network.ProxyProbeResult
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The network adapters are the bridge between a Settings control and the real machinery.
 * These tests pin that bridge: the proxy test dials the candidate (not the saved value), the
 * source actions use the same `ProductActionExecutor` as Home, and the diagnostics read the
 * process-wide log.
 */
class DomainNetworkDiagnosticsExtraV2Test {

    @Test
    fun theProxyTestDialsTheCandidateProxy() = runTest {
        val seen = mutableListOf<ProxyProbeRequest>()
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepositoryV2(),
            proxyProbe = { request ->
                seen += request
                ProxyProbeResult(true, 204, 9, "代理可用：204")
            },
        )
        val proxy = ai.saniou.thread.network.HttpProxyConfig(
            type = ai.saniou.thread.network.HttpProxyType.Http,
            host = "proxy.test",
            port = 8080,
            username = "alice",
            password = "s3cret",
        )

        val result = adapter.testProxy(proxy).getOrThrow()

        assertTrue(result.success)
        assertEquals(204, result.statusCode)
        assertEquals("proxy.test", seen.single().proxy.host)
        assertEquals("alice", seen.single().proxy.username)
        adapter.close()
    }

    @Test
    fun aPlatformWithoutAProbeReportsThatInsteadOfSuccess() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepositoryV2(),
            proxyProbe = null,
        )

        val result = adapter.testProxy(
            ai.saniou.thread.network.HttpProxyConfig(
                ai.saniou.thread.network.HttpProxyType.Http,
                "proxy.test",
                8080,
            ),
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("无法通过候选代理"))
        adapter.close()
    }

    @Test
    fun refreshAndClearGoThroughTheProductActionExecutor() = runTest {
        val requests = mutableListOf<ProductActionRequest>()
        val executor = object : ProductActionExecutor {
            override val runningConflictKeys =
                kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

            override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
                requests += request
                return Result.success(ProductActionResult("ok"))
            }
        }
        val diagnostics = DomainNetworkDiagnosticsV2(
            policyStore = null,
            operationsRepository = null,
            productActionExecutor = executor,
        )

        diagnostics.refreshSource("discourse", ContentSourceKind.FORUM).getOrThrow()
        diagnostics.clearSourceDiagnostic("nmb").getOrThrow()

        assertEquals(ProductActionType.REFRESH_SOURCE, requests[0].type)
        assertEquals("discourse", requests[0].sourceId)
        assertEquals(ContentSourceKind.FORUM, requests[0].sourceKind)
        assertEquals(ProductActionType.CLEAR_SOURCE_DIAGNOSTIC, requests[1].type)
        assertEquals("nmb", requests[1].sourceId)
    }

    @Test
    fun aGraphWithoutAnExecutorFailsLoudly() = runTest {
        val diagnostics = DomainNetworkDiagnosticsV2(
            policyStore = null,
            operationsRepository = null,
            productActionExecutor = null,
        )

        val result = diagnostics.refreshSource("nmb", ContentSourceKind.FORUM)

        assertTrue(result.isFailure)
    }

    @Test
    fun theDiagnosticsReadTheSharedRequestLog() {
        val log = NetworkRequestLog()
        val diagnostics = DomainNetworkDiagnosticsV2(null, null, null, requestLog = log)

        log.record("GET", "https://linux.do/x", 200, 5)

        assertEquals(1, log.entries.value.size)
        assertIs<kotlinx.coroutines.flow.StateFlow<List<ai.saniou.thread.network.NetworkRequestLogEntry>>>(
            diagnostics.observeLog(),
        )
    }

    @Test
    fun adSpaceProviderKeysAreTheOnesTheStoreReads() {
        // A drift guard between the Settings adapter and the engine policy store.
        assertEquals("network_doh_provider", NetworkSettingsKeys.PROVIDER)
        assertEquals("network_timeout_connect_ms", NetworkSettingsKeys.TIMEOUT_CONNECT)
        assertEquals("network_timeout_request_ms", NetworkSettingsKeys.TIMEOUT_REQUEST)
        assertEquals("network_rate_limit_concurrency", NetworkSettingsKeys.RATE_CONCURRENCY)
        assertEquals("network_rate_limit_window_requests", NetworkSettingsKeys.RATE_WINDOW_REQUESTS)
        assertEquals("network_cdn_mirror_consent", NetworkSettingsKeys.CDN_MIRROR_CONSENT)
        assertEquals("network_cdn_mirror_asked", NetworkSettingsKeys.CDN_MIRROR_ASKED)
        assertEquals("network_cdn_nmb_base", NetworkSettingsKeys.CDN_NMB_BASE)
    }

    @Test
    fun theCatalogExposesTheReferencePresets() {
        assertEquals(DohProvider.Quad9, ai.saniou.thread.network.doh.DohProviderCatalog.byStorageKey("quad9"))
        assertEquals(
            DohProvider.AliDns,
            ai.saniou.thread.network.doh.DohProviderCatalog.byStorageKey("alidns"),
        )
        assertEquals(
            DohProvider.CanadianShield,
            ai.saniou.thread.network.doh.DohProviderCatalog.byStorageKey("canadianshield"),
        )
    }
}

private class FakeSettingsRepositoryV2 :
    ai.saniou.thread.domain.repository.SettingsRepository {
    private val values = mutableMapOf<String, Any?>()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) {
        values[key] = value
    }

    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? {
        @Suppress("UNCHECKED_CAST")
        return values[key] as T?
    }

    override fun <T : Any> observeValue(
        key: String,
        type: kotlin.reflect.KType,
    ): kotlinx.coroutines.flow.Flow<T?> =
        kotlinx.coroutines.flow.flowOf(
            @Suppress("UNCHECKED_CAST") (values[key] as T?),
        )
}
