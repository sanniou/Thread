package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import io.ktor.http.HttpMethod
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Contract tests for [ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi] (18 endpoints).
 * Form endpoints pin the declared fields; the two GET endpoints pin query + per-call headers.
 */
class MiniTiebaApiContractTest {

    @Test
    fun personalizedSendsLoadTypeScreenAndClientHeaders() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/excellent/personalized",
                status = 200,
                body = """
                    {"error_code":"0","thread_list":[
                      {"tid":"100","title":"推荐帖","fname":"测试吧","reply_num":"12",
                       "agree_num":"3","is_top":"0","author":{"id":"7","name_show":"作者"}}
                    ]}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val response = api.personalized(
                load_type = 1,
                client_user_token = "fixture-uid",
                request_time = 1_700_000_000_000L,
                scr_dip = "3.0",
                scr_h = "1920",
                scr_w = "1080",
            )
            val thread = response.threadList?.single()
            assertNotNull(thread)
            assertEquals("100", thread.tid)
            assertEquals("推荐帖", thread.title)
            assertEquals("测试吧", thread.forumName)
            assertEquals("作者", thread.author?.nameShow)

            val recorded = contract.harness.requests.single()
            assertEquals("POST", recorded.method)
            assertEquals("/c/f/excellent/personalized", recorded.path)
            assertEquals("fixture-uid", recorded.header("client_user_token"))
            assertEquals("bdtb for Android 8.0.8.0", recorded.header("User-Agent"))

            val fields = recorded.formFields()
            assertEquals("1", fields["load_type"])
            assertEquals("1", fields["pn"])
            assertEquals("8.0.8.0", fields["_client_version"])
            assertEquals("", fields["cuid_gid"])
            assertEquals("0", fields["need_tags"])
            assertEquals("15", fields["page_thread_count"])
            assertEquals("1700000000000", fields["request_time"])
            assertEquals("3.0", fields["scr_dip"])
            assertEquals("1920", fields["scr_h"])
            assertEquals("1080", fields["scr_w"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun agreeDisagreeAndForumRecommendPinForceParamAndFormFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"0","data":{"agree":{"score":"8"}}}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"0","data":{"agree":{"score":"7"}}}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/forum/forumrecommend",
                status = 200,
                body = """
                    {"error_code":"0","error_msg":"","like_forum":[
                      {"forum_id":"42","forum_name":"测试吧","level_id":"6","is_sign":"1",
                       "avatar":"https://img.example/a.png"}
                    ]}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val agreed = api.agree(
                postId = "101",
                threadId = "100",
                client_user_token = "fixture-uid",
                tbs = "fixture-tbs",
                stoken = "fixture-stoken",
            )
            assertEquals("8", agreed.data?.agree?.score)

            val disagreed = api.disagree(
                postId = "101",
                threadId = "100",
                client_user_token = "fixture-uid",
                tbs = "fixture-tbs",
                stoken = "fixture-stoken",
            )
            assertEquals("7", disagreed.data?.agree?.score)

            val recommended = api.forumRecommend()
            assertEquals("测试吧", recommended.likeForum.single().forumName)
            assertEquals("6", recommended.likeForum.single().levelId)

            val (agreeRequest, disagreeRequest, recommendRequest) = contract.harness.requests
            assertEquals("POST", agreeRequest.method)
            assertEquals("POST", disagreeRequest.method)
            assertEquals("POST", recommendRequest.method)
            assertEquals("1", agreeRequest.header("Force-Param"))
            assertEquals("fixture-uid", agreeRequest.header("client_user_token"))
            assertEquals("bdtb for Android 8.0.8.0", agreeRequest.header("User-Agent"))
            val agreeFields = agreeRequest.formFields()
            assertEquals("101", agreeFields["post_id"])
            assertEquals("100", agreeFields["thread_id"])
            assertEquals("2", agreeFields["agree_type"])
            assertEquals("3", agreeFields["obj_type"])
            assertEquals("0", agreeFields["op_type"])
            assertEquals("fixture-tbs", agreeFields["tbs"])
            assertEquals("fixture-stoken", agreeFields["stoken"])
            assertEquals("", agreeFields["cuid_gid"])

            assertEquals("1", disagreeRequest.formFields()["op_type"])
            assertEquals("101", disagreeRequest.formFields()["post_id"])
            assertEquals("1", disagreeRequest.header("Force-Param"))

