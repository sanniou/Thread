package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.TiebaForumDetailService
import ai.saniou.thread.data.source.tieba.TiebaMapper
import ai.saniou.thread.data.source.tieba.buildSearchSugRequest
import ai.saniou.thread.data.source.tieba.remote.ClientVersion
import ai.saniou.thread.data.source.tieba.remote.TiebaProtoBuilder
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import com.huanchengfly.tieba.post.api.models.protos.Abstract
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.ForumInfo
import com.huanchengfly.tieba.post.api.models.protos.ForumMemberInfo
import com.huanchengfly.tieba.post.api.models.protos.RecommendForumInfo
import com.huanchengfly.tieba.post.api.models.protos.SimpleThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.ThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.User
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequest
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequestData
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponse
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponseData
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailRequest
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailResponse
import com.huanchengfly.tieba.post.api.models.protos.getForumDetail.GetForumDetailResponseData
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoRequest
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoResponse
import com.huanchengfly.tieba.post.api.models.protos.getLevelInfo.GetLevelInfoResponseData
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugRequest
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugResponse
import com.huanchengfly.tieba.post.api.models.protos.searchSug.SearchSugResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Contract tests for the Tieba protobuf endpoints that the audit flagged as untested.
 * Each test asserts the wire-level request (path, cmd query, multipart fields, protobuf body)
 * and that the checked-in mapper turns the fixture response into domain models.
 */
class TiebaProtobufContractTest {

