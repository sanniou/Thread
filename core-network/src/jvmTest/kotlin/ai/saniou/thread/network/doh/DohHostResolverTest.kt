package ai.saniou.thread.network.doh

import ai.saniou.thread.network.DohPolicy
import ai.saniou.thread.network.NetworkPolicy
import ai.saniou.thread.network.NetworkPolicyProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The resolver is the bridge between Settings and the engine: off must be byte-for-byte
 * the platform path, and a saved provider must apply to the next lookup without a
 * client rebuild.
 */
class DohHostResolverTest {

    @Test
    fun dohOffNeverCreatesAProbeClient() = runBlocking {
        val resolver = DohHostResolver(
            policy = fixedPolicy(NetworkPolicy.System),
            clientFactory = { error("a probe client must not be created when DoH is off") },
        )

        assertNull(resolver.resolve("linux.do"))
    }

    @Test
    fun ipLiteralsBypassDoh() = runBlocking {
        var requests = 0
        val resolver = DohHostResolver(
            policy = fixedPolicy(policyFor("https://doh.one.test/dns-query")),
            clientFactory = {
                client {
                    requests++
                    respondAddresses("1.2.3.4")
                }
            },
        )

        assertNull(resolver.resolve("127.0.0.1"))
        assertNull(resolver.resolve("::1"))
        assertEquals(0, requests)
    }

    @Test
    fun resolvesAddressRecordsAndRecordsHealth() = runBlocking {
        val health = DohHealthStore()
        val resolver = DohHostResolver(
            policy = fixedPolicy(
                policyFor("https://doh.one.test/dns-query"),
                health = health,
            ),
            clientFactory = { client { respondAddresses("93.184.216.34") } },
        )

        val addresses = resolver.resolve("linux.do")

        assertEquals(listOf("93.184.216.34"), addresses)
        val last = assertNotNull(health.snapshot.value.last)
        assertEquals("one", last.providerName)
        assertEquals("linux.do", last.hostname)
        assertTrue(last.success)
    }

    @Test
    fun failureFallsBackToThePlatformResolverAndIsRecorded() = runBlocking {
        val health = DohHealthStore()
        val resolver = DohHostResolver(
            policy = fixedPolicy(
                policyFor("https://doh.one.test/dns-query"),
                health = health,
            ),
            clientFactory = {
                HttpClient(MockEngine { respond("boom", HttpStatusCode.InternalServerError) })
            },
        )

        assertNull(resolver.resolve("linux.do"))
        val last = assertNotNull(health.snapshot.value.last)
        assertFalse(last.success)
        assertEquals("one", last.providerName)
    }

    @Test
    fun answersAreCachedAcrossLookups() = runBlocking {
        var requests = 0
        val resolver = DohHostResolver(
            policy = fixedPolicy(policyFor("https://doh.one.test/dns-query")),
            clientFactory = {
                client {
                    requests++
                    respondAddresses("1.2.3.4")
                }
            },
        )

        resolver.resolve("linux.do")
        resolver.resolve("linux.do")

        assertEquals(1, requests)
    }

    @Test
    fun aProviderChangeAppliesToTheNextLookup() = runBlocking {
        val policy = fixedPolicy(policyFor("https://doh.one.test/dns-query"))
        val hosts = mutableListOf<String>()
        val resolver = DohHostResolver(
            policy = policy,
            clientFactory = {
                client { request ->
                    hosts += request.url.host
                    respondAddresses("1.2.3.4")
                }
            },
        )

        resolver.resolve("linux.do")
        policy.policy = policyFor("https://doh.two.test/dns-query")
        resolver.resolve("linux.do")

        assertEquals(listOf("doh.one.test", "doh.two.test"), hosts)
    }

    @Test
    fun theChainFallsBackToTheNextProvider() = runBlocking {
        val hosts = mutableListOf<String>()
        val resolver = DohHostResolver(
            policy = fixedPolicy(
                NetworkPolicy(
                    doh = DohPolicy(
                        listOf(
                            DohProvider("one", "https://doh.one.test/dns-query"),
                            DohProvider("two", "https://doh.two.test/dns-query"),
                        ),
                    ),
                ),
            ),
            clientFactory = {
                client { request ->
                    hosts += request.url.host
                    if (request.url.host == "doh.one.test") {
                        respond("boom", HttpStatusCode.BadGateway)
                    } else {
                        respondAddresses("5.6.7.8")
                    }
                }
            },
        )

        assertEquals(listOf("5.6.7.8"), resolver.resolve("linux.do"))
        assertEquals(listOf("doh.one.test", "doh.two.test"), hosts)
    }
}

private fun policyFor(endpoint: String): NetworkPolicy =
    NetworkPolicy(doh = DohPolicy(listOf(DohProvider("one", endpoint))))

private fun fixedPolicy(
    policy: NetworkPolicy,
    health: DohHealthStore = DohHealthStore(),
): MutablePolicyProvider = MutablePolicyProvider(policy, health)

private class MutablePolicyProvider(
    var policy: NetworkPolicy,
    private val health: DohHealthStore,
) : NetworkPolicyProvider {
    override fun current(): NetworkPolicy = policy
    override fun dohHealth(): DohHealthStore = health
}

private fun client(
    handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
        io.ktor.client.request.HttpRequestData,
    ) -> io.ktor.client.request.HttpResponseData,
): HttpClient = HttpClient(MockEngine { request -> handler(request) })

private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondAddresses(address: String) =
    respond(
        content = """
            {"Status":0,"Answer":[{"name":"linux.do.","type":1,"TTL":300,"data":"$address"}]}
        """.trimIndent(),
        status = HttpStatusCode.OK,
        headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
    )
