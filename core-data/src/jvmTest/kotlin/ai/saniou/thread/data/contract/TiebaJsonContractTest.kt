package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.TiebaReportService
import ai.saniou.thread.data.source.tieba.TiebaTopicHubService
import ai.saniou.thread.data.source.tieba.remote.createAppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialTiebaApi
import ai.saniou.thread.domain.source.ReportTarget
import io.ktor.http.HttpMethod
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Contract tests for the Tieba JSON endpoints used by report, topic hub, posting and
 * user relations. The harness replays checked-in response fixtures and records the exact
 * path/query/form fields the Ktorfit interface sends.
 */
class TiebaJsonContractTest {

    @Test
    fun checkjubaoSendsCategoryAndPostIdAndMapsReportUrl() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/ueg/checkjubao",
                status = 200,
                bodyResource = "tieba/check-report-success.json",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/ueg/checkjubao",
                status = 200,
                bodyResource = "tieba/check-report-error.json",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createOfficialTiebaApi()
            val service = TiebaReportService(api, fixtureTiebaParameterProvider())
            val target = ReportTarget(
                topicId = "100",
                postId = "101",
                channelId = "42",
                channelName = "测试吧",
                reasonId = "5",
            )

            val handle = service.prepareReport(target).getOrThrow()
            assertEquals("https://tieba.baidu.com/p/100?report=1", handle.url)

            val failure = service.prepareReport(target).exceptionOrNull()
            assertIs<IllegalStateException>(failure)
            assertEquals("帖子已被删除", failure.message)

            val (successRequest, failureRequest) = contract.harness.requests
            assertEquals("POST", successRequest.method)
            assertEquals("/c/f/ueg/checkjubao", successRequest.path)
            val fields = successRequest.formFields()
            assertEquals("1", fields["category"])
            assertEquals("101", fields["pid"])
            assertEquals("fixture-stoken", fields["stoken"])
            // The endpoint takes no reason; reasonId must never leak into the request.
            assertEquals(setOf("category", "pid", "stoken"), fields.keys)

