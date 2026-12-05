package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.data.source.nmb.required
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.ProgressAwarePostingConnector
import ai.saniou.thread.network.SaniouResult
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant

class DiscoursePostingConnector internal constructor(
    override val sourceId: String,
    private val transport: DiscoursePostTransport,
    private val now: () -> Instant = Clock.System::now,
) : ProgressAwarePostingConnector {
    constructor(source: DiscourseSource, api: DiscourseApi) : this(
        sourceId = source.id,
        transport = ApiDiscoursePostTransport(api),
    )

    internal constructor(
        source: DiscourseSource,
        api: DiscourseApi,
        streamingUploader: DiscourseStreamingUploader,
    ) : this(
        sourceId = source.id,
        transport = ApiDiscoursePostTransport(api, streamingUploader),
    )

    override suspend fun createThread(channelId: String, draft: PostDraft): PostResult =
        createThread(channelId, draft) { }

    override suspend fun createThread(
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        val title = draft.title?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Discourse topics require a title")
        val raw = prepareRaw(draft, onUploadProgress)
        require(raw.isNotBlank()) { "主题内容和附件不能同时为空" }
        return transport.createPost(
            raw = raw,
            title = title,
            category = channelId,
            draftKey = newTopicDraftKey(channelId),
        ).toPostResult()
    }

    override suspend fun createReply(topicId: String, draft: PostDraft): PostResult =
        createReply(topicId, draft) { }

    override suspend fun createReply(
        topicId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        require(draft.poll == null) { "回复不支持投票" }
        val raw = prepareRaw(draft, onUploadProgress)
        require(raw.isNotBlank()) { "回复内容和附件不能同时为空" }
        return transport.createPost(
            raw = raw,
            topicId = topicId,
            // Discourse threads a reply by the *floor* it answers, not by post id; the
            // dependency adapter resolves the quoted floor from the loaded thread.
            replyToPostNumber = draft.quotePostFloor?.toInt(),
            draftKey = replyDraftKey(topicId),
        ).toPostResult()
    }

    private suspend fun prepareRaw(
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): String {
        val files = draft.resolvedAttachments
        require(files.size <= MAX_ATTACHMENTS_PER_POST) {
            "Discourse 每条内容最多附加 $MAX_ATTACHMENTS_PER_POST 个附件，当前 ${files.size} 个"
        }
        // Uploads run sequentially, so a multi-file post reports the bytes already sent for
        // the whole post instead of restarting per file. A single file keeps the transport's
        // own numbers (the multipart body length is the real denominator there).
        val postBytes = files.sumOf { it.bytes.size.toLong() }
        val aggregate = files.size > 1
        var uploadedBefore = 0L
        val uploaded = files.map { file ->
            val asset = uploadOne(file, uploadedBefore, postBytes, aggregate, onUploadProgress)
            uploadedBefore += file.bytes.size
            file to asset
        }
        return buildList {
            draft.content.trim().takeIf(String::isNotBlank)?.let(::add)
            draft.poll?.let { poll -> add(renderPoll(poll)) }
            uploaded.forEach { (file, asset) ->
                val label = asset.originalFilename.ifBlank { file.fileName }.replace("]", "\\]")
                add("![$label](${asset.shortUrl ?: asset.url})")
            }
        }.joinToString("\n\n")
    }

    /**
     * One real upload with post-wide progress. A failure names its file and aborts the post:
     * publishing a reference to a file that was never stored would be a silent data loss.
     */
    private suspend fun uploadOne(
        file: PostAttachment,
        uploadedBefore: Long,
        postBytes: Long,
        aggregate: Boolean,
        onUploadProgress: (UploadProgress) -> Unit,
    ): DiscourseUploadResponse = try {
        transport.uploadWithProgress(file) { progress ->
            if (!aggregate) {
                onUploadProgress(progress)
            } else {
                val fileBytes = uploadedBefore + file.bytes.size
                val sent = (uploadedBefore + progress.uploadedBytes.coerceAtLeast(0))
                    .coerceIn(uploadedBefore, fileBytes)
                onUploadProgress(UploadProgress(uploadedBytes = sent, totalBytes = postBytes))
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        throw IllegalStateException(
            "附件「${file.fileName}」上传失败：${error.message ?: "未知错误"}",
            error,
        )
    }

    private fun renderPoll(poll: PostPollDraft): String {
        require(poll.isValid) { "投票内容不完整：需要问题与 2–20 个不重复的选项" }
        return DiscoursePollMarkup.render(poll, now())
    }

    private fun DiscourseCreatePostResponse.toPostResult(): PostResult {
        // A moderated site queues the post instead of publishing it: there is no id yet, so the
        // result must say so instead of pretending a post exists (CFluxDo PostEnqueuedException).
        if (isEnqueued) {
            return PostResult(sourceId = sourceId, message = "等待审核")
        }
        val postId = createdPostId
        val topicId = createdTopicId
        require(postId != null && topicId != null) {
            "Discourse did not return the created post"
        }
        return PostResult(
            sourceId = sourceId,
            postId = postId.toString(),
            topicId = topicId.toString(),
        )
    }

    /** Stable composer draft key for a reply; the server advances this draft's sequence. */
    private fun replyDraftKey(topicId: String): String = "thread:$sourceId:$topicId"

    /** Stable composer draft key for a new topic. */
    private fun newTopicDraftKey(channelId: String): String = "thread:new:$channelId"

    private companion object {
        /**
         * Client-side ceiling. Discourse publishes no per-post attachment-count setting
         * (`config/site_settings.yml` only has trust-level `newuser_max_*` limits), so a
         * stricter server stays authoritative and its rejection is surfaced verbatim.
         */
        const val MAX_ATTACHMENTS_PER_POST = 10
    }
}

internal interface DiscoursePostTransport {
    suspend fun upload(attachment: ai.saniou.thread.domain.model.forum.PostAttachment): DiscourseUploadResponse

    /**
     * Upload with real byte progress when this transport can measure it. The default
     * falls back to [upload], so a fake/legacy transport simply emits no progress and
     * the composer keeps the honest indeterminate state.
     */
    suspend fun uploadWithProgress(
        attachment: ai.saniou.thread.domain.model.forum.PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): DiscourseUploadResponse = upload(attachment)

    suspend fun createPost(
        raw: String,
        title: String? = null,
        category: String? = null,
        topicId: String? = null,
        replyToPostNumber: Int? = null,
        draftKey: String? = null,
    ): DiscourseCreatePostResponse
}

private class ApiDiscoursePostTransport(
    private val api: DiscourseApi,
    private val streamingUploader: DiscourseStreamingUploader? = null,
) : DiscoursePostTransport {
    override suspend fun upload(
        attachment: ai.saniou.thread.domain.model.forum.PostAttachment,
    ): DiscourseUploadResponse {
        require(attachment.bytes.isNotEmpty()) { "附件不能为空" }
        require(attachment.bytes.size <= MAX_UPLOAD_BYTES) { "Discourse 附件不能超过 20 MB" }
        val parts = formData {
            append(
                key = "file",
                value = attachment.bytes,
                headers = Headers.build {
                    append(HttpHeaders.ContentType, attachment.contentType)
                    append(HttpHeaders.ContentDisposition, "filename=\"${attachment.fileName}\"")
                },
            )
        }
        return api.upload(parts = parts).dataOrThrow()
    }

    override suspend fun uploadWithProgress(
        attachment: ai.saniou.thread.domain.model.forum.PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): DiscourseUploadResponse = streamingUploader?.upload(attachment, onProgress) ?: upload(attachment)

    override suspend fun createPost(
        raw: String,
        title: String?,
        category: String?,
        topicId: String?,
        replyToPostNumber: Int?,
        draftKey: String?,
    ): DiscourseCreatePostResponse = api.createPost(
        raw = raw,
        title = title,
        category = category,
        topicId = topicId,
        replyToPostNumber = replyToPostNumber,
        draftKey = draftKey,
    ).dataOrThrow()

    private fun <T> SaniouResult<T>.dataOrThrow(): T = when (this) {
        is SaniouResult.Success -> data
        is SaniouResult.Error -> throw ex
    }

    private companion object {
        const val MAX_UPLOAD_BYTES = 20 * 1024 * 1024
    }
}

class DiscourseLoginConnector(
    private val source: DiscourseSource,
    private val credentialProvider: DiscourseCredentialProvider,
) : LoginConnector {
    override val sourceId: String = source.id
    override val strategy: LoginStrategy = source.loginStrategy

    override suspend fun login(inputs: Map<String, String>): Account {
        val apiKey = inputs.required("apiKey")
        credentialProvider.update(apiKey)
        val now = Clock.System.now()
        return Account(
            id = "$sourceId:${apiKey.hashCode()}",
            sourceId = sourceId,
            alias = inputs["alias"].orEmpty().ifBlank { source.name },
            value = apiKey,
            uid = null,
            avatar = null,
            extraData = null,
            sort = 0,
            isCurrent = true,
            lastUsedAt = now,
            createdAt = now,
        )
    }
}
