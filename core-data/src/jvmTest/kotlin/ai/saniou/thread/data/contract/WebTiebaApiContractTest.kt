package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.remote.createWebTiebaApi
import ai.saniou.thread.network.HttpStatusException
import io.ktor.http.HttpMethod
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Contract tests for [ai.saniou.thread.data.source.tieba.remote.WebTiebaApi] (15 endpoints).
 * The Web API mixes `@Url` GETs, fixed web paths with browser-ish headers, and form posts.
 *
 * Wire-path note: Ktorfit requires a trailing-slash base URL, and this interface now declares its
 * fixed paths *without* a leading slash (`@GET("mg/...")`). Joined to the trailing-slash base that
 * emits exactly one slash (`/mg/...`). The fixtures pin the single-slash path.
 *
 * Status note: Web/Official clients install `TiebaHttpStatusValidationPlugin`, so any non-2xx
 * response throws [HttpStatusException] before the body can be decoded as a success bean. The
 * fixtures below use `tiebaKtorfitContract` to exercise that production wiring.
 */
class WebTiebaApiContractTest {

    @Test
    fun followAndUnfollowUseAbsoluteUrlAndForceParam() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/f/like/commit",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/f/like/commit/delete",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val follow = api.follow("https://tieba.baidu.com/f/like/commit?fid=42&tbs=fixture-tbs")
            assertEquals(0, follow.errorCode)

            val unfollow = api.unfollow(
                "https://tieba.baidu.com/f/like/commit/delete?fid=42&tbs=fixture-tbs",
            )
            assertEquals(0, unfollow.errorCode)

            val (followRequest, unfollowRequest) = contract.harness.requests
            assertEquals("GET", followRequest.method)
            assertEquals("/f/like/commit", followRequest.path)
            assertEquals("fid=42&tbs=fixture-tbs", followRequest.query)
            assertEquals("1", followRequest.header("Force-Param"))
            assertEquals("GET", unfollowRequest.method)
            assertEquals("/f/like/commit/delete", unfollowRequest.path)
            assertEquals("1", unfollowRequest.header("Force-Param"))

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun forumHomeAndProfileSendWebQueryAndBrowserHeaders() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mg/o/getForumHome",
                status = 200,
                body = """
                    {"like_forum":{"list":[
                      {"avatar":"https://img.example/a.png","forum_id":42,"forum_name":"测试吧",
                       "hot_num":9,"is_brand_forum":0,"level_id":6}
                    ],"page":{"currentPage":1,"totalPage":2}}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mg/o/profile",
                status = 200,
                body = """
                    {"is_login":1,"sid":"fixture-sid","user":{"intro":"简介","name":"user",
                     "name_show":"昵称","portrait":"p7","sex":1,"show_nickname":"昵称"}}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val home = api.getForumHome(
                sortType = 0,
                page = 1,
                pageSize = 20,
                eqid = "fixture-eqid",
                refer = "index",
            )
            assertEquals("测试吧", home.likeForum.list.single().forumName)
            assertEquals(2, home.likeForum.page.totalPage)

            val profile = api.myProfile(format = "json", eqid = "fixture-eqid", refer = "mine")
            assertEquals("昵称", profile.user.nameShow)
            assertEquals("fixture-sid", profile.sid)

            val (homeRequest, profileRequest) = contract.harness.requests
            assertEquals("GET", homeRequest.method)
            assertEquals("GET", profileRequest.method)
            assertEquals("/mg/o/getForumHome", homeRequest.path)
            val homeQuery = parseQueryString(homeRequest.query)
            assertEquals("0", homeQuery["st"])
            assertEquals("1", homeQuery["pn"])
            assertEquals("20", homeQuery["rn"])
            assertEquals("fixture-eqid", homeQuery["eqid"])
            assertEquals("index", homeQuery["refer"])
            assertEquals("1", homeRequest.header("Force-Param"))
            // `Referer` is now a `@Header` parameter, so the full URL survives instead of being
            // truncated by Ktorfit's static `@Headers` parser at the ':' after "https".
            assertEquals(
                "https://tieba.baidu.com/index/tbwise/forum?source=index",
                homeRequest.header("Referer"),
            )
            assertEquals("?1", homeRequest.header("sec-ch-ua-mobile"))
            assertEquals("Android", homeRequest.header("sec-ch-ua-platform"))
            assertTrue(homeRequest.header("sec-ch-ua").orEmpty().contains("Chromium"))

