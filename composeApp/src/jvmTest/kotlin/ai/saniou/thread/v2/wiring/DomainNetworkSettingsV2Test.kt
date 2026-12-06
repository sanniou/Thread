package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.doh.DohAnswer
import ai.saniou.thread.network.doh.DohException
import ai.saniou.thread.network.doh.DohProvider
import ai.saniou.thread.network.doh.DohRecordType
import ai.saniou.thread.network.doh.DohResolver
import ai.saniou.thread.v2.settings.DOH_TEST_HOSTNAME
import ai.saniou.thread.v2.settings.NetworkDohProviderV2
import ai.saniou.thread.v2.settings.NetworkSettingsKeysV2
import ai.saniou.thread.v2.settings.NetworkSettingsV2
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
class DomainNetworkSettingsV2Test {

    /* --------------------------------------------------------------------- */
    /* load / save                                                           */
    /* --------------------------------------------------------------------- */

    @Test
    fun loadMapsTheFourPersistedKeys() = runTest {
        val repository = FakeSettingsRepository(
            mapOf(
                NetworkSettingsKeysV2.PROVIDER to "dnspod",
                NetworkSettingsKeysV2.CUSTOM_URL to " https://doh.example/dns-query ",
                NetworkSettingsKeysV2.IMAGE_CDN to true,
                NetworkSettingsKeysV2.IMAGE_CDN_BASE to "https://cdn.example.test",
            ),
        )

        val loaded = DomainNetworkSettingsV2(repository).load().getOrThrow()

        assertEquals(
            NetworkSettingsV2(
                provider = NetworkDohProviderV2.DnsPod,
                customUrl = "https://doh.example/dns-query",
                imageCdnEnabled = true,
                imageCdnBase = "https://cdn.example.test",
            ),
            loaded,
        )
    }

    @Test
    fun loadDefaultsAnUnknownProviderToOff() = runTest {
        val repository = FakeSettingsRepository(mapOf(NetworkSettingsKeysV2.PROVIDER to "quad8"))
        val loaded = DomainNetworkSettingsV2(repository).load().getOrThrow()
        assertEquals(NetworkDohProviderV2.Off, loaded.provider)
        assertNull(loaded.dohEndpoint)
    }

    @Test
    fun loadFallsBackPerKeyWhenOneValueIsUnreadable() = runTest {
        val repository = FakeSettingsRepository(
            mapOf(
                NetworkSettingsKeysV2.PROVIDER to 42, // wrong type: the String read throws
                NetworkSettingsKeysV2.IMAGE_CDN to true,
            ),
        )

        val loaded = DomainNetworkSettingsV2(repository).load().getOrThrow()

        assertEquals(NetworkDohProviderV2.Off, loaded.provider)
        assertTrue(loaded.imageCdnEnabled, "one corrupt key must not blank the whole slice")
    }

    @Test
    fun saveWritesEveryKeyTrimmed() = runTest {
        val repository = FakeSettingsRepository()
        val written = DomainNetworkSettingsV2(repository).save(
            NetworkSettingsV2(
                provider = NetworkDohProviderV2.Custom,
                customUrl = " https://doh.example/dns-query ",
                imageCdnEnabled = true,
                imageCdnBase = " https://cdn.example.test ",
            ),
        )

        val expected: List<Pair<String, Any?>> = listOf(
            NetworkSettingsKeysV2.PROVIDER to "custom",
            NetworkSettingsKeysV2.CUSTOM_URL to "https://doh.example/dns-query",
            NetworkSettingsKeysV2.IMAGE_CDN to true,
            NetworkSettingsKeysV2.IMAGE_CDN_BASE to "https://cdn.example.test",
            NetworkSettingsKeysV2.PROXY_TYPE to "off",
            NetworkSettingsKeysV2.PROXY_HOST to "",
            NetworkSettingsKeysV2.PROXY_PORT to 0,
            NetworkSettingsKeysV2.PROXY_USERNAME to "",
            NetworkSettingsKeysV2.PROXY_PASSWORD to "",
            NetworkSettingsKeysV2.TIMEOUT_CONNECT to 15_000,
            NetworkSettingsKeysV2.TIMEOUT_REQUEST to 60_000,
            NetworkSettingsKeysV2.SOURCE_TIMEOUT_PREFIX + "nmb" to 0,
            NetworkSettingsKeysV2.SOURCE_TIMEOUT_PREFIX + "tieba" to 0,
            NetworkSettingsKeysV2.SOURCE_TIMEOUT_PREFIX + "discourse" to 0,
            NetworkSettingsKeysV2.RATE_CONCURRENCY to 4,
            NetworkSettingsKeysV2.RATE_WINDOW_REQUESTS to 0,
        )
        assertNull(written.exceptionOrNull(), "save must succeed")
        assertEquals(expected, repository.writes)
    }

    @Test
    fun saveRejectsAnInvalidCustomUrlWithoutWriting() = runTest {
        val repository = FakeSettingsRepository()
        val result = DomainNetworkSettingsV2(repository).save(
            NetworkSettingsV2(
                provider = NetworkDohProviderV2.Custom,
                customUrl = "http://doh.example/dns-query",
            ),
        )

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
        assertTrue(repository.writes.isEmpty(), "validation must run before the first write")
    }

