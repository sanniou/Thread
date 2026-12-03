package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.onUpload
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess

/**
 * Real byte progress for the Discourse composer upload.
 *
 * Ktorfit's generated `@Multipart` method hides the request builder, so it cannot
 * expose `onUpload`. This uploader issues the same `POST uploads.json` through the
 * shared [HttpClient] (cookies, `User-Api-Key` and the Cloudflare plugin come from
 * the client plugins) and forwards Ktor's `onUpload` byte counters.
 *
 * `onUpload` reports the bytes of the encoded multipart body; when the engine cannot
 * supply a content length the attachment size is used and bytes are clamped, which
 * keeps the percentage honest instead of over-reporting.
 */
internal class DiscourseStreamingUploader(
    private val client: HttpClient,
    private val baseUrl: String,
) {

    suspend fun upload(
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
        uploadType: String = "composer",
    ): DiscourseUploadResponse {
        require(attachment.bytes.isNotEmpty()) { "附件不能为空" }
        require(attachment.bytes.size <= MAX_UPLOAD_BYTES) { "Discourse 附件不能超过 20 MB" }

        val attachmentBytes = attachment.bytes.size.toLong()
        val body = MultiPartFormDataContent(
            formData {
                append("upload_type", uploadType)
                append("synchronous", "true")
                append(
                    key = "file",
                    value = attachment.bytes,
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, attachment.contentType)
                        append(HttpHeaders.ContentDisposition, "filename=\"${attachment.fileName}\"")
                    },
                )
            },
        )

        onProgress(UploadProgress(uploadedBytes = 0, totalBytes = attachmentBytes))

        val response = client.post(endpoint()) {
            setBody(body)
            body.contentType?.let { contentType(it) }
            onUpload { bytesSentTotal, contentLength ->
                val total = contentLength ?: attachmentBytes
                // Multipart framing can push the reported total past the file size.
                val sent = if (contentLength != null) bytesSentTotal else bytesSentTotal.coerceAtMost(total)
                onProgress(UploadProgress(uploadedBytes = sent, totalBytes = total))
            }
        }

        if (!response.status.isSuccess()) {
            val detail = runCatching { response.bodyAsText() }.getOrNull()
                ?.takeIf(String::isNotBlank)
                ?.let { "：${it.take(200)}" }
                .orEmpty()
            throw IllegalStateException("Discourse 附件上传失败 (${response.status.value})$detail")
        }
        return response.body()
    }

    private fun endpoint(): String = "${baseUrl.trimEnd('/')}/uploads.json"

    private companion object {
        const val MAX_UPLOAD_BYTES = 20 * 1024 * 1024
    }
}