            assertEquals("/c/f/ueg/checkjubao", failureRequest.path)
            assertEquals("101", failureRequest.formFields()["pid"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun topicDetailSendsTopicQueryAndMapsHub() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/newtopic/topicDetail",
                status = 200,
                bodyResource = "tieba/topic-detail-success.json",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createAppHybridTiebaApi()

            val hub = TiebaTopicHubService(api)
                .getTopicHub(topicId = "500", topicName = "Kotlin 话题")
                .getOrThrow()

            assertEquals("500", hub.id)
            assertEquals("Kotlin 话题", hub.name)
            assertEquals("话题简介", hub.description)
            assertEquals(128L, hub.discussCount)
            assertEquals("https://img.example/topic.png", hub.imageUrl)
            assertTrue(hub.hasMore)

            assertEquals(1, hub.relatedThreads.size)
            val thread = hub.relatedThreads.single()
            assertEquals("1001", thread.id)
            assertEquals("42", thread.channelId)
            assertEquals("测试吧", thread.channelName)
            assertEquals("话题里的帖子", thread.title)
            assertEquals("聚合正文", thread.content)
            assertEquals(5L, thread.commentCount)
            assertEquals(2L, thread.agreeCount)
            assertEquals("https://img.example/big.png", thread.images.single().originalUrl)
            assertEquals("https://img.example/small.png", thread.images.single().thumbnailUrl)
            assertEquals(800, thread.images.single().width)

            assertEquals(1, hub.relatedForums.size)
            val forum = hub.relatedForums.single()
            assertEquals("42", forum.id)
            assertEquals("测试吧", forum.name)
            assertEquals("吧简介", forum.description)
            assertEquals(340L, forum.topicCount)
            assertEquals(5000L, forum.postCount)

            val recorded = contract.harness.requests.single()
            assertEquals("GET", recorded.method)
            assertEquals("/mo/q/newtopic/topicDetail", recorded.path)
            val query = parseQueryString(recorded.query)
            assertEquals("500", query["topic_id"])
            assertEquals("Kotlin 话题", query["topic_name"])
            assertEquals("0", query["is_new"])
            assertEquals("1", query["is_share"])
            assertEquals("1", query["pn"])
            assertEquals("10", query["rn"])
            assertEquals("0", query["offset"])
            assertEquals("", query["derivative_to_pic_id"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun addPostDistinguishesNewThreadFromQuotedReply() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/post/add",
                status = 200,
                bodyResource = "tieba/add-post-thread-success.json",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/post/add",
                status = 200,
                bodyResource = "tieba/add-post-reply-success.json",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createOfficialTiebaApi()

            val thread = api.addPost(
                content = "标题\n正文",
                forumId = "42",
                forumName = "测试吧",
                tbs = "fixture-tbs",
                threadId = "",
                nameShow = null,
                sToken = "fixture-stoken",
                client_user_token = "fixture-uid",
            )
            assertEquals("101", thread.pid)
            assertEquals("100", thread.tid)
            assertEquals("0", thread.errorCode)

            val reply = api.addPost(
                content = "楼中楼回复",
                forumId = "42",
                forumName = "测试吧",
                tbs = "fixture-tbs",
                threadId = "100",
                quoteId = "101",
                repostId = "101",
                replyUserId = "7",
                nameShow = "昵称",
                sToken = "fixture-stoken",
                client_user_token = "fixture-uid",
            )
            assertEquals("102", reply.pid)
            assertEquals("100", reply.tid)

            val (threadRequest, replyRequest) = contract.harness.requests
            assertEquals("/c/c/post/add", threadRequest.path)
            assertEquals("ka=open", threadRequest.header("Cookie"))
            assertEquals("fixture-uid", threadRequest.header("client_user_token"))
            assertEquals("bdtb for Android 11.10.8.6", threadRequest.header("User-Agent"))

            val threadFields = threadRequest.formFields()
            assertEquals("标题\n正文", threadFields["content"])
            assertEquals("42", threadFields["fid"])
            assertEquals("测试吧", threadFields["kw"])
            assertEquals("fixture-tbs", threadFields["tbs"])
            assertEquals("", threadFields["tid"])
            assertEquals("null", threadFields["reply_uid"])
            assertEquals("1", threadFields["anonymous"])
            assertEquals("fixture-stoken", threadFields["stoken"])
            assertNull(threadFields["quote_id"])
            assertNull(threadFields["repostid"])
            assertNull(threadFields["name_show"])

            val replyFields = replyRequest.formFields()
            assertEquals("100", replyFields["tid"])
            assertEquals("101", replyFields["quote_id"])
            assertEquals("101", replyFields["repostid"])
            assertEquals("7", replyFields["reply_uid"])
            assertEquals("昵称", replyFields["name_show"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun followAndUnfollowSendPortraitTbsAndSessionHeaders() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/user/follow",
                status = 200,
                bodyResource = "tieba/follow-success.json",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/user/unfollow",
                status = 200,
                bodyResource = "tieba/unfollow-success.json",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createOfficialTiebaApi()

            val follow = api.follow(
                portrait = "p7",
                tbs = "fixture-tbs",
                stoken = "fixture-stoken",
            )
            assertEquals(0, follow.errorCode)
            assertEquals("已关注", follow.info.toastText)

            val unfollow = api.unfollow(
                portrait = "p7",
                tbs = "fixture-tbs",
                stoken = "fixture-stoken",
            )
            assertEquals(0, unfollow.errorCode)

            val (followRequest, unfollowRequest) = contract.harness.requests
            assertEquals("/c/c/user/follow", followRequest.path)
            // Cookie/session headers come from the DI TiebaCommonHeaderPlugin, not the interface;
            // the declarative contract only pins the forced-param marker and User-Agent.
            assertEquals("1", followRequest.header("Force-Param"))
            assertEquals("bdtb for Android 11.10.8.6", followRequest.header("User-Agent"))
            val followFields = followRequest.formFields()
            assertEquals("p7", followFields["portrait"])
            assertEquals("fixture-tbs", followFields["tbs"])
            assertEquals("fixture-stoken", followFields["stoken"])
            assertEquals("11.10.8.6", followFields["_client_version"])
            assertEquals("null", followFields["authsid"])
            assertEquals("2", followFields["from_type"])
            assertEquals("0", followFields["in_live"])
            assertNull(followFields["timestamp"])

            assertEquals("/c/c/user/unfollow", unfollowRequest.path)
            assertEquals("1", unfollowRequest.header("Force-Param"))
            assertEquals("bdtb for Android 11.10.8.6", unfollowRequest.header("User-Agent"))
            val unfollowFields = unfollowRequest.formFields()
            assertEquals("p7", unfollowFields["portrait"])
            assertEquals("fixture-tbs", unfollowFields["tbs"])
            assertEquals("fixture-stoken", unfollowFields["stoken"])
            assertTrue((unfollowFields["timestamp"]?.toLongOrNull() ?: 0L) > 0L)

            contract.harness.assertExhausted()
        }
    }
}