    @Test
    fun saveRejectsAnInvalidCdnBaseWithoutWriting() = runTest {
        val repository = FakeSettingsRepository()
        val result = DomainNetworkSettingsV2(repository).save(
            NetworkSettingsV2(imageCdnEnabled = true, imageCdnBase = "cdn.example.test"),
        )

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
        assertTrue(repository.writes.isEmpty())
    }

    @Test
    fun aRepositoryWriteFailureIsReportedAsAFailure() = runTest {
        val repository = FakeSettingsRepository(failWrites = IllegalStateException("只读数据库"))
        val result = DomainNetworkSettingsV2(repository).save(NetworkSettingsV2())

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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
            clock = { times.removeFirst() },
        )

        val result = adapter.testDoh(NetworkDohProviderV2.Cloudflare, "").getOrThrow()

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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(
            NetworkDohProviderV2.Custom,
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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        adapter.testDoh(NetworkDohProviderV2.Google, "").getOrThrow()
        adapter.testDoh(NetworkDohProviderV2.Google, "").getOrThrow()

        assertEquals(2, factory.providers.size)
        assertEquals(2, factory.queries.size)
    }

    @Test
    fun testDohFailsWhenDohIsOff() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created when DoH is off") },
        )

        val result = adapter.testDoh(NetworkDohProviderV2.Off, "")

        assertEquals("先选择一个 DoH 服务再测试", result.exceptionOrNull()?.message)
    }

    @Test
    fun testDohRejectsAnInvalidCustomEndpointBeforeAnyRequest() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created for an invalid endpoint") },
        )

        val result = adapter.testDoh(NetworkDohProviderV2.Custom, "doh.example/dns-query")

        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
    }

    @Test
    fun testDohRefusesAnEndpointThatHostsTheTestDomain() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = { error("a resolver must not be created for a self-hosted endpoint") },
        )

        val result = adapter.testDoh(NetworkDohProviderV2.Custom, "https://linux.do/dns-query")

        assertTrue(
            result.exceptionOrNull()?.message.orEmpty().contains("无法用它自己解析"),
            "got ${result.exceptionOrNull()?.message}",
        )
    }

    @Test
    fun anAnswerWithoutAddressRecordsIsAFailureNotAnEmptySuccess() = runTest {
        val factory = RecordingResolverFactory(Result.success(emptyList()))
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(NetworkDohProviderV2.Google, "")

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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            clientFactory = { SaniouHttpClient(engine) },
        )

        try {
            val result = adapter.testDoh(NetworkDohProviderV2.Cloudflare, "").getOrThrow()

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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            clientFactory = { SaniouHttpClient(engine) },
        )

        try {
            val result = adapter.testDoh(NetworkDohProviderV2.AdGuard, "")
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
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeSettingsRepository(),
            resolverFactory = factory::create,
        )

        val result = adapter.testDoh(NetworkDohProviderV2.AdGuard, "")

        assertEquals(
            "DoH provider AdGuard returned HTTP 503",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun closeIsIdempotentAndSafeBeforeAnyRequest() {
        val adapter = DomainNetworkSettingsV2(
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
        assertEquals(DohProvider.Cloudflare, NetworkDohProviderV2.Cloudflare.toDohProvider(""))
        assertEquals(DohProvider.Google, NetworkDohProviderV2.Google.toDohProvider(""))
        assertEquals(DohProvider.DnsPod, NetworkDohProviderV2.DnsPod.toDohProvider(""))
        assertEquals(DohProvider.AdGuard, NetworkDohProviderV2.AdGuard.toDohProvider(""))
        assertNull(NetworkDohProviderV2.Off.toDohProvider(""))

        val custom = NetworkDohProviderV2.Custom.toDohProvider("https://doh.example/dns-query")
        assertEquals("https://doh.example/dns-query", custom?.endpoint)
        assertEquals("doh.example", custom?.endpointHostname)
    }

    @Test
    fun aCustomEndpointWithAQueryStringIsRejectedByTheRealParser() {
        val error = runCatching {
            NetworkDohProviderV2.Custom.toDohProvider("https://doh.example/dns-query?name=x")
        }.exceptionOrNull()

        assertEquals("地址不能带查询参数", error?.message)
    }
}

/** Minimal in-memory `SettingsRepository`; records every write in order. */
private class FakeSettingsRepository(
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

/**
 * Records which [DohProvider] the adapter resolved through, answers from a fixed
 * [Result], and counts resolver creations so "no cache reuse" is observable.
 */
private class RecordingResolverFactory(
    private val answers: Result<List<DohAnswer>>,
) {
    val providers: MutableList<DohProvider> = mutableListOf()
    val queries: MutableList<Pair<String, DohRecordType>> = mutableListOf()

    fun create(provider: DohProvider): DohResolver {
        providers += provider
        return object : DohResolver {
            override suspend fun resolve(
                hostname: String,
                type: DohRecordType,
            ): Result<List<DohAnswer>> {
                queries += hostname to type
                return answers
            }
        }
    }
}
