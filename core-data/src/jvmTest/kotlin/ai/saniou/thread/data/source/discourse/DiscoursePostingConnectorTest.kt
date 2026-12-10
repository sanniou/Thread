package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreatePostResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PollChartType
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
    fun aWhisperReplyCarriesWhisperAndANewTopicRefusesIt() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createReply(
            topicId = "42",
            draft = PostDraft(content = "内部备注", whisper = true),
        )
        assertTrue(transport.lastWhisper, "a staff whisper must reach the wire as whisper=true")

        assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "5",
                draft = PostDraft(title = "标题", content = "正文", whisper = true),
            )
        }
        assertEquals(listOf("post"), transport.calls, "the refused topic must not be sent")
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
    fun repliesCarryThePollBlockInTheSameRawPost() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        val result = connector.createReply(
            topicId = "42",
            draft = PostDraft(
                content = "回复",
                poll = PostPollDraft("Q", listOf("A", "B")),
            ),
        )

        // Discourse polls live in the post's Markdown, so a reply poll is one post request
        // with the poll block appended — not a second endpoint.
        assertEquals(listOf("post"), transport.calls)
        assertEquals("42", result.topicId)
        assertTrue(transport.lastRaw.startsWith("回复"), transport.lastRaw)
        assertTrue(transport.lastRaw.contains("[poll type=regular results=always public=true chartType=bar]"), transport.lastRaw)
        assertTrue(transport.lastRaw.contains("# Q"), transport.lastRaw)
        assertTrue(transport.lastRaw.contains("[/poll]"), transport.lastRaw)
    }

    @Test
    fun aBoundedPollEmitsMinMaxChartAndTheComputedCloseDate() = runBlocking {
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
                    question = "Q",
                    options = listOf("A", "B", "C"),
                    multiple = true,
                    minSelections = 1,
                    maxSelections = 2,
                    chartType = PollChartType.Pie,
                    durationDays = 3,
                ),
            ),
        )

        val raw = transport.lastRaw
        assertTrue(raw.contains("type=multiple"), raw)
        assertTrue(raw.contains("min=1"), raw)
        assertTrue(raw.contains("max=2"), raw)
        assertTrue(raw.contains("chartType=pie"), raw)
        assertTrue(raw.contains("close=2026-01-04T00:00:00Z"), raw)
    }

    @Test
    fun videoAndAudioUploadsUseDiscourseMediaMarkers() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createReply(
            topicId = "42",
            draft = PostDraft(
                content = "看视频",
                attachments = listOf(
                    PostAttachment("clip.mp4", byteArrayOf(1), "video/mp4"),
                    PostAttachment("voice.m4a", byteArrayOf(2), "audio/mp4"),
                ),
            ),
        )

        val raw = transport.lastRaw
        assertTrue(raw.contains("![clip.mp4|video](upload://asset)"), raw)
        assertTrue(raw.contains("![voice.m4a|audio](upload://asset)"), raw)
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

    /**
     * Discourse threads by floor, so a target the loaded thread gave no floor to has nowhere to
     * hang: posting it anyway would publish a reply that is not an answer to the post clicked.
     */
    @Test
    fun anUnresolvableReplyTargetFailsInsteadOfPostingUnthreaded() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        val error = assertFailsWith<IllegalStateException> {
            connector.createReply(
                topicId = "42",
                draft = PostDraft(content = "回复", quotePostId = "999"),
            )
        }

        assertTrue(error.message.orEmpty().contains("#999"), error.message.orEmpty())
        assertTrue(transport.calls.isEmpty(), transport.calls.toString())
    }

    /** Answering the original post is a reply to the thread, so it carries no floor. */
    @Test
    fun answeringTheOriginalPostPostsWithoutAReplyFloor() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createReply(
            topicId = "42",
            draft = PostDraft(content = "回复", quotePostId = "op-42"),
        )

        assertEquals(null, transport.lastReplyToPostNumber)
        assertEquals(listOf("post"), transport.calls)
    }

    /** Discourse has no 楼中楼; a nested target cannot be expressed and must not be dropped. */
    @Test
    fun aNestedReplyTargetIsRefusedInsteadOfBecomingATopLevelReply() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createReply(
                topicId = "42",
                draft = PostDraft(
                    content = "回复",
                    quotePostId = "102",
                    quotePostFloor = 7L,
                    subPostId = "103",
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("没有楼中楼"), error.message.orEmpty())
        assertTrue(transport.calls.isEmpty(), transport.calls.toString())
    }

    /** A new topic has no floor to answer and uses its own channel-scoped draft key. */
    @Test
    fun aNewTopicSendsItsTagsAndARepliesTagsAreRejected() = runBlocking {
        val transport = RecordingDiscoursePostTransport()
        val connector = DiscoursePostingConnector("forum", transport)

        connector.createThread(
            channelId = "5",
            draft = PostDraft(title = "标题", content = "正文", tags = listOf("Kotlin", "中文")),
        )

        assertEquals(listOf("Kotlin", "中文"), transport.lastTags)

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createReply(
                topicId = "42",
                draft = PostDraft(content = "回复", tags = listOf("Kotlin")),
            )
        }
        assertTrue(error.message.orEmpty().contains("回复不能带标签"), error.message.orEmpty())
    }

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
