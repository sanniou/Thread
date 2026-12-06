package ai.saniou.thread.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Contract tests for the timeout capability the guard writes.
 *
 * The assertion is deliberately taken from the `HttpRequestData` the engine receives, not
 * from the persisted number: a stored value that never reaches the engine is exactly the
 * defect the audit reported.
 */
class NetworkGuardTimeoutTest {

    @Test
    fun theConfiguredTimeoutsReachTheEngine() = runTest {
        var seen: Long? = null
        var connect: Long? = null
        var socket: Long? = null
        val engine = MockEngine { request ->
            val capability = request.getCapabilityOrNull(HttpTimeoutCapability)
            seen = capability?.requestTimeoutMillis
            connect = capability?.connectTimeoutMillis
            socket = capability?.socketTimeoutMillis
            respond("ok", HttpStatusCode.OK, io.ktor.http.headersOf(HttpHeaders.ContentType, "text/plain"))
        }
        val policy = policyOf(
            NetworkPolicy(
                timeouts = NetworkTimeouts(
                    connectMillis = 12_000,
                    requestMillis = 45_000,
                    socketMillis = 45_000,
                ),
            ),
        )
        SaniouHttpClient(engine, policy, "discourse").use { client ->
            client.get("https://linux.do/latest.json").bodyAsText()
        }

        assertEquals(45_000L, seen)
        assertEquals(12_000L, connect)
        assertEquals(45_000L, socket)
    }

    @Test
    fun aPolicyChangeAppliesToTheNextRequestWithoutRebuildingTheClient() = runTest {
        val seen = mutableListOf<Long?>()
        val engine = MockEngine { request ->
            seen += request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis
            respond("ok")
        }
        val mutable = MutablePolicy(NetworkPolicy(timeouts = NetworkTimeouts(requestMillis = 30_000)))
        SaniouHttpClient(engine, mutable, "nmb").use { client ->
            client.get("https://api.nmb.best/api/thread").bodyAsText()
            mutable.policy = NetworkPolicy(timeouts = NetworkTimeouts(requestMillis = 90_000))
            client.get("https://api.nmb.best/api/thread").bodyAsText()
        }

        assertEquals(listOf<Long?>(30_000L, 90_000L), seen)
    }

    @Test
    fun aPerSourceOverrideWinsOverTheGlobalBudget() = runTest {
        val seen = mutableListOf<Long?>()
        val engine = MockEngine { request ->
            seen += request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis
            respond("ok")
        }
        val policy = policyOf(
            NetworkPolicy(
                timeouts = NetworkTimeouts(requestMillis = 30_000),
                sourceTimeouts = mapOf("tieba" to NetworkTimeouts(requestMillis = 120_000)),
            ),
        )
        SaniouHttpClient(engine, policy, "tieba").use { client ->
            client.get("https://tiebac.baidu.com/x").bodyAsText()
        }
        SaniouHttpClient(engine, policy, "discourse").use { client ->
            client.get("https://linux.do/x").bodyAsText()
        }

        assertEquals(listOf<Long?>(120_000L, 30_000L), seen)
    }

    @Test
    fun aDeadRequestTimesOutInsteadOfHangingForever() = runTest {
        val engine = MockEngine { awaitCancellation() }
        val policy = policyOf(NetworkPolicy(timeouts = NetworkTimeouts(requestMillis = 1_000)))
        SaniouHttpClient(engine, policy, "discourse").use { client ->
            val started = System.currentTimeMillis()
            assertFailsWith<HttpRequestTimeoutException> {
                client.get("https://linux.do/slow")
            }
            val elapsed = System.currentTimeMillis() - started
            // The budget is 1s; anything above the 5s hard cap means the budget did not apply.
            assert(elapsed < 5_000) { "request was not bounded by the configured timeout: $elapsed ms" }
        }
    }

    @Test
    fun aStreamedBodyKeepsOnlyTheHandshakeBudget() = runTest {
        var requestBudget: Long? = null
        var connect: Long? = null
        val engine = MockEngine { request ->
            val capability = request.getCapabilityOrNull(HttpTimeoutCapability)
            requestBudget = capability?.requestTimeoutMillis
            connect = capability?.connectTimeoutMillis
            respond("ok")
        }
        val policy = policyOf(
            NetworkPolicy(timeouts = NetworkTimeouts(connectMillis = 9_000, requestMillis = 20_000)),
        )
        val streamed = object : io.ktor.http.content.OutgoingContent.ReadChannelContent() {
            override val contentType = io.ktor.http.ContentType.Text.Plain
            override fun readFrom() = io.ktor.utils.io.ByteReadChannel("x")
        }
        SaniouHttpClient(engine, policy, "discourse").use { client ->
            client.post("https://linux.do/upload") { setBody(streamed) }
        }

        assertNull(requestBudget, "a streamed upload must not be killed by the whole-call budget")
        assertEquals(9_000L, connect)
    }

    @Test
    fun anExplicitPerRequestOverrideStillWins() = runTest {
        var seen: Long? = null
        val engine = MockEngine { request ->
            seen = request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis
            respond("ok")
        }
        val policy = policyOf(NetworkPolicy(timeouts = NetworkTimeouts(requestMillis = 30_000)))
        SaniouHttpClient(engine, policy, "discourse").use { client ->
            client.get("https://linux.do/x") { timeout { requestTimeoutMillis = 5_000 } }
        }

        assertEquals(5_000L, seen)
    }
}

/** A policy holder whose value can be swapped between requests, like the real store. */
internal class MutablePolicy(var policy: NetworkPolicy) : NetworkPolicyProvider {
    override fun current(): NetworkPolicy = policy
}

internal fun policyOf(policy: NetworkPolicy): NetworkPolicyProvider = MutablePolicy(policy)
