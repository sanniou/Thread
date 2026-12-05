package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.remote.createNewTiebaApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull

/**
 * Contract tests for [ai.saniou.thread.data.source.tieba.remote.NewTiebaApi].
 * Every endpoint is a `@FormUrlEncoded` POST carrying the `Force-Param: 1` marker.
 */
class NewTiebaApiContractTest {

    @Test
    fun msgAndThreadStoreSendBookmarkAndPagingFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/msg",
                status = 200,
                body = """{"message":{"replyme":"2","atme":"1","fans":"5"},"error_code":"0"}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/post/threadstore",
                status = 200,
                body = """
                    {"error_code":"0","store_thread":[
                      {"thread_id":"100","title":"收藏帖","forum_name":"测试吧",
                       "author":{"lz_uid":"7","name":"u","name_show":"作者","user_portrait":"p7"},
                       "media":[],"is_deleted":"0","last_time":"1700000000","type":"0",
                       "status":"0","max_pid":"110","min_pid":"101","mark_pid":"0",
                       "mark_status":"0","post_no":"2","post_no_msg":"2","count":"2"}
                    ]}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createNewTiebaApi()

            val messages = api.msg(bookmark = 2)
            assertEquals("2", messages.message?.replyMe)
            assertEquals("1", messages.message?.atMe)
            assertEquals("5", messages.message?.fans)
            assertEquals("0", messages.errorCode)

            val store = api.threadStore(pageSize = 20, offset = 40, user_id = "fixture-uid")
            val stored = store.storeThread?.single()
            assertNotNull(stored)
            assertEquals("100", stored.threadId)
            assertEquals("收藏帖", stored.title)
            assertEquals("测试吧", stored.forumName)
            assertEquals("作者", stored.author.nameShow)
            assertEquals("2", stored.count)

            val (msgRequest, storeRequest) = contract.harness.requests
            assertEquals("/c/s/msg", msgRequest.path)
            assertEquals("2", msgRequest.formFields()["bookmark"])
            assertEquals("/c/f/post/threadstore", storeRequest.path)
            val storeFields = storeRequest.formFields()
            assertEquals("20", storeFields["rn"])
            assertEquals("40", storeFields["offset"])
            assertEquals("fixture-uid", storeFields["user_id"])
            assertForceParam(msgRequest, storeRequest)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun removeStoreAndAddStoreSendThreadAndTbsFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/post/rmstore",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/post/addstore",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createNewTiebaApi()

            val removed = api.removeStore(threadId = "100", tbs = "fixture-tbs")
            assertEquals(0, removed.errorCode)

            val added = api.addStore(data = """{"tid":"100"}""", tbs = "fixture-tbs")
            assertEquals(0, added.errorCode)

            val (removeRequest, addRequest) = contract.harness.requests
            assertEquals("/c/c/post/rmstore", removeRequest.path)
            assertEquals(
                mapOf("tid" to "100", "tbs" to "fixture-tbs"),
                removeRequest.formFields(),
            )
            assertEquals("/c/c/post/addstore", addRequest.path)
            assertEquals(
                mapOf("data" to """{"tid":"100"}""", "tbs" to "fixture-tbs"),
                addRequest.formFields(),
            )
            assertForceParam(removeRequest, addRequest)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun replyMeAtMeAndAgreeMeSendPageAndDecodeMessageLists() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/u/feed/replyme",
                status = 200,
                body = """
                    {"error_code":"0","time":1700000000,
                     "reply_list":[{"title":"回复标题","content":"回复内容",
                       "replyer":{"id":"7","name_show":"回复者"},"thread_id":"100",
                       "post_id":"101","time":"1700000000","fname":"测试吧","unread":"1"}],
                     "page":{"current_page":"2","has_more":"1","has_prev":"1"}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/u/feed/atme",
                status = 200,
                body = """{"error_code":"0","at_list":[{"title":"@标题","thread_id":"200","post_id":"201"}]}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/u/feed/agreeme",
                status = 200,
                body = """{"error_code":"0","message":{"replyme":"0","atme":"0","fans":"0"}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createNewTiebaApi()

            // `pn` 是零基的：刷新发 0，加载更多发 current + 1（audit §3.11）。
            val replies = api.replyMe(page = 0)
            assertEquals("回复标题", replies.replyList?.single()?.title)
            assertEquals("回复者", replies.replyList?.single()?.replyer?.nameShow)
            assertEquals("2", replies.page?.currentPage)
            assertEquals("1", replies.page?.hasMore)
            assertEquals(1_700_000_000L, replies.time)

            val mentions = api.atMe(page = 1)
            assertEquals("@标题", mentions.atList?.single()?.title)
            assertEquals("200", mentions.atList?.single()?.threadId)

            val agrees = api.agreeMe(page = 2)
            assertEquals("0", agrees.message?.replyMe)

            val (replyRequest, atRequest, agreeRequest) = contract.harness.requests
            // 第一页是 0，后续页是 current + 1；三个 feed 用同一套基准。
            assertEquals("0", replyRequest.formFields()["pn"])
            assertEquals("1", atRequest.formFields()["pn"])
            assertEquals("2", agreeRequest.formFields()["pn"])
            assertEquals("/c/u/feed/replyme", replyRequest.path)
            assertEquals("/c/u/feed/atme", atRequest.path)
            assertEquals("/c/u/feed/agreeme", agreeRequest.path)
            assertForceParam(replyRequest, atRequest, agreeRequest)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun errorCodeInsideSuccessStatusIsDecodedInsteadOfThrown() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/post/rmstore",
                status = 200,
                body = """{"error_code":1,"error_msg":"未登录"}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createNewTiebaApi()

            val response = api.removeStore(threadId = "100", tbs = "fixture-tbs")
            assertEquals(1, response.errorCode)
            assertEquals("未登录", response.errorMsg)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithNonJsonBodySurfacesDecodingFailure() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/msg",
                status = 500,
                body = "<html>upstream unavailable</html>",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createNewTiebaApi()

            val failure = assertFails { api.msg(bookmark = 1) }
            assertNotNull(failure.message)

            contract.harness.assertExhausted()
        }
    }

    private fun assertForceParam(vararg requests: RecordedConnectorRequest) {
        requests.forEach { request ->
            assertEquals("POST", request.method)
            assertEquals("1", request.header("Force-Param"))
        }
    }
}
