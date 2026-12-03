package ai.saniou.thread.data.contract

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode

/**
 * One scripted response. [bodyResource] points at `connector-fixtures/<name>`; [bodyBytes]
 * is used for protobuf payloads that are encoded from generated Wire models at test runtime.
 */
data class FixtureExchange(
    val method: HttpMethod,
    val path: String,
    val status: Int,
    val bodyResource: String? = null,
    val responseHeaders: Map<String, String> = emptyMap(),
    val bodyBytes: ByteArray? = null,
    val contentType: ContentType = ContentType.Application.Json,
    /** Inline response body for small fixtures; encoded as UTF-8. */
    val body: String? = null,
)

data class RecordedConnectorRequest(
    val method: String,
    val path: String,
    val query: String,
    val headerNames: Set<String>,
    /** Header values, with credentials redacted; safe for regression assertions. */
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
    val bodyContentType: String? = null,
) {
    val bodyText: String
        get() = body.decodeToString()

    fun header(name: String): String? = headers[name.lowercase()]
}

/**
 * Replayable HTTP boundary for connector contract tests. Response bodies live as checked-in
 * resources (or are encoded at runtime), while requests are recorded without credential values
 * for regression assertions.
 */
class ConnectorContractHarness(vararg exchanges: FixtureExchange) {
    private val pending = exchanges.toMutableList()
    private val mutableRequests = mutableListOf<RecordedConnectorRequest>()

    val requests: List<RecordedConnectorRequest>
        get() = synchronized(mutableRequests) { mutableRequests.toList() }

    val engine = MockEngine { request ->
        val exchange = synchronized(pending) {
            val index = pending.indexOfFirst {
                it.method == request.method && it.path == request.url.encodedPath
            }
            check(index >= 0) {
                "Unexpected connector request ${request.method.value} ${request.url.encodedPath}"
            }
            pending.removeAt(index)
        }
        val bodyBytes = request.body.toByteArray()
        synchronized(mutableRequests) {
            mutableRequests += RecordedConnectorRequest(
                method = request.method.value,
                path = request.url.encodedPath,
                query = request.url.encodedQuery,
                headerNames = request.headers.names(),
                headers = request.headers.entries().associate { (name, values) ->
                    name.lowercase() to safeHeaderValue(name, values.joinToString(", "))
                },
                body = bodyBytes,
                // Ktor exposes the outgoing content type on the body, not in request.headers.
                bodyContentType = request.body.contentType?.toString()
                    ?: request.headers[HttpHeaders.ContentType],
            )
        }
        respond(
            content = exchange.resolveBody(),
            status = HttpStatusCode.fromValue(exchange.status),
            headers = Headers.build {
                append(HttpHeaders.ContentType, exchange.contentType.toString())
                exchange.responseHeaders.forEach { (name, value) -> append(name, value) }
            },
        )
    }

    fun assertExhausted() {
        check(pending.isEmpty()) {
            "Unconsumed connector fixtures: ${pending.joinToString { "${it.method.value} ${it.path}" }}"
        }
    }

    private fun FixtureExchange.resolveBody(): ByteArray = when {
        bodyBytes != null -> bodyBytes
        body != null -> body.encodeToByteArray()
        bodyResource != null -> fixture(bodyResource)
        else -> ByteArray(0)
    }

    private fun fixture(path: String): ByteArray {
        val resource = checkNotNull(javaClass.classLoader.getResource("connector-fixtures/$path")) {
            "Missing connector fixture '$path'"
        }
        return resource.readBytes()
    }

    /**
     * The fixed `Cookie: ka=open` marker used by Tieba write APIs is part of the contract and
     * carries no credentials; every other cookie/authorization value is redacted.
     */
    private fun safeHeaderValue(name: String, value: String): String = when {
        name.equals(HttpHeaders.Authorization, ignoreCase = true) -> REDACTED
        name.equals(HttpHeaders.Cookie, ignoreCase = true) && value != COOKIE_MARKER -> REDACTED
        name.equals(HttpHeaders.SetCookie, ignoreCase = true) -> REDACTED
        name.equals(USER_API_KEY, ignoreCase = true) -> REDACTED
        else -> value
    }

    private companion object {
        const val REDACTED = "<redacted>"
        const val COOKIE_MARKER = "ka=open"
        const val USER_API_KEY = "User-Api-Key"
    }
}