            assertEquals("/mg/o/profile", profileRequest.path)
            val profileQuery = parseQueryString(profileRequest.query)
            assertEquals("json", profileQuery["format"])
            assertEquals("fixture-eqid", profileQuery["eqid"])
            assertEquals("mine", profileQuery["refer"])
            assertEquals(
                "https://tieba.baidu.com/index/tbwise/mine?source=index",
                profileRequest.header("Referer"),
            )

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun hotTopicEndpointsSendTopicQueryAndDecodeLists() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/hotMessage/main",
                status = 200,
                body = """{"best_info":{"ret":[]}}""",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/hotMessage/forum",
                status = 200,
                body = """{"forum_list":{"output":[]},"pk_info":{"ret":[]}}""",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/hotMessage/thread",
                status = 200,
                body = """{"thread_list":[]}""",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/hotMessage",
                status = 200,
                body = """{"pmy_topic_ext":"ext","yuren_rand":1,"topic_info":{"ret":[]}}""",
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/hotMessage/list",
                status = 200,
                body = """{"no":0,"error":"","data":{"list":{"ret":[]}}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val main = api.hotTopicMain(
                topicId = "500",
                yurenRand = "rand",
                topicName = "话题",
                pmyTopicExt = "ext",
            )
            assertTrue(main.bestInfo.ret.isEmpty())

            val forum = api.hotTopicForum(
                topicId = "500",
                yurenRand = "rand",
                topicName = "话题",
                pmyTopicExt = "ext",
            )
            assertTrue(forum.forumList.output.isEmpty())

            val thread = api.hotTopicThread(
                topicId = "500",
                yurenRand = "rand",
                topicName = "话题",
                pmyTopicExt = "ext",
                page = 2,
                num = 10,
                forum_id = "42",
            )
            assertTrue(thread.threadList.isEmpty())

            val hot = api.hotTopic(topicId = "500", topicName = "话题")
            assertEquals("ext", hot.pmyTopicExt)

            val list = api.hotMessageList()
            assertEquals(0, list.errorCode)

            val (mainRequest, forumRequest, threadRequest, hotRequest, listRequest) =
                contract.harness.requests
            listOf(mainRequest, forumRequest, threadRequest, hotRequest, listRequest)
                .forEach { request -> assertEquals("GET", request.method) }
            assertEquals("/mo/q/hotMessage", hotRequest.path)
            assertEquals("/mo/q/hotMessage/thread", threadRequest.path)
            val mainQuery = parseQueryString(mainRequest.query)
            assertEquals("/mo/q/hotMessage/main", mainRequest.path)
            assertEquals("500", mainQuery["topic_id"])
            assertEquals("rand", mainQuery["yuren_rand"])
            assertEquals("话题", mainQuery["topic_name"])
            assertEquals("ext", mainQuery["pmy_topic_ext"])
            assertEquals("/mo/q/hotMessage/forum", forumRequest.path)
            val threadQuery = parseQueryString(threadRequest.query)
            assertEquals("2", threadQuery["page"])
            assertEquals("10", threadQuery["num"])
            assertEquals("42", threadQuery["forum_id"])
            assertEquals("newwise", parseQueryString(hotRequest.query)["fr"])
            assertEquals("/mo/q/hotMessage/list", listRequest.path)
            assertEquals("newwise", parseQueryString(listRequest.query)["fr"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun frsAndSearchEndpointsSendQueryContracts() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/f",
                status = 200,
                body = """
                    {"error_code":"0","forum":{"id":"42","name":"测试吧"},
                     "thread_list":[{"id":"900","title":"主题"}]}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/forum",
                status = 200,
                body = """
                    {"no":0,"error":"","data":{"pn":1,"has_more":1,
                     "fuzzy_match":[{"forum_id":42,"forum_name":"测试吧","post_num":"3"}]}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/thread",
                status = 200,
                body = """{"no":0,"error":"","data":{"has_more":0,"current_page":1,"post_list":[]}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val frs = api.frs(
                forumName = "测试吧",
                pn = 2,
                sort_type = 0,
                cid = "12",
                lm = "1",
            )
            assertEquals("测试吧", frs.forum?.name)
            assertEquals("主题", frs.threadList?.single()?.title)

            val forums = api.searchForum(keyword = "测试")
            assertEquals("测试吧", forums.data?.fuzzyMatch?.single()?.forumName)

            val threads = api.searchThread(
                keyword = "kotlin",
                page = 2,
                order = "time",
                filter = "all",
            )
            assertEquals(0, threads.data.hasMore)

            val (frsRequest, forumRequest, threadRequest) = contract.harness.requests
            assertEquals("GET", frsRequest.method)
            assertEquals("GET", forumRequest.method)
            assertEquals("GET", threadRequest.method)
            assertEquals("/f", frsRequest.path)
            val frsQuery = parseQueryString(frsRequest.query)
            assertEquals("测试吧", frsQuery["kw"])
            assertEquals("2", frsQuery["pn"])
            assertEquals("0", frsQuery["sort_type"])
            assertEquals("12", frsQuery["cid"])
            assertEquals("1", frsQuery["lm"])
            assertEquals("newwise", frsQuery["fr"])

            assertEquals("/mo/q/search/forum", forumRequest.path)
            assertEquals("测试", parseQueryString(forumRequest.query)["word"])

            assertEquals("/mo/q/search/thread", threadRequest.path)
            val threadQuery = parseQueryString(threadRequest.query)
            assertEquals("kotlin", threadQuery["word"])
            assertEquals("2", threadQuery["pn"])
            assertEquals("time", threadQuery["st"])
            assertEquals("all", threadQuery["tt"])
            assertEquals("2", threadQuery["ct"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun myInfoSendsFixedQueryAndPerCallCookieHeader() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/newmoindex",
                status = 200,
                body = """{"uid":7,"name":"user","name_show":"昵称","tbs":"fixture-tbs","is_login":true}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val info = api.myInfo(cookie = "BDUSS=fixture")
            assertEquals(7L, info.uid)
            assertEquals("昵称", info.showName)
            assertTrue(info.isLogin)

            val recorded = contract.harness.requests.single()
            assertEquals("GET", recorded.method)
            assertEquals("/mo/q/newmoindex", recorded.path)
            assertEquals("need_user=1", recorded.query)
            assertEquals("0", recorded.header("Add-Web-Cookie"))
            // The harness redacts credential headers but records that one was sent.
            assertTrue("cookie" in recorded.headerNames)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun webUploadAndReplySendFormQueryAndHeaders() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/mo/q/cooluploadpic",
                status = 200,
                body = """
                    {"errorMsg":"","imageBaseSrc":"base","imageInfo":"info",
                     "imageSrc":"https://img.example/u.jpg"}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/mo/q/apubpost",
                status = 200,
                body = """{"no":0,"error":"","data":{"is_not_top_stick":1,"pid":101,"tid":100}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val upload = api.webUploadPic(base64 = "Zml4dHVyZQ==")
            assertEquals("https://img.example/u.jpg", upload.imageSrc)

            val reply = api.webReply(
                _t_url = 1_700_000_000_000L,
                content = "回复正文",
                _t_form = 1_700_000_000_001L,
                imgInfo = "[]",
                forumId = "42",
                forumName = "测试吧",
                tbs = "fixture-tbs",
                threadId = "100",
                nickName = "昵称",
                postId = "102",
                replyPostId = "103",
                floor = "3",
                bsk = "fixture-bsk",
                referer = "https://tieba.baidu.com/p/100",
            )
            assertEquals(101L, reply.data.pid)
            assertEquals(0, reply.errorCode)

            val (uploadRequest, replyRequest) = contract.harness.requests
            assertEquals("POST", uploadRequest.method)
            assertEquals("POST", replyRequest.method)
            assertEquals("/mo/q/cooluploadpic", uploadRequest.path)
            assertEquals("1", uploadRequest.header("Force-Param"))
            assertEquals("ajax", parseQueryString(uploadRequest.query)["type"])
            assertEquals("", parseQueryString(uploadRequest.query)["r"])
            assertEquals("Zml4dHVyZQ==", uploadRequest.formFields()["pic"])

            assertEquals("/mo/q/apubpost", replyRequest.path)
            assertEquals("1700000000000", parseQueryString(replyRequest.query)["_t"])
            assertEquals("tieba.baidu.com", replyRequest.header("Host"))
            // `Origin` is now a `@Header` parameter, so the full origin URL survives.
            assertEquals("https://tieba.baidu.com", replyRequest.header("Origin"))
            assertEquals("XMLHttpRequest", replyRequest.header("X-Requested-With"))
            assertEquals("https://tieba.baidu.com/p/100", replyRequest.header("Referer"))
            val fields = replyRequest.formFields()
            assertEquals("回复正文", fields["co"])
            assertEquals("1700000000001", fields["_t"])
            assertEquals("11", fields["tag"])
            assertEquals("[]", fields["upload_img_info"])
            assertEquals("42", fields["fid"])
            assertEquals("1", fields["src"])
            assertEquals("测试吧", fields["word"])
            assertEquals("fixture-tbs", fields["tbs"])
            assertEquals("100", fields["z"])
            assertEquals("6026", fields["lp"])
            assertEquals("昵称", fields["nick_name"])
            assertEquals("102", fields["pid"])
            assertEquals("103", fields["lzl_id"])
            assertEquals("3", fields["floor"])
            assertEquals("fixture-bsk", fields["_BSK"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun errorCodeInsideSuccessStatusIsDecodedInsteadOfThrown() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/forum",
                status = 200,
                body = """{"no":4,"error":"操作过于频繁","data":{"fuzzy_match":[]}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val response = api.searchForum(keyword = "测试")
            assertEquals(4, response.errorCode)
            assertEquals("操作过于频繁", response.errorMsg)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithNonJsonBodyFailsWithHttpStatusBeforeDecoding() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/thread",
                status = 500,
                body = "<html>internal error</html>",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            val failure = assertFailsWith<HttpStatusException> {
                api.searchThread(keyword = "kotlin", page = 1, order = "time", filter = "all")
            }
            assertEquals(500, failure.statusCode)
            assertTrue(failure.responseBody.contains("internal error"))

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithBeanShapedBodyFailsInsteadOfDecodingAsSuccess() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/forum",
                status = 503,
                body = """
                    {"no":0,"error":"","data":{"pn":1,"has_more":1,
                     "fuzzy_match":[{"forum_id":42,"forum_name":"测试吧","post_num":"3"}]}}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createWebTiebaApi()

            // Before the fix this bean-shaped 5xx body decoded as a successful SearchForumBean.
            val failure = assertFailsWith<HttpStatusException> {
                api.searchForum(keyword = "测试")
            }
            assertEquals(503, failure.statusCode)
            assertTrue(failure.responseBody.contains("fuzzy_match"))

            contract.harness.assertExhausted()
        }
    }
}
