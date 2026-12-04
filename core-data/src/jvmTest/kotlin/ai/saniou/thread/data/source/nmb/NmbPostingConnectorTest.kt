package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.repository.FakeNmbXdApi
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NmbPostingConnectorTest {
    @Test
    fun aSecondAttachmentIsRejectedBeforeAnyRequest() = runBlocking {
        val api = FakeNmbXdApi()
        val connector = NmbPostingConnector(api)

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "1",
                draft = PostDraft(
                    content = "正文",
                    attachments = listOf(
                        PostAttachment("a.png", byteArrayOf(1), "image/png"),
                        PostAttachment("b.png", byteArrayOf(2), "image/png"),
                    ),
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("只能附带 1 个附件"), error.message.orEmpty())
        assertTrue(api.postThreadCalls.isEmpty(), "nothing may be posted when a file would be dropped")
    }

    @Test
    fun oneLegacyAttachmentStillPostsAsTheSingleImagePart() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { _, _, _ -> "订阅成功" })
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(
            channelId = "1",
            draft = PostDraft(
                content = "正文",
                attachment = PostAttachment("a.png", byteArrayOf(1), "image/png"),
            ),
        )

        assertEquals("nmb", result.sourceId)
        assertEquals(listOf(1 to "正文"), api.postThreadCalls)
        assertEquals(1, api.lastPostParts.size)
        assertEquals(1, api.lastPostParts.size)
    }
}
