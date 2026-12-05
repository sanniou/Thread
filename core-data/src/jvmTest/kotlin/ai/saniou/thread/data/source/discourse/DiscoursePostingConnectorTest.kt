package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.UploadProgress
import kotlinx.coroutines.runBlocking
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DiscoursePostingConnectorTest {
    @Test
    fun uploadsComposerAssetBeforePublishingMarkdownReference() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        val result = connector.createReply(
            topicId = "42",
            draft = PostDraft(
                content = "正文",
                attachment = PostAttachment("diagram.png", byteArrayOf(1, 2), "image/png"),
            ),
        )

        assertEquals("42", result.topicId)
        assertEquals(listOf("upload", "post"), transport.calls)
        assertEquals("正文\n\n![diagram.png](upload://asset)", transport.lastRaw)
    }

    @Test
    fun uploadFailurePreventsPostSideEffect() = runBlocking {
        val transport = RecordingDiscoursePostTransport(failUpload = true)
        val connector = DiscoursePostingConnector("forum", transport)

        assertFailsWith<IllegalStateException> {
            connector.createReply(
                "42",
                PostDraft(attachment = PostAttachment("bad.png", byteArrayOf(1), "image/png")),
            )
        }

        assertEquals(listOf("upload"), transport.calls)
        assertTrue(transport.lastRaw.isEmpty())
    }

    @Test
    fun aPollIsRenderedAsARealDiscourseMarkdownBlock() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector(
            sourceId = "forum",
            transport = transport,
            now = { Instant.parse("2026-01-01T00:00:00Z") },
        )

        connector.createThread(
            channelId = "5",
            draft = PostDraft(
                title = "标题",
                content = "正文",
                poll = PostPollDraft(
                    question = "先做哪个？",
                    options = listOf("预览", "投票"),
                    durationDays = 7,
                ),
            ),
        )

        val raw = transport.lastRaw
        assertTrue(
            raw.contains(
                "[poll type=regular results=always public=true chartType=bar " +
                    "close=2026-01-08T00:00:00Z]",
            ),
            raw,
        )
        assertTrue(raw.contains("# 先做哪个？"), raw)
        assertTrue(raw.contains("* 预览"), raw)
        assertTrue(raw.contains("* 投票"), raw)
        assertTrue(raw.contains("[/poll]"), raw)
        assertTrue(raw.startsWith("正文"), raw)
        assertTrue(transport.lastTitle == "标题")
        assertTrue(transport.lastCategory == "5")
    }

    @Test
    fun aMultipleChoicePollUsesTypeMultipleAndOmitsCloseWhenUnlimited() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector(
            sourceId = "forum",
            transport = transport,
            now = { Instant.parse("2026-01-01T00:00:00Z") },
        )

        connector.createThread(
            channelId = "5",
            draft = PostDraft(
                title = "标题",
                content = "正文",
                poll = PostPollDraft("Q", listOf("A", "B"), multiple = true),
            ),
        )

        val raw = transport.lastRaw
        assertTrue(raw.contains("[poll type=multiple results=always public=true chartType=bar]"), raw)
        assertTrue(!raw.contains("close="), raw)
    }

    @Test
    fun repliesRejectAPollBeforeAnySideEffect() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        assertFailsWith<IllegalArgumentException> {
            connector.createReply(
                topicId = "42",
                draft = PostDraft(
                    content = "回复",
                    poll = PostPollDraft("Q", listOf("A", "B")),
                ),
            )
        }

        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun anInvalidPollIsRejectedBeforeThePostRequest() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "5",
                draft = PostDraft(
                    title = "标题",
                    content = "正文",
                    poll = PostPollDraft("Q", listOf("only one")),
                ),
            )
        }

        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun progressAwareUploadsForwardRealTransportBytes() = runBlocking {
        val transport = ProgressDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)
        val events = mutableListOf<UploadProgress>()

        connector.createThread(
            channelId = "5",
            draft = PostDraft(
                title = "标题",
                content = "正文",
                attachment = PostAttachment("big.bin", ByteArray(100) { 1 }),
            ),
            onUploadProgress = events::add,
        )

        assertEquals(
            listOf(
                UploadProgress(0, 100),
                UploadProgress(40, 100),
                UploadProgress(100, 100),
            ),
            events,
        )
        assertEquals("![big.bin](upload://asset)", transport.lastRaw.substringAfter("正文\n\n"))
    }

    @Test
    fun everyFileIsUploadedAndReferencedInOrder() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createThread(
            channelId = "5",
            draft = PostDraft(
                title = "标题",
                content = "正文",
                attachments = listOf(
                    PostAttachment("a.png", byteArrayOf(1), "image/png"),
                    PostAttachment("b.png", byteArrayOf(2), "image/png"),
                ),
            ),
        )

        assertEquals(listOf("upload", "upload", "post"), transport.calls)
        assertEquals(listOf("a.png", "b.png"), transport.uploadedNames)
        assertEquals(
            "正文\n\n![a.png](upload://asset)\n\n![b.png](upload://asset)",
            transport.lastRaw,
        )
    }

    @Test
    fun aggregateProgressCountsBytesAcrossEveryFile() = runBlocking {
        val transport = ProgressDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)
        val events = mutableListOf<UploadProgress>()

        connector.createThread(
            channelId = "5",
            draft = PostDraft(
                title = "标题",
                content = "正文",
                attachments = listOf(
                    PostAttachment("a.bin", ByteArray(100) { 1 }),
                    PostAttachment("b.bin", ByteArray(50) { 2 }),
                ),
            ),
            onUploadProgress = events::add,
        )

        // Sequential uploads report post-wide bytes: 0..100 for the first file, then
        // 100..150 for the second, never a per-file percentage reset.
        assertEquals(
            listOf(
                UploadProgress(0, 150),
                UploadProgress(40, 150),
                UploadProgress(100, 150),
                UploadProgress(100, 150),
                UploadProgress(120, 150),
                UploadProgress(150, 150),
            ),
            events,
        )
    }

    @Test
    fun moreThanTenAttachmentsAreRejectedBeforeAnyUpload() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "5",
                draft = PostDraft(
                    title = "标题",
                    content = "正文",
                    attachments = (1..11).map {
                        PostAttachment("$it.png", byteArrayOf(it.toByte()), "image/png")
                    },
                ),
            )
        }

        assertTrue(transport.calls.isEmpty())
    }

    /**
     * A reply carries the quoted floor and the stable composer draft key; Discourse threads by
     * `reply_to_post_number` and only advances `DraftSequence` when `draft_key` is present.
     */
    @Test
    fun aReplySendsTheQuotedFloorAndTheStableDraftKey() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createReply(
            topicId = "42",
            draft = PostDraft(content = "回复", quotePostId = "102", quotePostFloor = 7L),
        )

        assertEquals(7, transport.lastReplyToPostNumber)
        assertEquals("thread:forum:42", transport.lastDraftKey)
        assertEquals("42", transport.lastTopicId)
    }

    /** A new topic has no floor to answer and uses its own channel-scoped draft key. */
    @Test
    fun aNewTopicSendsNoReplyFloorAndTheChannelDraftKey() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createThread(
            channelId = "5",
            draft = PostDraft(title = "标题", content = "正文", quotePostId = "102", quotePostFloor = 7L),
        )

        assertEquals(null, transport.lastReplyToPostNumber)
        assertEquals("thread:new:5", transport.lastDraftKey)
        assertEquals(null, transport.lastTopicId)
    }

    /** A moderated site answers `{action:"enqueued"}`: no ids exist, so the result says so. */
    @Test
    fun anEnqueuedPostReportsPendingModerationInsteadOfFailing() = runBlocking {
        val transport = RecordingDiscoursePostTransport(enqueued = true)
        val connector = DiscoursePostingConnector("forum", transport)

        val result = connector.createReply("42", PostDraft(content = "回复"))

        assertEquals("等待审核", result.message)
        assertEquals(null, result.postId)
        assertEquals(null, result.topicId)
        assertEquals("forum", result.sourceId)
    }

    @Test
    fun aFailedFileNamesItselfAndStopsThePost() = runBlocking {
        val transport = RecordingDiscoursePostTransport(failOnFileName = "b.png")
        val connector = DiscoursePostingConnector("forum", transport)

        val error = assertFailsWith<IllegalStateException> {
            connector.createReply(
                "42",
                PostDraft(
                    content = "回复",
                    attachments = listOf(
                        PostAttachment("a.png", byteArrayOf(1), "image/png"),
                        PostAttachment("b.png", byteArrayOf(2), "image/png"),
                    ),
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("b.png"), error.message.orEmpty())
        assertEquals(listOf("upload", "upload"), transport.calls)
        assertTrue(transport.lastRaw.isEmpty())
    }
}

private class ProgressDiscoursePostTransport : DiscoursePostTransport {
    var lastRaw: String = ""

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
    ): DiscourseCreatePostResponse {
        lastRaw = raw
        return DiscourseCreatePostResponse(id = 9, topicId = 8, postNumber = 2)
    }
}

private class RecordingDiscoursePostTransport(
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
    ): DiscourseCreatePostResponse {
        calls += "post"
        lastRaw = raw
        lastTitle = title
        lastCategory = category
        lastTopicId = topicId
        lastReplyToPostNumber = replyToPostNumber
        lastDraftKey = draftKey
        return DiscourseCreatePostResponse(
            id = 9,
            topicId = topicId?.toLong() ?: 8,
            postNumber = 2,
            action = "enqueued".takeIf { enqueued },
            pendingCount = if (enqueued) 2 else null,
        )
    }
}