            assertEquals("1", recommendRequest.header("Force-Param"))
            assertEquals(
                mapOf("like_forum" to "1", "recommend" to "0", "topic" to "0"),
                recommendRequest.formFields(),
            )

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun forumPageAndFloorSendPagingAndForumFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/frs/page",
                status = 200,
                body = """
                    {"error_code":"0","forum":{"id":"42","name":"测试吧","is_like":"1","user_level":"6"},
                     "thread_list":[{"id":"900","title":"主题","reply_num":"12","author_id":"7"}],
                     "page":{"current_page":"2","has_more":"1"}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/pb/floor",
                status = 200,
                body = """{"error_code":"0","error_msg":"","subpost_list":[],"post":null,"page":null,"forum":null,"anti":null,"thread":null}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val page = api.forumPage(
                forumName = "测试吧",
                page = 2,
                sort_type = 0,
                goodClassifyId = "12",
                is_good = "1",
                rn = "30",
                scr_dip = "3.0",
                scr_h = "1920",
                scr_w = "1080",
            )
            assertEquals("测试吧", page.forum?.name)
            assertEquals("主题", page.threadList?.single()?.title)
            assertEquals("1", page.page?.hasMore)

            val floor = api.floor(
                threadId = "900",
                page = 2,
                postId = "901",
                subPostId = "902",
                rn = 30,
            )
            assertEquals("0", floor.errorCode)
            assertTrue(floor.subPostList.orEmpty().isEmpty())

            val (pageRequest, floorRequest) = contract.harness.requests
            assertEquals("POST", pageRequest.method)
            assertEquals("POST", floorRequest.method)
            assertEquals("/c/f/frs/page", pageRequest.path)
            val pageFields = pageRequest.formFields()
            assertEquals("测试吧", pageFields["kw"])
            assertEquals("2", pageFields["pn"])
            assertEquals("0", pageFields["sort_type"])
            assertEquals("12", pageFields["cid"])
            assertEquals("1", pageFields["is_good"])
            assertEquals("2", pageFields["q_type"])
            assertEquals("tb_forumlist", pageFields["st_type"])
            assertEquals("0", pageFields["with_group"])
            assertEquals("30", pageFields["rn"])
            assertEquals("3.0", pageFields["scr_dip"])
            assertEquals("1920", pageFields["scr_h"])
            assertEquals("1080", pageFields["scr_w"])

