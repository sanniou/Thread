package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.repository.FakeNmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.LastPost
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.network.SaniouResult
import io.ktor.http.content.PartData
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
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
    fun tagsAreRejectedBeforeAnyRequest() = runBlocking {
        val api = FakeNmbXdApi()
        val connector = NmbPostingConnector(api)

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "1",
                draft = PostDraft(content = "正文", tags = listOf("Kotlin")),
            )
        }

        assertTrue(error.message.orEmpty().contains("不支持话题标签"), error.message.orEmpty())
        assertTrue(api.postThreadCalls.isEmpty(), "a tag the wire cannot carry must not be dropped")
    }

    @Test
    fun oneLegacyAttachmentStillPostsAsTheSingleImagePart() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { SUCCESS_PAGE })
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(
            channelId = "1",
            draft = PostDraft(
                content = "正文",
                attachment = PostAttachment("a.png", byteArrayOf(1), "image/png"),
            ),
        )

        assertEquals("nmb", result.sourceId)
        val parts = api.postThreadCalls.single()
        assertEquals("1", parts.formField("fid"))
        assertEquals("正文", parts.formField("content"))
        assertEquals(1, parts.filterIsInstance<PartData.BinaryItem>().size)
        assertTrue(parts.binaryPartName("image"))
    }

    @Test
    fun aThreadPostAlwaysSendsNameTitleAndWaterEvenWhenWaterIsOff() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { SUCCESS_PAGE })
        val connector = NmbPostingConnector(api)

        connector.createThread(
            channelId = "4",
            draft = PostDraft(content = "正文", name = "无名氏", title = "串标题", water = false),
        )

        val parts = api.postThreadCalls.single()
        assertEquals("4", parts.formField("fid"))
        assertEquals("无名氏", parts.formField("name"))
        assertEquals("串标题", parts.formField("title"))
        // 参考实现始终发送 "1"/"0"：省略字段和发送 "0" 在 PHP 里语义不同，
        // 省略会让服务端按自己的默认值决定水印。
        assertEquals("0", parts.formField("water"))
        assertNull(parts.formField("image"), "a draft without a file must not send an empty image part")
    }

    @Test
    fun waterIsSentAsOneWhenRequested() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { SUCCESS_PAGE })
        val connector = NmbPostingConnector(api)

        connector.createThread(channelId = "4", draft = PostDraft(content = "正文", water = true))

        assertEquals("1", api.postThreadCalls.single().formField("water"))
    }

    @Test
    fun aReplyPostSendsRestoInsteadOfFid() = runBlocking {
        val api = FakeNmbXdApi(onPostReply = { SUCCESS_PAGE })
        val connector = NmbPostingConnector(api)

        connector.createReply(topicId = "1001", draft = PostDraft(content = "回复内容"))

        val parts = api.postReplyCalls.single()
        assertEquals("1001", parts.formField("resto"))
        assertEquals("回复内容", parts.formField("content"))
        assertNull(parts.formField("fid"))
    }

    @Test
    fun aSuccessMarkerIsReportedAsSuccessWithoutAMessage() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { SUCCESS_PAGE })
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertNull(result.message)
    }

    @Test
    fun aPageWithoutASuccessMarkerIsReportedAsAnErrorWithTheServerText() = runBlocking {
        val api = FakeNmbXdApi(
            onPostThread = { """<html><body><p class="error">发串失败，请稍后再试</p></body></html>""" },
        )
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertEquals("发串失败，请稍后再试", result.message)
    }

    @Test
    fun aProxyOrLoginPageIsNeverReportedAsSuccess() = runBlocking {
        // 502 / 登录 / 代理页都是 200 + 一段和发串无关的 HTML：没有 .success 也没有 .error。
        val api = FakeNmbXdApi(onPostThread = { "<html><body>502 Bad Gateway</body></html>" })
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertEquals("未知错误", result.message)
    }

    @Test
    fun getLastPostFillsTheNewTopicIdForANewThread() = runBlocking {
        val api = FakeNmbXdApi(
            onPostThread = { SUCCESS_PAGE },
            onLastPost = { SaniouResult.Success(lastPost(id = 5001, resto = 0)) },
        )
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertEquals("5001", result.topicId)
        assertEquals("5001", result.postId)
        assertNull(result.message)
    }

    @Test
    fun getLastPostFillsTheParentTopicIdForAReply() = runBlocking {
        val api = FakeNmbXdApi(
            onPostReply = { SUCCESS_PAGE },
            onLastPost = { SaniouResult.Success(lastPost(id = 5002, resto = 1001)) },
        )
        val connector = NmbPostingConnector(api)

        val result = connector.createReply(topicId = "1001", draft = PostDraft(content = "回复内容"))

        assertEquals("1001", result.topicId)
        assertEquals("5002", result.postId)
        assertNull(result.message)
    }

    @Test
    fun aFailedGetLastPostNeverFailsAnAlreadySuccessfulPost() = runBlocking {
        val api = FakeNmbXdApi(
            onPostThread = { SUCCESS_PAGE },
            // 实测：`getLastPost` 只在 3 秒内有效，之后返回 `[]`（反序列化失败 → Error/异常）。
            onLastPost = { throw IllegalStateException("Expected start of the object '{', but had '['") },
        )
        val connector = NmbPostingConnector(api)

        val result = connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertEquals(1, api.lastPostCalls)
        assertNull(result.message, "the post itself succeeded; only the id lookup failed")
        assertNull(result.topicId)
        assertNull(result.postId)
    }

    @Test
    fun aFailedPostDoesNotAskForTheLastPost() = runBlocking {
        val api = FakeNmbXdApi(onPostThread = { """<p class="error">饼干无效</p>""" })
        val connector = NmbPostingConnector(api)

        connector.createThread(channelId = "4", draft = PostDraft(content = "正文"))

        assertEquals(0, api.lastPostCalls, "there is no new post to look up")
    }

    private fun lastPost(id: Long, resto: Long) = LastPost(
        id = id,
        resto = resto,
        now = "2026-01-02(五)03:04:05",
        userHash = "po-hash",
        name = "无名氏",
        email = "",
        title = "无标题",
        content = "正文",
        sage = 0,
        admin = 0,
    )

    private companion object {
        // 实测网页用 `.success` 元素表示成功（lightdao 用 `querySelector('.success')`）；
        // `alert-success` 这类 Bootstrap 类名不算。
        const val SUCCESS_PAGE =
            """<html><body><div class="success">发串成功</div></body></html>"""
    }
}

/** Text value of a form part by its `name` parameter. */
private fun List<PartData>.formField(name: String): String? =
    filterIsInstance<PartData.FormItem>()
        .firstOrNull { it.name == name }
        ?.value

/** True when a binary part is sent under the given form name (i.e. it carries a filename). */
private fun List<PartData>.binaryPartName(name: String): Boolean =
    filterIsInstance<PartData.BinaryItem>().any {
        it.name == name &&
            it.headers[io.ktor.http.HttpHeaders.ContentDisposition].orEmpty().contains("filename=")
    }
