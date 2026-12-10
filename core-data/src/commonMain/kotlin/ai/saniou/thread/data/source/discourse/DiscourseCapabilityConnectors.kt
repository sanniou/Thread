package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.nmb.required
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.CredentialCheck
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
        // Discourse refuses a whisper first post, so a stale flag must never reach a new topic.
        require(!draft.whisper) { "Discourse 主题首楼不能是悄悄话" }
        return transport.createPost(
            raw = raw,
            title = title,
            category = channelId,
            draftKey = newTopicDraftKey(channelId),
            tags = draft.tags,
        ).toPostResult()
    }

    override suspend fun createReply(topicId: String, draft: PostDraft): PostResult =
        createReply(topicId, draft) { }

    override suspend fun createReply(
        topicId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        // Discourse accepts `[poll]` in a reply as well; the capability is the source's,
        // not the surface's. The composer only offers the builder where it is declared.
        require(draft.tags.isEmpty()) { "回复不能带标签" }
        // Discourse has no 楼中楼: a nested target is not a floor and cannot be threaded here.
        require(draft.subPostId == null) {
            "Discourse 没有楼中楼，无法把回复挂到 ${draft.subPostId} 上"
        }
        // A reply target is a post, and Discourse threads by that post's floor — never by id.
        // A target the loaded thread could not give a floor to (a post outside the window) must
        // fail instead of being posted unanchored: that would publish a reply that is not an
        // answer to the post the reader clicked.
        val target = draft.quotePostId?.takeIf(String::isNotBlank)
        if (target != null && !isOriginalPost(topicId, target) && draft.quotePostFloor == null) {
            throw IllegalStateException(
                "Discourse 无法把回复挂到 #$target 下：本地主题没有它的楼层号，请打开该楼层后再回复",
            )
        }
        val raw = prepareRaw(draft, onUploadProgress)
        require(raw.isNotBlank()) { "回复内容和附件不能同时为空" }
        return transport.createPost(
            raw = raw,
            topicId = topicId,
            // Answering the original post is a reply to the thread, so it carries no floor.
            replyToPostNumber = draft.quotePostFloor?.toInt(),
            draftKey = replyDraftKey(topicId),
            whisper = draft.whisper,
        ).toPostResult()
    }

    /** Original-post rows use `"op-<topicId>"`, so both spellings mean the thread starter. */
    private fun isOriginalPost(topicId: String, postId: String): Boolean =
        postId == topicId || postId == "op-$topicId"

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
                // The upload endpoint accepts audio/video too; Discourse's composer embeds
                // them with an explicit media marker so the server renders a player instead
                // of a broken image. Images keep the plain image form.
                val marker = when {
                    file.contentType.startsWith("video/") -> "|video"
                    file.contentType.startsWith("audio/") -> "|audio"
                    else -> ""
                }
                add("![$label$marker](${asset.shortUrl ?: asset.url})")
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
    private fun replyDraftKey(topicId: String): String =
        ai.saniou.thread.data.source.discourse.replyDraftKey(sourceId, topicId)

    /** Stable composer draft key for a new topic. */
    private fun newTopicDraftKey(channelId: String): String =
        ai.saniou.thread.data.source.discourse.newTopicDraftKey(channelId)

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
        tags: List<String> = emptyList(),
        /** `whisper=true` only reaches a staff reply; the server enforces the permission. */
        whisper: Boolean = false,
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
        tags: List<String>,
        whisper: Boolean,
    ): DiscourseCreatePostResponse = api.createPost(
        raw = raw,
        title = title,
        category = category,
        topicId = topicId,
        replyToPostNumber = replyToPostNumber,
        draftKey = draftKey,
        tags = tags,
        whisper = whisper.takeIf { it },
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
    private val api: DiscourseApi,
    private val baseUrl: String = "",
) : LoginConnector {
    override val sourceId: String = source.id
    override val strategy: LoginStrategy = source.loginStrategy

    override suspend fun login(inputs: Map<String, String>): Account {
        val apiKey = inputs.required("apiKey").trim()
        // The key has to be installed before the probe, otherwise the request goes out with the
        // previous account's key (or none) and a wrong key would look valid.
        val previous = credentialProvider.apiKey
        credentialProvider.update(apiKey)
        val session = try {
            when (val probe = api.getCurrentSession()) {
                is SaniouResult.Success -> probe.data
                is SaniouResult.Error -> throw IllegalStateException(
                    "无法校验 API Key：${probe.ex.message ?: "站点未返回内容"}",
                    probe.ex,
                )
            }
        } catch (error: Throwable) {
            credentialProvider.restore(previous)
            throw error
        }
        // `session/current.json` answers with a null `current_user` when the key is not accepted
        // (or when the key is anonymous-only). Storing it anyway would show 登录成功 and then fail
        // on the next real action, which is the failure mode this probe removes.
        val user = session.currentUser?.takeIf { it.username.isNotBlank() }
            ?: run {
                credentialProvider.restore(previous)
                throw IllegalArgumentException("API Key 无效或已失效，请重新生成")
            }
        val now = Clock.System.now()
        return Account(
            id = "$sourceId:${apiKey.hashCode()}",
            sourceId = sourceId,
            alias = inputs["alias"].orEmpty().ifBlank { user.name?.trim().orEmpty() }
                .ifBlank { user.username },
            value = apiKey,
            uid = user.id.takeIf { it.isNotBlank() } ?: user.username,
            avatar = user.avatarTemplate?.replace("{size}", "96")
                ?.resolveDiscourseUrl(baseUrl),
            extraData = null,
            sort = 0,
            isCurrent = true,
            lastUsedAt = now,
            createdAt = now,
        )
    }

    /**
     * Re-checks the stored key through `session/current.json` without changing what is stored.
     *
     * The key has to be presented for the probe, so the provider is swapped for the duration of
     * one request and put back in a `finally`: verification must never leave a different key
     * installed than the one the account holds. A `null current_user` is the server's refusal;
     * a transport error is rethrown so the caller does not mark a working account expired.
     */
    override suspend fun verify(account: Account): CredentialCheck {
        if (account.sourceId != sourceId) {
            return CredentialCheck.Rejected("该凭据不属于 $sourceId")
        }
        if (account.value.isBlank()) {
            return CredentialCheck.Rejected("API Key 为空，请重新生成")
        }
        val previous = credentialProvider.apiKey
        credentialProvider.update(account.value)
        val session = try {
            when (val probe = api.getCurrentSession()) {
                is SaniouResult.Success -> probe.data
                is SaniouResult.Error -> throw IllegalStateException(
                    "无法校验 API Key：${probe.ex.message ?: "站点未返回内容"}",
                    probe.ex,
                )
            }
        } finally {
            credentialProvider.restore(previous)
        }
        val user = session.currentUser?.takeIf { it.username.isNotBlank() }
            ?: return CredentialCheck.Rejected("API Key 无效或已失效，请重新生成")
        return CredentialCheck.Valid
    }

    /** The route exists and is authenticated by the key itself, so revoke is always available. */
    override val supportsRevoke: Boolean = true

    /**
     * Revokes the stored key on the site (`POST /user-api-key/revoke`).
     *
     * Presented for the account being revoked, like [verify]: the key is installed for one
     * request and the previous value is restored in a `finally`, so a failed revoke cannot leave
     * the app authenticating with a key it does not store.
     */
    override suspend fun revoke(account: Account): Result<Unit> {
        if (account.sourceId != sourceId) {
            return Result.failure(IllegalArgumentException("该凭据不属于 $sourceId"))
        }
        if (!supportsRevoke) {
            return Result.failure(UnsupportedOperationException("该来源不支持注销凭据"))
        }
        val previous = credentialProvider.apiKey
        credentialProvider.update(account.value)
        return try {
            when (val response = api.revokeUserApiKey()) {
                is SaniouResult.Success -> Result.success(Unit)
                is SaniouResult.Error -> Result.failure(
                    IllegalStateException(
                        "站点未确认注销：${response.ex.message ?: "未返回内容"}",
                        response.ex,
                    ),
                )
            }
        } finally {
            credentialProvider.restore(previous)
        }
    }
}
