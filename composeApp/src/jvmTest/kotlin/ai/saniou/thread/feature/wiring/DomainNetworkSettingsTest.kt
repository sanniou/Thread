package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.doh.DohAnswer
import ai.saniou.thread.network.doh.DohException
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohRecordType
import ai.saniou.thread.network.doh.DohResolver
import ai.saniou.thread.feature.settings.DOH_TEST_HOSTNAME
import ai.saniou.thread.feature.settings.NetworkDohProvider
import ai.saniou.thread.feature.settings.NetworkSettingsKeys
import ai.saniou.thread.feature.settings.NetworkSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Production network adapter: `SettingsRepository` keys plus the DoH diagnostics.
 *
 * The resolver is the adapter's own seam ([DohResolver]), so these tests assert the
 * exact [DohProvider] the adapter resolves through and how it shapes a real answer —
 * without any HTTP. The resolver itself (JSON parsing, provider fallback, caching) is
 * covered by `core-network`'s `JsonDohResolverTest` against Ktor's MockEngine.
 */
class DomainNetworkSettingsTest {

    /* --------------------------------------------------------------------- */
    /* load / save                                                           */
    /* --------------------------------------------------------------------- */

    @Test
    fun loadMapsTheFourPersistedKeys() = runTest {
        val repository = FakeSettingsRepository(
            mapOf(
                NetworkSettingsKeys.PROVIDER to "dnspod",
                NetworkSettingsKeys.CUSTOM_URL to " https://doh.example/dns-query ",
                NetworkSettingsKeys.IMAGE_CDN to true,
                NetworkSettingsKeys.IMAGE_CDN_BASE to "https://cdn.example.test",
            ),
        )

        val loaded = DomainNetworkSettings(repository).load().getOrThrow()

        assertEquals(
            NetworkSettings(
                provider = NetworkDohProvider.DnsPod,
                customUrl = "https://doh.example/dns-query",
                imageCdnEnabled = true,
                imageCdnBase = "https://cdn.example.test",
            ),
            loaded,
        )
    }

    @Test
    fun loadDefaultsAnUnknownProviderToOff() = runTest {
        val repository = FakeSettingsRepository(mapOf(NetworkSettingsKeys.PROVIDER to "quad8"))
        val loaded = DomainNetworkSettings(repository).load().getOrThrow()
        assertEquals(NetworkDohProvider.Off, loaded.provider)
        assertNull(loaded.dohEndpoint)
    }

    @Test
    fun loadFallsBackPerKeyWhenOneValueIsUnreadable() = runTest {
        val repository = FakeSettingsRepository(
            mapOf(
                NetworkSettingsKeys.PROVIDER to 42, // wrong type: the String read throws
                NetworkSettingsKeys.IMAGE_CDN to true,
            ),
        )

        val loaded = DomainNetworkSettings(repository).load().getOrThrow()

        assertEquals(NetworkDohProvider.Off, loaded.provider)
        assertTrue(loaded.imageCdnEnabled, "one corrupt key must not blank the whole slice")
    }

    @Test
    fun saveWritesEveryKeyTrimmed() = runTest {
        val repository = FakeSettingsRepository()
        val written = DomainNetworkSettings(repository).save(
            NetworkSettings(
                provider = NetworkDohProvider.Custom,
                customUrl = " https://doh.example/dns-query ",
                imageCdnEnabled = true,
                imageCdnBase = " https://cdn.example.test ",
            ),
        )

        val expected: List<Pair<String, Any?>> = listOf(
            NetworkSettingsKeys.PROVIDER to "custom",
            NetworkSettingsKeys.CUSTOM_URL to "https://doh.example/dns-query",
            NetworkSettingsKeys.IMAGE_CDN to true,
            NetworkSettingsKeys.IMAGE_CDN_BASE to "https://cdn.example.test",
            NetworkSettingsKeys.PROXY_TYPE to "off",
            NetworkSettingsKeys.PROXY_HOST to "",
            NetworkSettingsKeys.PROXY_PORT to 0,
            NetworkSettingsKeys.PROXY_USERNAME to "",
            NetworkSettingsKeys.PROXY_PASSWORD to "",
            NetworkSettingsKeys.TIMEOUT_CONNECT to 15_000,
            NetworkSettingsKeys.TIMEOUT_REQUEST to 60_000,
            NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX + "nmb" to 0,
            NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX + "tieba" to 0,
            NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX + "discourse" to 0,
            NetworkSettingsKeys.RATE_CONCURRENCY to 4,
            NetworkSettingsKeys.RATE_WINDOW_REQUESTS to 0,
            NetworkSettingsKeys.EDGE_SELECT to false,
            NetworkSettingsKeys.VPN_GUARD to false,
        )
        assertNull(written.exceptionOrNull(), "save must succeed")
        assertEquals(expected, repository.writes)
    }