            assertEquals("/c/f/pb/floor", floorRequest.path)
            val floorFields = floorRequest.formFields()
            assertEquals("900", floorFields["kz"])
            assertEquals("2", floorFields["pn"])
            assertEquals("901", floorFields["pid"])
            assertEquals("902", floorFields["spid"])
            assertEquals("30", floorFields["rn"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun userLikeForumUserPostAndProfileSendUserFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/forum/like",
                status = 200,
                body = """
                    {"error_code":"0","error_msg":"","has_more":"1",
                     "forum_list":{"non-gconforum":[{"id":"42","name":"测试吧","level_id":"6"}]}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/u/feed/userpost",
                status = 200,
                body = """
                    {"error_code":"0","post_list":[
                      {"post_id":"101","thread_id":"100","forum_id":"42","forum_name":"测试吧",
                       "title":"我的帖子","is_thread":"1","reply_num":"2"}
                    ]}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/u/user/profile",
                status = 200,
                body = """{"user":{"id":"7","name_show":"昵称","intro":"简介","post_num":"3"}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val likeForum = api.userLikeForum(
                page = 2,
                pageSize = 10,
                uid = "fixture-uid",
                friendUid = null,
                is_guest = null,
            )
            assertEquals("测试吧", likeForum.forumList.forumList.single().name)
            assertEquals("1", likeForum.hasMore)

            val posts = api.userPost(uid = "fixture-uid", page = 2, is_thread = 1, pageSize = 30)
            assertEquals("我的帖子", posts.postList?.single()?.title)
            assertEquals("1", posts.postList?.single()?.isThread)

            val profile = api.profile(uid = "fixture-uid")
            assertEquals("昵称", profile.user?.nameShow)
            assertEquals("3", profile.user?.postNum)

            val (likeRequest, postRequest, profileRequest) = contract.harness.requests
            assertEquals("POST", likeRequest.method)
            assertEquals("POST", postRequest.method)
            assertEquals("POST", profileRequest.method)
            assertEquals("1", likeRequest.header("Force-Param"))
            assertEquals("/c/f/forum/like", likeRequest.path)
            val likeFields = likeRequest.formFields()
            assertEquals("2", likeFields["page_no"])
            assertEquals("10", likeFields["page_size"])
            assertEquals("fixture-uid", likeFields["uid"])

            assertEquals("/c/u/feed/userpost", postRequest.path)
            val postFields = postRequest.formFields()
            assertEquals("fixture-uid", postFields["uid"])
            assertEquals("2", postFields["pn"])
            assertEquals("1", postFields["is_thread"])
            assertEquals("30", postFields["rn"])
            assertEquals("1", postFields["need_content"])

            assertEquals("/c/u/user/profile", profileRequest.path)
            assertEquals(
                mapOf("uid" to "fixture-uid", "need_post_count" to "1"),
                profileRequest.formFields(),
            )

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun picPageSendsPictureNavigationFields() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/pb/picpage",
                status = 200,
                body = """
                    {"error_code":"0","forum":{"name":"测试吧","id":"42"},"pic_amount":"3",
                     "pic_list":[{"overall_index":"1","is_long_pic":false,"show_original_btn":true,
                       "is_blocked_pic":false,
                       "img":{"original":{"id":"1","width":"800","height":"600","size":"100",
                         "format":"jpg","waterurl":"https://img.example/w.jpg",
                         "big_cdn_src":"https://img.example/b.jpg","url":"https://img.example/u.jpg",
                         "original_src":"https://img.example/o.jpg"},
                         "medium":null,"screen":null},
                       "post_id":"101","user_id":"7","user_name":"作者"}]}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val page = api.picPage(
                forumId = "42",
                forumName = "测试吧",
                threadId = "100",
                picId = "501",
                picIndex = "1",
                objType = "0",
                myUid = "fixture-uid",
                scr_h = "1920",
                scr_w = "1080",
                prev = 1,
                not_see_lz = 0,
            )
            assertEquals("3", page.picAmount)
            assertEquals("测试吧", page.forum.name)
            assertEquals("https://img.example/o.jpg", page.picList.single().img.original.originalSrc)

            val recorded = contract.harness.requests.single()
            assertEquals("POST", recorded.method)
            assertEquals("/c/f/pb/picpage", recorded.path)
            val fields = recorded.formFields()
            assertEquals("42", fields["forum_id"])
            assertEquals("测试吧", fields["kw"])
            assertEquals("100", fields["tid"])
            assertEquals("501", fields["pic_id"])
            assertEquals("1", fields["pic_index"])
            assertEquals("0", fields["obj_type"])
            assertEquals("PB", fields["page_name"])
            assertEquals("10", fields["next"])
            assertEquals("fixture-uid", fields["user_id"])
            assertEquals("1920", fields["scr_h"])
            assertEquals("1080", fields["scr_w"])
            assertEquals("2", fields["q_type"])
            assertEquals("1", fields["prev"])
            assertEquals("0", fields["not_see_lz"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun likeUnlikeSignAndBawuActionsSendForceParamAndTbs() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/like",
                status = 200,
                body = """
                    {"error_code":"0","info":{"cur_score":"10","level_id":"6",
                     "level_name":"常驻吧友","member_sum":"1200"},
                     "userPerm":{"level_id":"6","level_name":"常驻吧友"}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/unlike",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/sign",
                status = 200,
                body = """
                    {"error_code":"0","user_info":{"user_id":"7","is_sign_in":"1","cont_sign_num":"5",
                     "sign_bonus_point":"8","level_name":"常驻吧友"},"time":1700000000}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/bawu/delthread",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/bawu/delpost",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val like = api.likeForum(forumId = "42", forumName = "测试吧", tbs = "fixture-tbs")
            assertEquals("6", like.info?.levelId)
            assertEquals("常驻吧友", like.userPerm?.levelName)

            val unlike = api.unlikeForum(forumId = "42", forumName = "测试吧", tbs = "fixture-tbs")
            assertEquals(0, unlike.errorCode)

            val sign = api.sign(forumName = "测试吧", tbs = "fixture-tbs")
            assertEquals("5", sign.userInfo?.contSignNum)
            assertEquals(1_700_000_000L, sign.time)

            val delThread = api.delThread(
                forumId = "42",
                forumName = "测试吧",
                threadId = "100",
                tbs = "fixture-tbs",
            )
            assertEquals(0, delThread.errorCode)

            val delPost = api.delPost(
                forumId = "42",
                forumName = "测试吧",
                threadId = "100",
                postId = "101",
                tbs = "fixture-tbs",
                is_floor = 0,
                src = 1,
                is_vip_del = 0,
                delete_my_post = 0,
            )
            assertEquals(0, delPost.errorCode)

            val (likeRequest, unlikeRequest, signRequest, delThreadRequest, delPostRequest) =
                contract.harness.requests
            listOf(likeRequest, unlikeRequest, signRequest, delThreadRequest, delPostRequest)
                .forEach { request ->
                    assertEquals("POST", request.method)
                    assertEquals("1", request.header("Force-Param"))
                }

            assertEquals(
                mapOf("fid" to "42", "kw" to "测试吧", "tbs" to "fixture-tbs"),
                likeRequest.formFields(),
            )
            assertEquals("/c/c/forum/unlike", unlikeRequest.path)
            assertEquals("/c/c/forum/sign", signRequest.path)
            assertEquals(
                mapOf("kw" to "测试吧", "tbs" to "fixture-tbs"),
                signRequest.formFields(),
            )

            assertEquals("/c/c/bawu/delthread", delThreadRequest.path)
            val delThreadFields = delThreadRequest.formFields()
            assertEquals("42", delThreadFields["fid"])
            assertEquals("测试吧", delThreadFields["word"])
            assertEquals("100", delThreadFields["z"])
            assertEquals("fixture-tbs", delThreadFields["tbs"])
            assertEquals("1", delThreadFields["src"])
            assertEquals("0", delThreadFields["is_vipdel"])
            assertEquals("1", delThreadFields["delete_my_post"])

            assertEquals("/c/c/bawu/delpost", delPostRequest.path)
            val delPostFields = delPostRequest.formFields()
            assertEquals("101", delPostFields["pid"])
            assertEquals("0", delPostFields["isfloor"])
            assertEquals("1", delPostFields["src"])
            assertEquals("0", delPostFields["is_vipdel"])
            assertEquals("0", delPostFields["delete_my_post"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun searchPostAndSearchUserPinFormAndQueryContracts() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/searchpost",
                status = 200,
                body = """
                    {"error_code":"0","post_list":[
                      {"tid":"100","pid":"101","title":"搜索结果","content":"正文",
                       "fname":"测试吧","author":{"name_show":"作者"}}
                    ],"page":{"current_page":"1","has_more":"0"}}
                """.trimIndent(),
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/user",
                status = 200,
                body = """
                    {"no":0,"error":"","data":{"pn":1,"has_more":1,
                     "exact_match":{"id":"7","name":"u","show_nickname":"昵称","portrait":"p7"},
                     "fuzzy_match":[]}}
                """.trimIndent(),
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val posts = api.searchPost(
                keyword = "kotlin",
                forumName = "测试吧",
                page = 2,
                pageSize = 10,
                only_thread = 1,
                sortMode = 2,
            )
            assertEquals("搜索结果", posts.postList?.single()?.title)
            assertEquals("作者", posts.postList?.single()?.author?.nameShow)

            val users = api.searchUser(keyword = "作者", client_user_token = "fixture-uid")
            assertEquals("昵称", users.data?.exactMatch?.showNickname)
            assertEquals(1, users.data?.hasMore)

            val (postRequest, userRequest) = contract.harness.requests
            assertEquals("POST", postRequest.method)
            assertEquals("/c/s/searchpost", postRequest.path)
            val postFields = postRequest.formFields()
            assertEquals("kotlin", postFields["word"])
            assertEquals("测试吧", postFields["kw"])
            assertEquals("2", postFields["pn"])
            assertEquals("10", postFields["rn"])
            assertEquals("1", postFields["only_thread"])
            assertEquals("2", postFields["sm"])

            assertEquals("GET", userRequest.method)
            assertEquals("/mo/q/search/user", userRequest.path)
            val query = parseQueryString(userRequest.query)
            assertEquals("作者", query["word"])
            assertEquals("8.0.8.0", query["_client_version"])
            assertEquals("", query["cuid_gid"])
            assertEquals("fixture-uid", userRequest.header("client_user_token"))
            assertEquals("bdtb for Android 8.0.8.0", userRequest.header("User-Agent"))

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun checkReportMergesFieldMapAndMapsReportUrl() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/f/ueg/checkjubao",
                status = 200,
                body = """{"errno":0,"errmsg":"","data":{"url":"https://tieba.baidu.com/p/100?report=1"}}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val report = api.checkReport(
                category = "1",
                reportParam = mapOf("pid" to "101", "extra" to "value"),
                stoken = "fixture-stoken",
            )
            assertEquals(0, report.errorCode)
            assertEquals("https://tieba.baidu.com/p/100?report=1", report.data.url)

            val recorded = contract.harness.requests.single()
            assertEquals("POST", recorded.method)
            assertEquals("/c/f/ueg/checkjubao", recorded.path)
            assertEquals("1", recorded.header("Force-Param"))
            val fields = recorded.formFields()
            assertEquals("1", fields["category"])
            assertEquals("101", fields["pid"])
            assertEquals("value", fields["extra"])
            assertEquals("fixture-stoken", fields["stoken"])

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun errorCodeInsideSuccessStatusIsDecodedInsteadOfThrown() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/sign",
                status = 200,
                body = """{"error_code":"1101","error_msg":"您今天已经签到过了"}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val response = api.sign(forumName = "测试吧", tbs = "fixture-tbs")
            assertEquals("1101", response.errorCode)
            assertEquals("您今天已经签到过了", response.errorMsg)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithNonJsonBodySurfacesDecodingFailure() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/searchpost",
                status = 502,
                body = "<html>bad gateway</html>",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createMiniTiebaApi()

            val failure = assertFails { api.searchPost(keyword = "kotlin", forumName = "测试吧") }
            assertNotNull(failure.message)

            contract.harness.assertExhausted()
        }
    }
}
