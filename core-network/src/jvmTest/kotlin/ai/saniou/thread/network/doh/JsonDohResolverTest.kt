package ai.saniou.thread.network.doh

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonDohResolverTest {

    @Test
    fun resolveParsesAndNormalizesAnswers() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            jsonResponse(
                """
                {"Status":0,"Answer":[
                  {"name":"Example.COM.","type":1,"TTL":120,"data":"93.184.216.34"},
                  {"name":"example.com.","type":5,"TTL":60,"data":"cdn.example.com."}
                ]}
                """.trimIndent(),
            )
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        val answers = resolver.resolve("Example.COM").getOrThrow()

        assertEquals(2, answers.size)
        assertEquals("example.com", answers[0].name)
        assertEquals(1, answers[0].type)
        assertEquals(DohRecordType.A, answers[0].recordType)
        assertEquals(120L, answers[0].ttl)
        assertEquals("93.184.216.34", answers[0].data)
        assertTrue(answers[0].isAddressRecord)
        // A CNAME is a real answer record; it is preserved but not modelled as a DohRecordType.
        assertNull(answers[1].recordType)
        assertEquals("cdn.example.com", answers[1].data)
        assertEquals(listOf("93.184.216.34"), answers.addressData())

        assertEquals(1, requests.size)
        assertEquals("example.com", requests[0].url.parameters["name"])
        assertEquals("A", requests[0].url.parameters["type"])
        assertEquals("application/dns-json", requests[0].headers[HttpHeaders.Accept])
    }

    @Test
    fun resolveReturnsNxDomainWithoutFallingBack() = runBlocking {
        var calls = 0
        val engine = MockEngine { _ ->
            calls++
            jsonResponse("""{"Status":3,"Answer":[]}""")
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(provider("one"), provider("two")),
            now = { 0L },
        )

        val failure = resolver.resolve("missing.test").exceptionOrNull()

        val nxDomain = assertIs<DohException.NxDomain>(failure)
        assertEquals("missing.test", nxDomain.hostname)
        assertEquals("one", nxDomain.provider)
        assertEquals(1, calls)
    }

    @Test
    fun resolveFallsBackToNextProviderOnHttpError() = runBlocking {
        val hosts = mutableListOf<String>()
        val engine = MockEngine { request ->
            hosts += request.url.host
            when (request.url.host) {
                "one.test" -> respond("boom", HttpStatusCode.InternalServerError)
                else -> jsonResponse(aRecord("a.test", "10.0.0.1"))
            }
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one"), provider("two")))

        val answers = resolver.resolve("a.test").getOrThrow()

        assertEquals(listOf("10.0.0.1"), answers.addressData())
        assertEquals(listOf("one.test", "two.test"), hosts)
    }

    @Test
    fun resolveFallsBackOnTransportError() = runBlocking {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            if (request.url.host == "one.test") throw java.io.IOException("connection reset")
            jsonResponse(aRecord("a.test", "10.0.0.2"))
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one"), provider("two")))

        val answers = resolver.resolve("a.test").getOrThrow()

        assertEquals(listOf("10.0.0.2"), answers.addressData())
        assertEquals(2, calls)
    }

    @Test
    fun resolveCachesUntilAnswerTtlExpires() = runBlocking {
        var clock = 1_000L
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.3", ttl = 30))
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(provider("one")),
            cacheTtlMillis = 60_000,
            now = { clock },
        )

        resolver.resolve("a.test").getOrThrow()
        resolver.resolve("a.test").getOrThrow()
        assertEquals(1, calls)

        clock += 29_999
        resolver.resolve("a.test").getOrThrow()
        assertEquals(1, calls)

        clock += 1
        resolver.resolve("a.test").getOrThrow()
        assertEquals(2, calls)
    }

    @Test
    fun resolveClampsCacheLifetimeToConfiguredTtlButKeepsReportedTtl() = runBlocking {
        var clock = 0L
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.4", ttl = 3_600))
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(provider("one")),
            cacheTtlMillis = 60_000,
            now = { clock },
        )

        val answers = resolver.resolve("a.test").getOrThrow()
        assertEquals(3_600L, answers.single().ttl)
        assertEquals(1, calls)

        clock += 60_001
        resolver.resolve("a.test").getOrThrow()
        assertEquals(2, calls)
    }

    @Test
    fun resolveDoesNotCacheAnswersWithZeroTtl() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.5", ttl = 0))
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(provider("one")),
            now = { 0L },
        )

        resolver.resolve("a.test").getOrThrow()
        resolver.resolve("a.test").getOrThrow()

        assertEquals(2, calls)
    }

    @Test
    fun resolveSkipsCacheEntirelyWhenCacheTtlIsZero() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.6", ttl = 600))
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(provider("one")),
            cacheTtlMillis = 0,
            now = { 0L },
        )

        resolver.resolve("a.test").getOrThrow()
        resolver.resolve("a.test").getOrThrow()

        assertEquals(2, calls)
    }

    @Test
    fun resolveTreatsCacheKeyAsCaseInsensitive() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.7"))
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        resolver.resolve("A.TeSt").getOrThrow()
        resolver.resolve("a.test").getOrThrow()

        assertEquals(1, calls)
    }

    @Test
    fun clearCacheForcesRefetch() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse(aRecord("a.test", "10.0.0.8"))
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        resolver.resolve("a.test").getOrThrow()
        resolver.clearCache()
        resolver.resolve("a.test").getOrThrow()

        assertEquals(2, calls)
    }

    @Test
    fun resolveRejectsInvalidHostnamesWithoutAnyRequest() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            jsonResponse("""{"Status":0,"Answer":[]}""")
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")))

        val invalid = listOf(
            "",
            "   ",
            "https://example.test/a",
            "example.test/path",
            "exa mple.test",
            "-leading.example.test",
            "trailing-.example.test",
            "example..test",
            "example.test..",
            "例子.测试",
            "user@example.test",
            "example.test:443",
            "*.example.test",
            "a".repeat(64) + ".test",
        )

        invalid.forEach { host ->
            val failure = resolver.resolve(host).exceptionOrNull()
            assertIs<DohException.InvalidHostname>(failure, "expected invalid host for \"$host\"")
        }
        assertEquals(0, calls)
    }

    @Test
    fun resolveAcceptsTrailingDotAndUppercaseHostname() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            jsonResponse(aRecord("example.test", "10.0.0.9"))
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        val answers = resolver.resolve("Example.Test.").getOrThrow()

        assertEquals(1, answers.size)
        assertEquals("example.test", requests.single().url.parameters["name"])
    }

    @Test
    fun resolveSupportsAaaaAndHttpsRecordTypes() = runBlocking {
        val requestedTypes = mutableListOf<String>()
        val engine = MockEngine { request ->
            requestedTypes += request.url.parameters["type"].orEmpty()
            val type = request.url.parameters["type"]
            when (type) {
                "AAAA" -> jsonResponse(
                    """{"Status":0,"Answer":[{"name":"a.test","type":28,"TTL":60,"data":"2001:4860:4860::8888"}]}""",
                )
                "HTTPS" -> jsonResponse(
                    """{"Status":0,"Answer":[{"name":"a.test","type":65,"TTL":60,"data":"1 . alpn=h3,h2 ipv4hint=1.2.3.4"}]}""",
                )
                else -> error("unexpected type $type")
            }
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        val aaaa = resolver.resolve("a.test", DohRecordType.AAAA).getOrThrow()
        assertEquals(DohRecordType.AAAA, aaaa.single().recordType)
        assertEquals("2001:4860:4860::8888", aaaa.single().data)

        val https = resolver.resolve("a.test", DohRecordType.HTTPS).getOrThrow()
        assertEquals(DohRecordType.HTTPS, https.single().recordType)
        assertTrue(https.single().data.startsWith("1 . alpn=h3,h2"))

        assertEquals(listOf("AAAA", "HTTPS"), requestedTypes)
    }

    @Test
    fun resolveDropsAnswersThatCannotBeRealForTheirType() = runBlocking {
        val engine = MockEngine {
            jsonResponse(
                """
                {"Status":0,"Answer":[
                  {"name":"a.test","type":1,"TTL":60,"data":"999.1.1.1"},
                  {"name":"a.test","type":1,"TTL":60,"data":"not-an-ip"},
                  {"name":"a.test","type":1,"TTL":60,"data":" 1.2.3.4 "},
                  {"name":"","type":1,"TTL":60,"data":"5.6.7.8"},
                  {"name":"a.test","type":28,"TTL":60,"data":"2001:db8::1"},
                  {"name":"a.test","type":1,"TTL":60,"data":"1.2.3.4"}
                ]}
                """.trimIndent(),
            )
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        val answers = resolver.resolve("a.test").getOrThrow()

        assertEquals(listOf("1.2.3.4", "2001:db8::1"), answers.addressData())
        assertEquals(2, answers.size)
    }

    @Test
    fun resolveReturnsFailureWhenEveryProviderFails() = runBlocking {
        var calls = 0
        val engine = MockEngine {
            calls++
            respond("unavailable", HttpStatusCode.ServiceUnavailable)
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one"), provider("two")))

        val failure = resolver.resolve("a.test").exceptionOrNull()

        val allFailed = assertIs<DohException.AllProvidersFailed>(failure)
        assertEquals("a.test", allFailed.hostname)
        assertEquals(DohRecordType.A, allFailed.type)
        assertEquals(2, allFailed.failures.size)
        assertIs<DohException.HttpError>(allFailed.failures[0])
        assertEquals(2, calls)
    }

    @Test
    fun resolveRejectsMalformedBodyAndFallsBack() = runBlocking {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            if (request.url.host == "one.test") {
                respond("<html>not json</html>", HttpStatusCode.OK)
            } else {
                jsonResponse(aRecord("a.test", "10.0.0.10"))
            }
        }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one"), provider("two")))

        val answers = resolver.resolve("a.test").getOrThrow()

        assertEquals(listOf("10.0.0.10"), answers.addressData())
        assertEquals(2, calls)
    }

    @Test
    fun resolveTreatsMissingStatusAsMalformed() = runBlocking {
        val engine = MockEngine { jsonResponse("""{"Answer":[]}""") }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")))

        val failure = resolver.resolve("a.test").exceptionOrNull()

        assertIs<DohException.MalformedResponse>(failure)
        Unit
    }

    @Test
    fun resolveReturnsEmptySuccessForNoDataAnswer() = runBlocking {
        val engine = MockEngine { jsonResponse("""{"Status":0}""") }
        val resolver = JsonDohResolver(HttpClient(engine), listOf(provider("one")), now = { 0L })

        assertTrue(resolver.resolve("a.test").getOrThrow().isEmpty())
    }

    @Test
    fun resolveSkipsProviderThatWouldHaveToResolveItsOwnEndpointHost() = runBlocking {
        val hosts = mutableListOf<String>()
        val engine = MockEngine { request ->
            hosts += request.url.host
            jsonResponse(aRecord("cloudflare-dns.com", "104.16.248.249"))
        }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(DohProvider.Cloudflare, provider("two")),
            now = { 0L },
        )

        val answers = resolver.resolve("cloudflare-dns.com").getOrThrow()

        assertEquals(listOf("104.16.248.249"), answers.addressData())
        assertEquals(listOf("two.test"), hosts)
    }

    @Test
    fun resolveFailsWhenTheOnlyProviderIsSkippedForSelfResolution() = runBlocking {
        val engine = MockEngine { error("must not be called") }
        val resolver = JsonDohResolver(
            httpClient = HttpClient(engine),
            providers = listOf(DohProvider.Cloudflare),
        )

        val failure = resolver.resolve("CLOUDFLARE-DNS.COM").exceptionOrNull()

        val allFailed = assertIs<DohException.AllProvidersFailed>(failure)
        assertTrue(allFailed.failures.isEmpty())
    }

    @Test
    fun resolverRejectsEmptyProviderListAndNegativeCacheSettings() {
        val engine = MockEngine { jsonResponse("""{"Status":0}""") }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            JsonDohResolver(HttpClient(engine), emptyList())
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            JsonDohResolver(HttpClient(engine), listOf(provider("one")), cacheTtlMillis = -1)
        }
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            JsonDohResolver(HttpClient(engine), listOf(provider("one")), maxCacheEntries = 0)
        }
    }

}

private fun provider(host: String): DohProvider =
    DohProvider(name = host, endpoint = "https://$host.test/dns-query")

private fun MockRequestHandleScope.jsonResponse(body: String) = respond(
    content = body,
    status = HttpStatusCode.OK,
    headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
)

private fun aRecord(host: String, ip: String, ttl: Int = 60): String =
    """{"Status":0,"Answer":[{"name":"$host.","type":1,"TTL":$ttl,"data":"$ip"}]}"""
