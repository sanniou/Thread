package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.toDomain
import ai.saniou.thread.data.source.nmb.remote.dto.Feed
import ai.saniou.thread.data.source.nmb.remote.dto.ForumCategory
import ai.saniou.thread.data.source.nmb.remote.dto.ForumThread
import ai.saniou.thread.data.source.nmb.remote.dto.Thread
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Contract tests for the NMB JSON API. NMB wraps every response in [SaniouResult], so these
 * tests also pin the shared status/deserialization error mapping.
 */
class NmbXdContractTest {

    @Test
    fun mainFeedAndThreadEndpointsSendIdPageQuery() = runTest {
        ktorfitContract(
            FixtureExchange(HttpMethod.Get, "/api/getForumList", 200, "nmb/forum-list.json"),
            FixtureExchange(HttpMethod.Get, "/api/showf", 200, "nmb/forum-threads.json"),
            FixtureExchange(HttpMethod.Get, "/api/thread", 200, "nmb/thread.json"),
            FixtureExchange(HttpMethod.Get, "/api/feed", 200, "nmb/feed.json"),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val categories = assertIs<SaniouResult.Success<List<ForumCategory>>>(
                api.getForumList(),
            ).data
            assertEquals(1, categories.size)
            assertEquals(1L, categories.single().id)
            assertEquals("综合", categories.single().name)
            assertEquals(4L, categories.single().forums.single().id)
            assertEquals("综合版", categories.single().forums.single().name)
            assertEquals(120L, categories.single().forums.single().threadCount)

            val threads = assertIs<SaniouResult.Success<List<ForumThread>>>(
                api.showf(id = 4, page = 2),
            ).data
            assertEquals(1, threads.size)
            assertEquals(1001L, threads.single().id)
            assertEquals(4L, threads.single().fid)
            assertEquals(3L, threads.single().replyCount)
            assertEquals(2L, threads.single().remainingCount)
            assertEquals("po-hash", threads.single().userHash)

            val thread = assertIs<SaniouResult.Success<Thread>>(
                api.thread(id = 1001, page = 1),
            ).data
            assertEquals(1001L, thread.id)
            assertEquals("串标题", thread.title)
            assertEquals(1, thread.replies.size)
            assertEquals(1002L, thread.replies.single().id)
            assertEquals("回复内容", thread.replies.single().content)

            val feed = assertIs<SaniouResult.Success<List<Feed>>>(
                api.feed(uuid = "sub-1", page = 3),
            ).data
            assertEquals(1, feed.size)
            assertEquals(2001L, feed.single().id)
            assertEquals(2L, feed.single().replyCount)
            assertEquals("订阅串", feed.single().title)

            val (listRequest, showfRequest, threadRequest, feedRequest) = contract.harness.requests
            assertEquals("GET", listRequest.method)
            assertEquals("/api/getForumList", listRequest.path)
            assertEquals("", listRequest.query)

            assertEquals("/api/showf", showfRequest.path)
            assertEquals("id=4&page=2", showfRequest.query)

            assertEquals("/api/thread", threadRequest.path)
            assertEquals("id=1001&page=1", threadRequest.query)

            assertEquals("/api/feed", feedRequest.path)
            assertEquals("uuid=sub-1&page=3", feedRequest.query)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun anEmptyFeedBodyIsAnEmptySuccessInsteadOfADeserializationError() = runTest {
        ktorfitContract(
            FixtureExchange(method = HttpMethod.Get, path = "/api/feed", status = 200, body = ""),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val feed = assertIs<SaniouResult.Success<List<Feed>>>(
                api.feed(uuid = "sub-1", page = 1),
            ).data

            assertTrue(feed.isEmpty())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aReplyWithoutTitleOrSageOrHideDeserializesWithServerDefaults() = runTest {
        // 实测：部分回复不带 title / sage / Hide。缺一个字段就让整页反序列化失败（丢整页数据）。
        val body = """{"id":1001,"fid":4,"ReplyCount":1,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
            """"title":"串标题","content":"PO 内容","sage":0,"admin":0,""" +
            """"Replies":[{"id":1002,"user_hash":"reply-hash","admin":0,""" +
            """"now":"2026-01-02(五)03:05:00","content":"回复内容","img":"","ext":"","name":"无名氏"}]}"""
        ktorfitContract(
            FixtureExchange(method = HttpMethod.Get, path = "/api/thread", status = 200, body = body),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val thread = assertIs<SaniouResult.Success<Thread>>(api.thread(id = 1001, page = 1)).data
            val reply = thread.replies.single()
            assertEquals("无标题", reply.title)
            assertEquals(0L, reply.sage)
            assertEquals(0L, reply.hide)
            assertEquals(0L, thread.hide)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aFeedWithoutAdminDeserializesWithZero() = runTest {
        val body = """[{"id":2001,"user_id":"u1","fid":4,"reply_count":2,"recent_replies":"[1002]",""" +
            """"img":"","ext":"","now":"2026-01-02(五)03:04:05","user_hash":"po-hash",""" +
            """"name":"无名氏","email":"","title":"订阅串","content":"订阅内容","sage":0,"po":"1"}]"""
        ktorfitContract(
            FixtureExchange(method = HttpMethod.Get, path = "/api/feed", status = 200, body = body),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val feed = assertIs<SaniouResult.Success<List<Feed>>>(api.feed(uuid = "sub-1", page = 1)).data
            assertEquals(0L, feed.single().admin)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aReplySageRaisesTheThreadLevelSageTag() = runTest {
        val body = """{"id":1001,"fid":4,"ReplyCount":1,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
            """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
            """"Replies":[{"id":1002,"user_hash":"reply-hash","admin":0,"title":"无标题",""" +
            """"now":"2026-01-02(五)03:05:00","content":"回复内容","img":"","ext":"","name":"无名氏","sage":1}]}"""
        ktorfitContract(
            FixtureExchange(method = HttpMethod.Get, path = "/api/thread", status = 200, body = body),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val thread = assertIs<SaniouResult.Success<Thread>>(api.thread(id = 1001, page = 1)).data
            assertEquals(1L, thread.replies.single().sage)

            val topic = thread.toDomain("https://image.nmb.best")
            assertTrue(
                topic.tags.any { it.id == "sage" },
                "reply sage must not be silently dropped: ${topic.tags}",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun nonSuccessStatusMapsToHttpStatusException() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/api/showf",
                status = 500,
                bodyResource = "nmb/error-message.json",
            ),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val error = assertIs<SaniouResult.Error>(api.showf(id = 4, page = 1))
            val status = assertIs<HttpStatusException>(error.ex)
            assertEquals(500, status.statusCode)
            assertTrue(status.responseBody.contains("必须登入"))

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun errorPayloadInsideSuccessStatusMapsToError() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/api/thread",
                status = 200,
                bodyResource = "nmb/error-message.json",
            ),
            baseUrl = "https://api.nmb.best/api/",
        ).use { contract ->
            val api = contract.ktorfit.createNmbXdApi()

            val error = assertIs<SaniouResult.Error>(api.thread(id = 1001, page = 1))
            assertTrue(
                error.ex.message.orEmpty().contains("必须登入"),
                "Unexpected error: ${error.ex}",
            )

            contract.harness.assertExhausted()
        }
    }
}