    @Test
    fun saveRejectsAnInvalidCustomUrlWithoutWriting() = runTest {
        val repository = FakeSettingsRepository()
        val result = DomainNetworkSettings(repository).save(
            NetworkSettings(
                provider = NetworkDohProvider.Custom,
                customUrl = "http://doh.example/dns-query",
            ),
        )

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
        assertTrue(repository.writes.isEmpty(), "validation must run before the first write")
    }

    @Test
    fun saveRejectsAnInvalidCdnBaseWithoutWriting() = runTest {
        val repository = FakeSettingsRepository()
        val result = DomainNetworkSettings(repository).save(
            NetworkSettings(imageCdnEnabled = true, imageCdnBase = "cdn.example.test"),
        )

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
        assertTrue(repository.writes.isEmpty())
    }

    @Test
    fun aRepositoryWriteFailureIsReportedAsAFailure() = runTest {
        val repository = FakeSettingsRepository(failWrites = IllegalStateException("只读数据库"))
        val result = DomainNetworkSettings(repository).save(NetworkSettings())

        assertEquals("只读数据库", result.exceptionOrNull()?.message)
    }

    /* --------------------------------------------------------------------- */
    /* Diagnostic                                                            */
    /* --------------------------------------------------------------------- */

    @Test
    fun testDohMeasuresTheChosenProviderAndKeepsOnlyAddressRecords() = runTest {
        val factory = RecordingResolverFactory(
            Result.success(
                listOf(
                    DohAnswer(name = "linux.do", type = 5, ttl = 60, data = "linux.do.cdn.cloudflare.net"),
                    DohAnswer(name = "linux.do", type = 1, ttl = 120, data = "104.21.16.1"),
                    DohAnswer(name = "linux.do", type = 1, ttl = 120, data = "172.67.160.1"),
                ),
            ),
        )
        val times = ArrayDeque(listOf(1_000L, 1_042L))
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
            clock = { times.removeFirst() },
        )

        val result = adapter.testDoh(NetworkDohProvider.Cloudflare, "").getOrThrow()

