package ai.saniou.thread.data.sync.webdav

import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.model.sync.WebDavRemoteChangedException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Wire contract for the ETag preconditions that keep a newer remote file from being clobbered. */
class WebDavSyncTransportTest {

    private val config = WebDavConfig("https://dav.test/thread.json", "dev", "secret")

    @Test
    fun backupSendsIfMatchAndKeepsBasicAuth() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Put, request.method)
            assertEquals("\"v1\"", request.headers[HttpHeaders.IfMatch])
            assertTrue(request.headers[HttpHeaders.Authorization].orEmpty().startsWith("Basic "))
            respond(
                content = "",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ETag, "\"v2\""),
            )
        }
        val transport = WebDavSyncTransport(HttpClient(engine))

        val result = transport.write(
            config = config,
            payload = "{}",
            precondition = WebDavPrecondition.Match("\"v1\""),
        ).getOrThrow()

        assertEquals("\"v2\"", result.etag)
    }

    @Test
    fun aFirstWriteIsCreateOnly() = runBlocking<Unit> {
        val engine = MockEngine { request ->
            assertEquals("*", request.headers[HttpHeaders.IfNoneMatch])
            respond("", HttpStatusCode.Created)
        }

        WebDavSyncTransport(HttpClient(engine)).write(
            config = config,
            payload = "{}",
            precondition = WebDavPrecondition.CreateOnly,
        ).getOrThrow()
    }

    @Test
    fun a412BecomesTheRemoteChangedException() = runBlocking<Unit> {
        val engine = MockEngine {
            respond(
                content = "precondition failed",
                status = HttpStatusCode.PreconditionFailed,
            )
        }

        val result = WebDavSyncTransport(HttpClient(engine)).write(
            config = config,
            payload = "{}",
            precondition = WebDavPrecondition.Match("\"stale\""),
        )

        assertTrue(result.isFailure)
        assertIs<WebDavRemoteChangedException>(result.exceptionOrNull())
    }

    @Test
    fun readReturnsTheEtagForTheNextWrite() = runBlocking {
        val engine = MockEngine {
            respond(
                content = """{"thread-user-data":1}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ETag, "\"read-v3\""),
            )
        }

        val document = WebDavSyncTransport(HttpClient(engine)).read(config).getOrThrow()

        assertEquals("""{"thread-user-data":1}""", document.payload)
        assertEquals("\"read-v3\"", document.etag)
    }
}
