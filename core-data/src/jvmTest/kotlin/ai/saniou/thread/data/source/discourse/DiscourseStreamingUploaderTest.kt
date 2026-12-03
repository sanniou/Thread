package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.network.SaniouHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract of the progress-capable Discourse upload path: the same `uploads.json`
 * endpoint as the Ktorfit API, a real multipart body, and progress callbacks that
 * only ever carry the measured byte counters.
 */
class DiscourseStreamingUploaderTest {

    @Test
    fun postsMultipartToUploadsJsonAndParsesTheAsset() = runBlocking {
        var method: HttpMethod? = null
        var path: String? = null
        var contentType: String? = null
        var contentSubtype: String? = null

        val engine = MockEngine { request ->
            method = request.method
            path = request.url.encodedPath
            contentType = request.body.contentType?.contentType
            contentSubtype = request.body.contentType?.contentSubtype
            respond(
                content = """
                    {
                      "id": 7,
                      "url": "/uploads/asset.png",
                      "short_url": "upload://asset",
                      "original_filename": "diagram.png"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val attachment = PostAttachment("diagram.png", ByteArray(64) { 1 }, "image/png")
        val events = mutableListOf<UploadProgress>()

        val result = DiscourseStreamingUploader(
            client = SaniouHttpClient(engine),
            baseUrl = "https://forum.example/",
        ).upload(attachment, events::add)

        assertEquals(7, result.id)
        assertEquals("upload://asset", result.shortUrl)
        assertEquals(HttpMethod.Post, method)
        assertEquals("/uploads.json", path)
        assertEquals("multipart", contentType)
        assertEquals("form-data", contentSubtype)
        assertEquals(UploadProgress(0, 64), events.first())
        assertTrue(events.all { it.uploadedBytes <= it.totalBytes }, events.toString())
    }

    @Test
    fun chatUploadsKeepByteProgressAndSendTheChatUploadType() = runBlocking {
        var body = ""
        val engine = MockEngine { request ->
            body = request.body.toByteArray().decodeToString()
            respond(
                content = """{"id":77,"url":"/uploads/chat.png","original_filename":"chat.png"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val attachment = PostAttachment("chat.png", ByteArray(32) { 1 }, "image/png")
        val events = mutableListOf<UploadProgress>()

        val result = DiscourseStreamingUploader(
            client = SaniouHttpClient(engine),
            baseUrl = "https://forum.example/",
        ).upload(attachment, events::add, uploadType = "chat")

        assertEquals(77, result.id)
        assertTrue(body.contains("chat"), "multipart body should carry upload_type=chat")
        assertEquals(UploadProgress(0, 32), events.first())
        assertTrue(events.all { it.uploadedBytes <= it.totalBytes }, events.toString())
    }

    @Test
    fun aServerErrorBecomesAFailureWithTheStatus() = runBlocking {
        val engine = MockEngine {
            respond(
                content = """{"errors":["您执行此操作的次数过多。"]}""",
                status = HttpStatusCode.TooManyRequests,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val failure = runCatching {
            DiscourseStreamingUploader(
                client = SaniouHttpClient(engine),
                baseUrl = "https://forum.example/",
            ).upload(PostAttachment("a.png", byteArrayOf(1), "image/png"), {})
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException, failure?.toString().orEmpty())
        assertTrue(failure!!.message.orEmpty().contains("429"), failure.message.orEmpty())
    }
}