        assertEquals(DohProvider.Cloudflare, factory.providers.single())
        assertEquals(listOf(DOH_TEST_HOSTNAME to DohRecordType.A), factory.queries)
        assertEquals("Cloudflare", result.providerLabel)
        assertEquals(DOH_TEST_HOSTNAME, result.hostname)
        // The CNAME chain record is preserved by the resolver but never shown as an address.
        assertEquals(listOf("104.21.16.1", "172.67.160.1"), result.addresses)
        assertEquals(42L, result.latencyMillis)
    }

    @Test
    fun theCustomDraftIsTheEndpointThatIsQueried() = runTest {
        val factory = RecordingResolverFactory(
            Result.success(listOf(DohAnswer("linux.do", 1, 60, "1.2.3.4"))),
        )
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(
            NetworkDohProvider.Custom,
            "https://doh.example/dns-query",
        ).getOrThrow()

        val provider = factory.providers.single()
        assertEquals("https://doh.example/dns-query", provider.endpoint)
        assertEquals("自定义", result.providerLabel)
        assertEquals(listOf("1.2.3.4"), result.addresses)
    }

    @Test
    fun everyPressBuildsAFreshResolverSoNoCachedAnswerIsReplayed() = runTest {
        val factory = RecordingResolverFactory(
            Result.success(listOf(DohAnswer("linux.do", 1, 300, "1.2.3.4"))),
        )
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        adapter.testDoh(NetworkDohProvider.Google, "").getOrThrow()
        adapter.testDoh(NetworkDohProvider.Google, "").getOrThrow()

        assertEquals(2, factory.providers.size)
        assertEquals(2, factory.queries.size)
    }

    @Test
    fun testDohFailsWhenDohIsOff() = runTest {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created when DoH is off") },
        )

        val result = adapter.testDoh(NetworkDohProvider.Off, "")

        assertEquals("先选择一个 DoH 服务再测试", result.exceptionOrNull()?.message)
    }

    @Test
    fun testDohRejectsAnInvalidCustomEndpointBeforeAnyRequest() = runTest {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created for an invalid endpoint") },
        )

        val result = adapter.testDoh(NetworkDohProvider.Custom, "doh.example/dns-query")

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
    }

    @Test
    fun testDohRefusesAnEndpointThatHostsTheTestDomain() = runTest {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created for a self-hosted endpoint") },
        )

        val result = adapter.testDoh(NetworkDohProvider.Custom, "https://linux.do/dns-query")

        assertTrue(
            result.exceptionOrNull()?.message.orEmpty().contains("无法用它自己解析"),
            "got ${result.exceptionOrNull()?.message}",
        )
    }

    @Test
    fun anAnswerWithoutAddressRecordsIsAFailureNotAnEmptySuccess() = runTest {
        val factory = RecordingResolverFactory(Result.success(emptyList()))
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(NetworkDohProvider.Google, "")

        val error = result.exceptionOrNull()
        assertIs<IllegalStateException>(error)
        assertTrue(error.message.orEmpty().contains("没有返回"), "got ${error.message}")
    }

    /* --------------------------------------------------------------------- */
    /* Diagnostic end to end: production client + real JsonDohResolver        */
    /* --------------------------------------------------------------------- */

    @Test
    fun testDohParsesARealDohJsonResponseThroughTheProductionClient() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respond(
                content = ByteReadChannel(
                    """
                    {"Status":0,"Answer":[
                      {"name":"linux.do.","type":1,"TTL":120,"data":"104.21.16.1"},
                      {"name":"linux.do.","type":5,"TTL":60,"data":"linux.do.cdn.cloudflare.net"}
                    ]}
                    """.trimIndent(),
                ),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
            )
        }
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            clientFactory = { SaniouHttpClient(engine) },
        )

        try {
            val result = adapter.testDoh(NetworkDohProvider.Cloudflare, "").getOrThrow()

            // The CNAME chain record is parsed but never reported as an address.
            assertEquals(listOf("104.21.16.1"), result.addresses)
            assertEquals("Cloudflare", result.providerLabel)
            assertEquals(DOH_TEST_HOSTNAME, result.hostname)
            assertTrue(result.latencyMillis >= 0L)

            val request = requests.single()
            assertEquals("cloudflare-dns.com", request.url.host)
            assertEquals("/dns-query", request.url.encodedPath)
            assertEquals("linux.do", request.url.parameters["name"])
            assertEquals("A", request.url.parameters["type"])
            assertEquals("application/dns-json", request.headers[HttpHeaders.Accept])
        } finally {
            adapter.close()
        }
    }

    @Test
    fun aProviderHttpErrorFromTheRealClientIsSurfacedVerbatim() = runBlocking {
        val engine = MockEngine { _ ->
            respond(
                content = ByteReadChannel("upstream down"),
                status = HttpStatusCode.ServiceUnavailable,
            )
        }
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            clientFactory = { SaniouHttpClient(engine) },
        )

        try {
            val result = adapter.testDoh(NetworkDohProvider.AdGuard, "")
            assertEquals(
                "DoH provider AdGuard returned HTTP 503",
                result.exceptionOrNull()?.message,
            )
        } finally {
            adapter.close()
        }
    }

    @Test
    fun aResolverFailureIsSurfacedVerbatim() = runTest {
        val factory = RecordingResolverFactory(
            Result.failure(DohException.HttpError("AdGuard", 503)),
        )
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(NetworkDohProvider.AdGuard, "")

        assertEquals(
            "DoH provider AdGuard returned HTTP 503",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun closeIsIdempotentAndSafeBeforeAnyRequest() {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeSettingsRepository(),
            clientFactory = { error("close must not create a client") },
        )

        adapter.close()
        adapter.close()
    }

    /* --------------------------------------------------------------------- */
    /* Catalog mapping                                                       */
    /* --------------------------------------------------------------------- */

    @Test
    fun everySelectionMapsToTheRealProviderCatalog() {
        assertEquals(DohProvider.Cloudflare, NetworkDohProvider.Cloudflare.toDohProvider(""))
        assertEquals(DohProvider.Google, NetworkDohProvider.Google.toDohProvider(""))
        assertEquals(DohProvider.DnsPod, NetworkDohProvider.DnsPod.toDohProvider(""))
        assertEquals(DohProvider.AdGuard, NetworkDohProvider.AdGuard.toDohProvider(""))
        assertNull(NetworkDohProvider.Off.toDohProvider(""))

        val custom = NetworkDohProvider.Custom.toDohProvider("https://doh.example/dns-query")
        assertEquals("https://doh.example/dns-query", custom?.endpoint)
        assertEquals("doh.example", custom?.endpointHostname)
    }

    @Test
    fun aCustomEndpointWithAQueryStringIsRejectedByTheRealParser() {
        val error = runCatching {
            NetworkDohProvider.Custom.toDohProvider("https://doh.example/dns-query?name=x")
        }.exceptionOrNull()

        assertEquals("地址不能带查询参数", error?.message)
    }
}

/**
 * Minimal in-memory `SettingsRepository`; records every write in order.
 *
 * Shared across the wiring tests in this package so the network diagnostics test
 * does not need a second copy of the same fake.
 */
internal class FakeSettingsRepository(
    values: Map<String, Any?> = emptyMap(),
    private val failWrites: Throwable? = null,
) : SettingsRepository {

    private val values: MutableMap<String, Any?> = values.toMutableMap()

    val writes: MutableList<Pair<String, Any?>> = mutableListOf()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        failWrites?.let { throw it }
        writes += key to value
        values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as T?)
}

