package ai.saniou.thread.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * The v2 shell does collect challenges (`ThreadChallengeOverlayV2` + `ChallengeStateHolder`),
 * but a collector is not a guarantee: if the surface is not composed, the WebView fails, or
 * the user walks away, the handler never answers. These tests pin the two outcomes that make
 * a 403 a visible failure instead of a dead request: an answered challenge retries, an
 * unanswered one gives up with the original 403.
 */
class CloudflareChallengeTimeoutTest {

    @Test
    fun anAnsweredChallengeRetriesTheRequest() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts += 1
            if (attempts == 1) {
                respond(
                    "",
                    HttpStatusCode.Forbidden,
                    headersOf(
                        HttpHeaders.ContentType to listOf("text/plain"),
                        "Server" to listOf("cloudflare"),
                    ),
                )
            } else {
                respond("ok")
            }
        }
        var askedSource: String? = null
        val handler = ChallengeHandler { sourceId, _ ->
            askedSource = sourceId
            true
        }
        SaniouHttpClient(engine) {
            install(CloudflareProtectionPlugin) {
                challengeHandler = handler
                this.sourceId = "discourse"
            }
        }.use { client ->
            assertEquals("ok", client.get("https://linux.do/latest.json").bodyAsText())
        }

        assertEquals("discourse", askedSource)
        assertEquals(2, attempts)
    }

    @Test
    fun anUnansweredChallengeReturnsTheReal403AfterTheTimeout() = runTest {
        var attempts = 0
        val started = TimeSource.Monotonic.markNow()
        val engine = MockEngine {
            attempts += 1
            respond(
                "blocked",
                HttpStatusCode.Forbidden,
                headersOf(
                        HttpHeaders.ContentType to listOf("text/plain"),
                        "Server" to listOf("cloudflare"),
                    ),
            )
        }
        val handler = ChallengeHandler { _, _ -> awaitCancellation() }
        SaniouHttpClient(engine) {
            install(CloudflareProtectionPlugin) {
                challengeHandler = handler
                sourceId = "discourse"
                timeoutMillis = 200
            }
        }.use { client ->
            val response = client.get("https://linux.do/latest.json")

            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals("blocked", response.bodyAsText())
        }

        // One request, no retry, and the wait was bounded by the configured timeout.
        assertEquals(1, attempts)
        assertTrue(
            started.elapsedNow().inWholeMilliseconds < 5_000,
            "the challenge wait must be bounded",
        )
    }

    @Test
    fun aHandlerThatThrowsBehavesLikeADeclinedChallenge() = runTest {
        var attempts = 0
        val engine = MockEngine {
            attempts += 1
            respond("blocked", HttpStatusCode.Forbidden, headersOf("Server", "cloudflare"))
        }
        val handler = ChallengeHandler { _, _ -> error("webview crashed") }
        SaniouHttpClient(engine) {
            install(CloudflareProtectionPlugin) {
                challengeHandler = handler
                sourceId = "discourse"
                timeoutMillis = 1_000
            }
        }.use { client ->
            val response = client.get("https://linux.do/x")

            assertEquals(HttpStatusCode.Forbidden, response.status)
        }
        assertEquals(1, attempts)
    }

    @Test
    fun anOrdinary403IsNotTreatedAsAChallenge() = runTest {
        var asked = false
        val engine = MockEngine {
            respond("nope", HttpStatusCode.Forbidden, headersOf("Server", "nginx"))
        }
        SaniouHttpClient(engine) {
            install(CloudflareProtectionPlugin) {
                challengeHandler = ChallengeHandler { _, _ -> asked = true; true }
                sourceId = "discourse"
            }
        }.use { client ->
            assertEquals(HttpStatusCode.Forbidden, client.get("https://linux.do/x").status)
        }
        assertTrue(!asked, "a non-Cloudflare 403 must not open the verification surface")
    }
}
