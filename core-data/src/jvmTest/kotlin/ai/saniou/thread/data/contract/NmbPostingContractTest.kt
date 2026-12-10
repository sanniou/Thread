package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.nmb.NmbPostingConnector
import ai.saniou.thread.data.source.nmb.nmbPostBody
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pins the actual wire shape of NMB posting.
 *
 * The previous implementation declared `@Part("") parts: List<PartData>`, which Ktorfit serializes
 * as `parts?.filterNotNull()?.forEach { append("", "${it}") }` — every part became an *empty-named*
 * text field, so `name`, `title`, `water` and the image never reached the server. These tests decode
 * the recorded multipart body instead of trusting the connector's own bookkeeping.
 */
class NmbPostingContractTest {

    @Test
    fun postThreadSendsEveryFieldUnderItsOwnNameAndTheImageWithAFilename() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/home/forum/doPostThread.html",
                status = 200,
                body = SUCCESS_PAGE,
                contentType = ContentType.Text.Html,
            ),
            baseUrl = "https://www.nmbxd1.com/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()
            NmbPostingConnector(api).createThread(
                channelId = "4",
                draft = PostDraft(
                    content = "正文内容",
                    name = "无名氏",
                    title = "串标题",
                    water = true,
                    attachment = PostAttachment("a.png", byteArrayOf(1, 2, 3), "image/png"),
                ),
            )

            val request = contract.harness.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/home/forum/doPostThread.html", request.path)
            assertTrue(
                request.bodyContentType.orEmpty().startsWith("multipart/form-data"),
                "expected a real multipart body, got ${request.bodyContentType}",
            )

            val parts = request.multipartParts()
            assertEquals("4", parts["fid"]?.decodeToString())
            assertEquals("正文内容", parts["content"]?.decodeToString())
            assertEquals("无名氏", parts["name"]?.decodeToString())
            assertEquals("串标题", parts["title"]?.decodeToString())
            assertEquals("1", parts["water"]?.decodeToString())
            val image = assertNotNull(parts["image"], "the image must be a part named 'image'")
            assertEquals(byteArrayOf(1, 2, 3).toList(), image.toList())

            // The old bug: every part landed on the empty name, and the named parts vanished.
            assertFalse(parts.containsKey(""), "no part may be sent under an empty form name")
            assertEquals(0, request.multipartUnnamedPartCount(), "every part must be named")
            assertTrue(
                request.bodyText.contains("filename=\"a.png\""),
                "the image part must carry a filename so the server treats it as an upload",
            )
        }
    }

    @Test
    fun postReplySendsRestoAndNoFid() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/home/forum/doReplyThread.html",
                status = 200,
                body = SUCCESS_PAGE,
                contentType = ContentType.Text.Html,
            ),
            baseUrl = "https://www.nmbxd1.com/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()
            NmbPostingConnector(api).createReply(
                topicId = "1001",
                draft = PostDraft(content = "回复内容", name = "无名氏", water = false),
            )

            val parts = contract.harness.requests.single().multipartParts()
            assertEquals("1001", parts["resto"]?.decodeToString())
            assertEquals("回复内容", parts["content"]?.decodeToString())
            assertEquals("0", parts["water"]?.decodeToString())
            assertFalse(parts.containsKey("fid"), "a reply is addressed by resto, not fid")
            assertFalse(parts.containsKey(""), "no part may be sent under an empty form name")
        }
    }

    /**
     * A targeted reply: the protocol has no “answer that post” field, and the reference expresses
     * it with the `>>No.<id>` quote markup in the body, so the connector sends the same prefix
     * instead of quietly turning the answer into a top-level reply.
     */
    @Test
    fun aTargetedReplyQuotesItsTargetInTheBody() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/home/forum/doReplyThread.html",
                status = 200,
                body = SUCCESS_PAGE,
                contentType = ContentType.Text.Html,
            ),
            baseUrl = "https://www.nmbxd1.com/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()
            NmbPostingConnector(api).createReply(
                topicId = "1001",
                draft = PostDraft(content = "回复内容", quotePostId = "12345"),
            )

            val parts = contract.harness.requests.single().multipartParts()
            assertEquals("1001", parts["resto"]?.decodeToString())
            assertEquals(">>No.12345\n回复内容", parts["content"]?.decodeToString())
        }
    }

    /** A楼中楼 target has no field on this protocol: refuse rather than post it top-level. */
    @Test
    fun aSubReplyTargetIsRefusedBeforeTheRequest() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/home/forum/doReplyThread.html",
                status = 200,
                body = SUCCESS_PAGE,
                contentType = ContentType.Text.Html,
            ),
            baseUrl = "https://www.nmbxd1.com/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val error = assertFailsWith<IllegalArgumentException> {
                NmbPostingConnector(api).createReply(
                    topicId = "1001",
                    draft = PostDraft(content = "回复内容", subPostId = "777"),
                )
            }

            assertTrue(error.message.orEmpty().contains("没有楼中楼"), error.message.orEmpty())
            assertTrue(contract.harness.requests.isEmpty(), "nothing may be posted")
        }
    }

    @Test
    fun aSuccessPageIsNotReportedAsAnErrorAfterDeserialization() = runTest {
        // Regression guard for the string converter: the HTML body must arrive intact, otherwise
        // the `.success` marker could be mangled by the old drop(1)/dropLast(1) truncation.
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/home/forum/doPostThread.html",
                status = 200,
                body = SUCCESS_PAGE,
                contentType = ContentType.Text.Html,
            ),
            baseUrl = "https://www.nmbxd1.com/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()
            val html = api.postThread(
                nmbPostBody(
                    fields = listOf("fid" to "4", "content" to "正文"),
                    draft = PostDraft(content = "正文"),
                    file = null,
                )
            )

            assertEquals(SUCCESS_PAGE, html)
        }
    }

    private companion object {
        const val SUCCESS_PAGE =
            """<html><body><div class="success">发串成功</div></body></html>"""
    }
}
