package ai.saniou.thread.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Redirect-chain contract tests.
 *
 * `SaniouHttpClient` disables Ktor's own `HttpRedirect` and the OkHttp follower, so a 3xx
 * reaches `SaniouNetworkGuard`; these tests assert the policy that guard applies to a real
 * chain: bounded hops, no https downgrade, and credentials stripped on a host change.
 */
class NetworkGuardRedirectTest {

    @Test
    fun aChainWithinTheLimitIsFollowedAndEachHopIsLogged() = runTest {
        val hits = mutableListOf<String>()
        val engine = MockEngine { request ->
            hits += request.url.toString()
            when (request.url.encodedPath) {
                "/a" -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/b"))
                "/b" -> respond("", HttpStatusCode.MovedPermanently, headersOf(HttpHeaders.Location, "/c"))
                else -> respond("final", HttpStatusCode.OK)
            }
        }
        val log = NetworkRequestLog()
        SaniouHttpClient(
            engine,
            policyOf(NetworkPolicy()),
            "discourse",
            SaniouTransportOptions(requestLog = log),
        ).use { client ->
            assertEquals("final", client.get("https://linux.do/a").bodyAsText())
        }

        assertEquals(3, hits.size)
        assertEquals(listOf(302, 301, 200), log.entries.value.reversed().map { it.status })
        assertEquals(listOf(0, 1, 2), log.entries.value.reversed().map { it.hops })
    }

    @Test
    fun theHopLimitReturnsTheLastRedirectInsteadOfFollowingForever() = runTest {
        var hits = 0
        val engine = MockEngine { request ->
            hits += 1
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/loop"))
        }
        SaniouHttpClient(
            engine,
            policyOf(NetworkPolicy()),
            "discourse",
            SaniouTransportOptions(
                redirectPolicy = NetworkRedirectPolicy(maxHops = 2),
                requestLog = null,
            ),
        ).use { client ->
            val response = client.get("https://linux.do/loop")

            assertEquals(HttpStatusCode.Found, response.status)
        }
        // The first request plus exactly two followed hops.
        assertEquals(3, hits)
    }

    @Test
    fun aCrossHostRedirectStripsCredentials() = runTest {
        val seen = mutableListOf<Pair<String, List<String?>>>()
        val engine = MockEngine { request ->
            seen += request.url.host to listOf(
                request.headers[HttpHeaders.Authorization],
                request.headers[HttpHeaders.Cookie],
            )
            if (request.url.host == "linux.do") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.test/x"))
            } else {
                respond("ok")
            }
        }
        SaniouHttpClient(engine, policyOf(NetworkPolicy()), "discourse").use { client ->
            client.get("https://linux.do/latest.json") {
                headers.append(HttpHeaders.Authorization, "Bearer secret")
                headers.append(HttpHeaders.Cookie, "_t=session")
            }.bodyAsText()
        }

        assertEquals(2, seen.size)
        assertEquals("Bearer secret", seen[0].second[0])
        assertNull(seen[1].second[0], "Authorization must not follow a host change")
        assertNull(seen[1].second[1], "Cookie must not follow a host change")
    }

    @Test
    fun aCrossHostRedirectCanBeStoppedEntirely() = runTest {
        var secondHop = false
        val engine = MockEngine { request ->
            if (request.url.host == "linux.do") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.test/x"))
            } else {
                secondHop = true
                respond("ok")
            }
        }
        SaniouHttpClient(
            engine,
            policyOf(NetworkPolicy()),
            "discourse",
            SaniouTransportOptions(
                redirectPolicy = NetworkRedirectPolicy(crossHost = CrossHostRedirect.Stop),
                requestLog = null,
            ),
        ).use { client ->
            val response = client.get("https://linux.do/x")
            assertEquals(HttpStatusCode.Found, response.status)
        }
        assertTrue(!secondHop, "a stopped cross-host redirect must not be requested")
    }

    @Test
    fun anHttpsToHttpDowngradeIsNotFollowed() = runTest {
        var downgraded = false
        val engine = MockEngine { request ->
            if (request.url.protocol.name == "https") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "http://linux.do/x"))
            } else {
                downgraded = true
                respond("ok")
            }
        }
        SaniouHttpClient(engine, policyOf(NetworkPolicy()), "discourse").use { client ->
            assertEquals(HttpStatusCode.Found, client.get("https://linux.do/x").status)
        }
        assertTrue(!downgraded, "plaintext redirect must not be followed")
    }

    @Test
    fun aPostIsConvertedToGetAndItsBodyDroppedAcrossA302() = runTest {
        val methods = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        val engine = MockEngine { request ->
            methods += request.method.value
            bodies += request.body.toString()
            if (request.url.encodedPath == "/submit") {
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "/done"))
            } else {
                respond("ok")
            }
        }
        SaniouHttpClient(
            engine,
            policyOf(NetworkPolicy()),
            "discourse",
            SaniouTransportOptions(requestLog = null),
        ).use { client ->
            val response = client.post("https://linux.do/submit") {
                setBody(TextContent("title=hello", ContentType.Application.FormUrlEncoded))
            }
            assertEquals("ok", response.bodyAsText())
        }

        assertEquals(listOf("POST", "GET"), methods)
        assertTrue(
            bodies.size == 2 && !bodies[1].contains("title=hello"),
            "the form body must not be replayed: $bodies",
        )
    }
}