    @Test
    fun searchSugFlowSendsCmdAndForumFlagInProtobufBody() = runTest {
        val provider = fixtureTiebaParameterProvider()
        val common = TiebaProtoBuilder.buildCommonRequest(provider, ClientVersion.TIEBA_V12)
        val threadBody = TiebaProtoBuilder.buildProtobufFormBody(
            data = buildSearchSugRequest(common, "  kotlin  ", isForum = false),
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = provider,
        )
        val forumBody = TiebaProtoBuilder.buildProtobufFormBody(
            data = buildSearchSugRequest(common, "kotlin", isForum = true),
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = provider,
        )

        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/searchSug",
                status = 200,
                bodyBytes = SearchSugResponse(
                    data_ = SearchSugResponseData(list = listOf("kotlin 协程")),
                ).encode(),
                contentType = ContentType.Application.ProtoBuf,
            ),
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/s/searchSug",
                status = 200,
                bodyBytes = SearchSugResponse(
                    data_ = SearchSugResponseData(
                        forum_list = listOf(ForumInfo(forum_id = 91, forum_name = "kotlin")),
                    ),
                ).encode(),
                contentType = ContentType.Application.ProtoBuf,
            ),
        ).use { contract ->
            val api = contract.ktorfit.createOfficialProtobufTiebaApi()

            val threadResponse = api.searchSugFlow(threadBody)
            val forumResponse = api.searchSugFlow(forumBody)

            assertEquals(listOf("kotlin 协程"), threadResponse.data_?.list)
            assertEquals("kotlin", forumResponse.data_?.forum_list?.single()?.forum_name)

            val (threadRequest, forumRequest) = contract.harness.requests
            assertEquals("POST", threadRequest.method)
            assertEquals("/c/s/searchSug", threadRequest.path)
            assertEquals("cmd=309438&format=protobuf", threadRequest.query)
            val threadProto = threadRequest.multipartProto(SearchSugRequest.ADAPTER)
            assertEquals("kotlin", threadProto.data_?.word)
            assertEquals("0", threadProto.data_?.isforum)
            assertEquals("12.60.1.0", threadRequest.multipartField("_client_version"))
            assertEquals("2", threadRequest.multipartField("_client_type"))
            assertEquals("fixture-bduss", threadRequest.multipartField("BDUSS"))
            assertEquals("fixture-stoken", threadRequest.multipartField("stoken"))
            assertTrue(threadRequest.multipartField("sign").orEmpty().isNotBlank())
            assertTrue(threadRequest.multipartField("cuid").orEmpty().isNotBlank())

            val forumProto = forumRequest.multipartProto(SearchSugRequest.ADAPTER)
            assertEquals("kotlin", forumProto.data_?.word)
            assertEquals("1", forumProto.data_?.isforum)
            assertEquals("cmd=309438&format=protobuf", forumRequest.query)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun forumDetailAndLevelEndpointsMapProfileAndSurviveLevelFailure() = runTest {
        val provider = fixtureTiebaParameterProvider()
        val detailResponse = GetForumDetailResponse(
            data_ = GetForumDetailResponseData(
                forum_info = RecommendForumInfo(
                    forum_id = 42,
                    forum_name = "测试吧",
                    is_like = 1,
                    member_count = 1200,
                    thread_count = 340,
                    slogan = "简介第一行",
                ),
                thread_list = listOf(
                    SimpleThreadInfo(
                        tid = 900,
                        title = "热门主题",
                        reply_num = 12,
                        last_time_int = 1_700_000_000,
                    ),
                ),
                forum_member = ForumMemberInfo(
                    member_list = listOf(
                        User(id = 7, name = "member", nameShow = "成员", portrait = "p7", level_id = 9),
                    ),
                ),
            ),
        )
        val levelResponse = GetLevelInfoResponse(
            data_ = GetLevelInfoResponseData(
                is_like = 1,
                user_level = 6,
                level_name = "常驻吧友",
            ),
        )
        val levelFailure = GetLevelInfoResponse(
            error = Error(error_code = 4, error_msg = "未登录"),
        )

        ktorfitContract(
            protobufExchange("/c/f/forum/getforumdetail", detailResponse),
            protobufExchange("/c/f/forum/getLevelInfo", levelResponse),
            protobufExchange("/c/f/forum/getforumdetail", detailResponse),
            protobufExchange("/c/f/forum/getLevelInfo", levelFailure),
        ).use { contract ->
            val api = contract.ktorfit.createOfficialProtobufTiebaApi()
            val service = TiebaForumDetailService(api, provider)

            val detail = service.getForumDetail("42").getOrThrow()
            assertEquals("42", detail.channelId)
            assertEquals("测试吧", detail.forumName)
            assertEquals(1200L, detail.memberCount)
            assertEquals(340L, detail.threadCount)
            assertTrue(detail.isFollowed)
            assertEquals(6, detail.level)
            assertEquals("常驻吧友", detail.levelName)
            assertEquals("成员", detail.members.single().name)
            assertEquals(9, detail.members.single().level)
            assertTrue(detail.members.single().avatarUrl.orEmpty().endsWith("/p7"))
            assertEquals("900", detail.threads.single().id)
            assertEquals("热门主题", detail.threads.single().title)
            assertEquals(12L, detail.threads.single().commentCount)

            // The level call is best-effort: a failed/expired level must not hide the profile.
            val detailWithoutLevel = service.getForumDetail("42").getOrThrow()
            assertEquals("测试吧", detailWithoutLevel.forumName)
            assertNull(detailWithoutLevel.level)
            assertNull(detailWithoutLevel.levelName)
            assertTrue(detailWithoutLevel.isFollowed)

            val (detailRequest, levelRequest, _, failedLevelRequest) = contract.harness.requests
            assertEquals("/c/f/forum/getforumdetail", detailRequest.path)
            assertEquals("cmd=303021&format=protobuf", detailRequest.query)
            val detailProto = detailRequest.multipartProto(GetForumDetailRequest.ADAPTER)
            assertEquals(42L, detailProto.data_?.forum_id)
            assertEquals("12.60.1.0", detailProto.data_?.common?._client_version)
            assertEquals("fixture-bduss", detailProto.data_?.common?.BDUSS)

            assertEquals("/c/f/forum/getLevelInfo", levelRequest.path)
            assertEquals("cmd=301005&format=protobuf", levelRequest.query)
            assertEquals(
                42L,
                levelRequest.multipartProto(GetLevelInfoRequest.ADAPTER).data_?.forum_id,
            )
            assertEquals("/c/f/forum/getLevelInfo", failedLevelRequest.path)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun frsPageFlowSendsCmdAndForumHeaderAndMapsThreads() = runTest {
        val provider = fixtureTiebaParameterProvider()
        // 与 `TiebaSource.fetchForumTopicsPage` 对齐的请求形状（audit §3.2）：
        // `rn_need`、`st_type`、`with_group`、`load_type = 2`（续页）。
        // `rn = 30` 与未编码的 `kw` 是**有意保留**的分歧，见 `docs/reference/api-audit-tieba.md` §6。
        val request = FrsPageRequest(
            FrsPageRequestData(
                common = TiebaProtoBuilder.buildCommonRequest(provider, ClientVersion.TIEBA_V12),
                kw = "测试吧",
                pn = 2,
                rn = 30,
                rn_need = 30,
                st_type = "recom_flist",
                with_group = 1,
                sort_type = 0,
                scr_dip = 3.0,
                scr_h = 1920,
                scr_w = 1080,
                load_type = 2,
                q_type = 2,
                app_pos = TiebaProtoBuilder.buildAppPosInfo(),
                ad_param = TiebaProtoBuilder.buildAdParam(),
            ),
        )
        val body = TiebaProtoBuilder.buildProtobufFormBody(
            data = request,
            clientVersion = ClientVersion.TIEBA_V12,
            parameterProvider = provider,
        )
        val response = FrsPageResponse(
            data_ = FrsPageResponseData(
                forum = com.huanchengfly.tieba.post.api.models.protos.frsPage.ForumInfo(
                    id = 42,
                    name = "测试吧",
                ),
                thread_list = listOf(
                    ThreadInfo(
                        id = 900,
                        title = "主题标题",
                        replyNum = 12,
                        createTime = 1_700_000_000,
                        authorId = 7,
                        _abstract = listOf(Abstract(text = "正文")),
                    ),
                ),
                user_list = listOf(
                    User(id = 7, name = "u", nameShow = "作者", portrait = "p7"),
                ),
            ),
        )

        ktorfitContract(protobufExchange("/c/f/frs/page", response)).use { contract ->
            val api = contract.ktorfit.createOfficialProtobufTiebaApi()
            val decoded = api.frsPageFlow(body, "测试吧".encodeURLQueryComponent())

            val recorded = contract.harness.requests.single()
            assertEquals("POST", recorded.method)
            assertEquals("/c/f/frs/page", recorded.path)
            assertEquals("cmd=301001", recorded.query)
            assertEquals("%E6%B5%8B%E8%AF%95%E5%90%A7", recorded.header("forum_name"))

            val proto = recorded.multipartProto(FrsPageRequest.ADAPTER)
            // 有意分歧（§6）：`kw` 保持原始 UTF-8，`rn` 保持 30（参考客户端发 15）。
            assertEquals("测试吧", proto.data_?.kw)
            assertEquals(2, proto.data_?.pn)
            assertEquals(30, proto.data_?.rn)
            assertEquals(30, proto.data_?.rn_need)
            assertEquals("recom_flist", proto.data_?.st_type)
            assertEquals(1, proto.data_?.with_group)
            // load_type 不再固定 0：1 = 首屏/刷新，2 = 续页。
            assertEquals(2, proto.data_?.load_type)
            assertEquals(0, proto.data_?.sort_type)
            assertEquals("12.60.1.0", proto.data_?.common?._client_version)

            val topics = TiebaMapper.mapFrsPageResponseToTopics(decoded, "测试吧", "42")
            assertEquals(1, topics.size)
            assertEquals("900", topics.single().id)
            assertEquals("42", topics.single().channelId)
            assertEquals("测试吧", topics.single().channelName)
            assertEquals("主题标题", topics.single().title)
            assertEquals("正文", topics.single().content)
            assertEquals("作者", topics.single().author.name)
            assertEquals(12L, topics.single().commentCount)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun frsPageMapperDropsAdAndLiveCardsInsteadOfFabricatingTopics() = runTest {
        val response = FrsPageResponse(
            data_ = FrsPageResponseData(
                forum = com.huanchengfly.tieba.post.api.models.protos.frsPage.ForumInfo(
                    id = 42,
                    name = "测试吧",
                ),
                thread_list = listOf(
                    ThreadInfo(id = 900, title = "真主题", replyNum = 1, authorId = 7),
                    // 广告卡片：protobuf 里没有主题 id。
                    ThreadInfo(id = 0, title = "广告位", authorId = 0),
                    // 直播推荐卡：带 `ala_info`，参考客户端同样过滤。
                    ThreadInfo(
                        id = 901,
                        title = "直播推荐",
                        authorId = 7,
                        ala_info = com.huanchengfly.tieba.post.api.models.protos.AlaLiveInfo(
                            live_id = 5,
                            room_name = "直播间",
                        ),
                    ),
                ),
            ),
        )

        val topics = TiebaMapper.mapFrsPageResponseToTopics(response, "测试吧", "42")

        assertEquals(listOf("900"), topics.map { it.id })
        assertEquals("真主题", topics.single().title)
    }

    private fun protobufExchange(
        path: String,
        message: com.squareup.wire.Message<*, *>,
    ) = FixtureExchange(
        method = HttpMethod.Post,
        path = path,
        status = 200,
        bodyBytes = message.encode(),
        contentType = ContentType.Application.ProtoBuf,
    )
}
