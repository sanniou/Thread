package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress

internal class ProgressDiscoursePostTransport : DiscoursePostTransport {
    var lastRaw: String = ""
    var lastWhisper: Boolean = false

    override suspend fun upload(attachment: PostAttachment): DiscourseUploadResponse =
        error("the progress-aware path must be used")

    override suspend fun uploadWithProgress(
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): DiscourseUploadResponse {
        val total = attachment.bytes.size.toLong()
        onProgress(UploadProgress(0, total))
        onProgress(UploadProgress(total * 4 / 10, total))
        onProgress(UploadProgress(total, total))
        return DiscourseUploadResponse(
            id = 7,
            url = "/uploads/asset.png",
            shortUrl = "upload://asset",
            originalFilename = attachment.fileName,
        )
    }

    override suspend fun createPost(
        raw: String,
        title: String?,
        category: String?,
        topicId: String?,
        replyToPostNumber: Int?,
        draftKey: String?,
        tags: List<String>,
        whisper: Boolean,
    ): DiscourseCreatePostResponse {
        lastRaw = raw
        lastWhisper = whisper
        return DiscourseCreatePostResponse(id = 9, topicId = 8, postNumber = 2)
    }
}

internal class RecordingDiscoursePostTransport(
    private val failUpload: Boolean = false,
    private val failOnFileName: String? = null,
    private val enqueued: Boolean = false,
) : DiscoursePostTransport {
    val calls = mutableListOf<String>()
    val uploadedNames = mutableListOf<String>()
    var lastRaw = ""
    var lastTitle: String? = null
    var lastCategory: String? = null
    var lastTopicId: String? = null
    var lastReplyToPostNumber: Int? = null
    var lastDraftKey: String? = null
    var lastTags: List<String> = emptyList()
    var lastWhisper: Boolean = false

    override suspend fun upload(attachment: PostAttachment): DiscourseUploadResponse {
        calls += "upload"
        if (failUpload) error("upload failed")
        if (attachment.fileName == failOnFileName) error("upload failed")
        uploadedNames += attachment.fileName
        return DiscourseUploadResponse(
            id = 7,
            url = "/uploads/asset.png",
            shortUrl = "upload://asset",
            originalFilename = attachment.fileName,
        )
    }

    override suspend fun createPost(
        raw: String,
        title: String?,
        category: String?,
        topicId: String?,
        replyToPostNumber: Int?,
        draftKey: String?,
        tags: List<String>,
        whisper: Boolean,
    ): DiscourseCreatePostResponse {
        calls += "post"
        lastRaw = raw
        lastTitle = title
        lastCategory = category
        lastTopicId = topicId
        lastReplyToPostNumber = replyToPostNumber
        lastDraftKey = draftKey
        lastTags = tags
        lastWhisper = whisper
        return DiscourseCreatePostResponse(
            id = 9,
            topicId = topicId?.toLong() ?: 8,
            postNumber = 2,
            action = "enqueued".takeIf { enqueued },
            pendingCount = if (enqueued) 2 else null,
        )
    }
}
