package ai.saniou.thread.data.sync.webdav

import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.model.sync.WebDavRemoteChangedException
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlin.io.encoding.Base64

/** One downloaded document plus the validator needed to write it back safely. */
data class WebDavDocument(val payload: String, val etag: String?)

/** What the remote file must currently be for [UserDataRemoteTransport.write] to proceed. */
sealed interface WebDavPrecondition {
    /** `If-Match: {etag}`: only the exact version this device last saw. */
    data class Match(val etag: String) : WebDavPrecondition

    /** `If-None-Match: *`: create the file only when nothing is there yet. */
    data object CreateOnly : WebDavPrecondition

    /** No precondition: an explicit "overwrite the remote file" choice. */
    data object None : WebDavPrecondition
}

/** Result of a successful write: the server's ETag for the next precondition. */
data class WebDavWriteResult(val etag: String?)

interface UserDataRemoteTransport {
    suspend fun write(
        config: WebDavConfig,
        payload: String,
        precondition: WebDavPrecondition = WebDavPrecondition.None,
    ): Result<WebDavWriteResult>

    suspend fun read(config: WebDavConfig): Result<WebDavDocument>
}

class WebDavSyncTransport(
    private val httpClient: HttpClient,
) : UserDataRemoteTransport {
    override suspend fun write(
        config: WebDavConfig,
        payload: String,
        precondition: WebDavPrecondition,
    ): Result<WebDavWriteResult> = runCatching {
        val response = httpClient.put(config.endpoint) {
            applyAuthorization(config)
            when (precondition) {
                is WebDavPrecondition.Match ->
                    header(HttpHeaders.IfMatch, precondition.etag)

                WebDavPrecondition.CreateOnly ->
                    header(HttpHeaders.IfNoneMatch, "*")

                WebDavPrecondition.None -> Unit
            }
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        if (response.status == HttpStatusCode.PreconditionFailed) {
            throw WebDavRemoteChangedException()
        }
        check(response.status.isSuccess()) {
            "WebDAV PUT failed: ${response.status.value} ${response.bodyAsText().take(200)}"
        }
        WebDavWriteResult(response.headers[HttpHeaders.ETag])
    }

    override suspend fun read(config: WebDavConfig): Result<WebDavDocument> = runCatching {
        val response = httpClient.get(config.endpoint) { applyAuthorization(config) }
        check(response.status.isSuccess()) {
            "WebDAV GET failed: ${response.status.value} ${response.bodyAsText().take(200)}"
        }
        WebDavDocument(
            payload = response.bodyAsText(),
            etag = response.headers[HttpHeaders.ETag],
        )
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyAuthorization(config: WebDavConfig) {
        if (config.username.isNotBlank()) {
            val credentials = Base64.Default.encode("${config.username}:${config.password}".encodeToByteArray())
            header(HttpHeaders.Authorization, "Basic $credentials")
        }
    }
}
