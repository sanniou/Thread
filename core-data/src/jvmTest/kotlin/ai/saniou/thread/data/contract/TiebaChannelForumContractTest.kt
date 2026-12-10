package ai.saniou.thread.data.contract

import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.tieba.TiebaChannelBrowse
import ai.saniou.thread.data.source.tieba.TiebaChannelHistory
import ai.saniou.thread.data.source.tieba.TiebaChannelRoster
import ai.saniou.thread.data.source.tieba.TiebaChannelSign
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.ChannelTopicSort
import com.huanchengfly.tieba.post.api.models.protos.BawuRoleDes
import com.huanchengfly.tieba.post.api.models.protos.BawuRoleInfoPub
import com.huanchengfly.tieba.post.api.models.protos.BawuTeam
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.HistoryForumInfo
import com.huanchengfly.tieba.post.api.models.protos.Page
import com.huanchengfly.tieba.post.api.models.protos.ThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.frsPage.Classify
import com.huanchengfly.tieba.post.api.models.protos.frsPage.ForumInfo
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequest
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponse
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponseData
import com.huanchengfly.tieba.post.api.models.protos.frsPage.SignInfo
import com.huanchengfly.tieba.post.api.models.protos.frsPage.SignUser
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoRequest
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoResponse
import com.huanchengfly.tieba.post.api.models.protos.getBawuInfo.GetBawuInfoResponseData
import com.huanchengfly.tieba.post.api.models.protos.getHistoryForum.GetHistoryForumRequest
import com.huanchengfly.tieba.post.api.models.protos.getHistoryForum.GetHistoryForumResponse
import com.huanchengfly.tieba.post.api.models.protos.getHistoryForum.GetHistoryForumResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import com.squareup.wire.Message
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Request-shape contract for the forum-family Tieba endpoints: `frsPage` filters
 * (`sort_type`/`cid`/`is_good`), per-forum `forum/sign`, and `getBawuInfo`.
 *
 * Assertions are on the serialized multipart protobuf/form fields, not on captured arguments,
 * so a future refactor that drops `is_good` or sends a zero `cid` fails here.
 */
class TiebaChannelForumContractTest {

    // ---- frsPage with a classify bucket: sort_type + cid + is_good + side payload ----

    @Test
    fun browseSendsSortClassifyAndMapsClassifyAndSignMeta() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/frs/page",
                FrsPageResponse(
                    error = Error(error_code = 0),
                    data_ = FrsPageResponseData(
                        forum = ForumInfo(
                            id = 42,
                            name = "测试吧",
                            good_classify = listOf(
                                Classify(name = "攻略", id = 1, class_id = 7, class_name = "攻略"),
                            ),
                            sign_in_info = SignInfo(
                                user_info = SignUser(is_sign_in = 1, cont_sign_num = 5),
                            ),
                        ),
                        page = Page(has_more = 1, current_page = 1, total_page = 2),
                        thread_list = listOf(ThreadInfo(id = 99, title = "主题")),
                    ),
                ),
            ),
        ).use { contract ->
            val browse = TiebaChannelBrowse(
                protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                parameterProvider = provider,
            )

            val result = browse.browse(
                channelId = "42",
                channelName = "测试吧",
                sort = ChannelTopicSort.SendTime,
                classifyId = "7",
                request = PageRequest(
                    limit = 30,
                    queryFingerprint = "channel",
                ),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/c/f/frs/page", request.path)
            val proto = request.multipartProto(FrsPageRequest.ADAPTER).data_
            assertNotNull(proto)
            assertEquals("测试吧", proto.kw)
            // 1 = 发贴时间；0 would silently keep reply-time order.
            assertEquals(1, proto.sort_type)
            // cid + is_good=1 are the essence bucket; cid=0 lists the whole forum.
            assertEquals(7, proto.cid)
            assertEquals(1, proto.is_good)
            assertEquals(1, proto.pn)

            assertEquals(listOf("99"), result.page.items.map { it.id })
            assertTrue(result.page.hasMore)
            assertEquals("7", result.meta?.classifies?.single()?.id)
            assertEquals("攻略", result.meta?.classifies?.single()?.name)
            assertEquals(true, result.meta?.signedIn)
            assertEquals(5, result.meta?.signStreakDays)
            contract.harness.assertExhausted()
        }
    }

    // ---- forum/sign: kw + tbs, streak/bonus/rank read from the ack ----

    @Test
    fun signSendsForumNameAndTbsAndReadsServerStreak() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                FixtureExchange(
                    method = HttpMethod.Post,
                    path = "/c/c/forum/sign",
                    status = 200,
                    body = """
                        {"error_code":"0","user_info":{
                          "cont_sign_num":"12","sign_bonus_point":"8","user_sign_rank":"31"
                        }}
                    """.trimIndent(),
                ),
            ).use { contract ->
                val sign = TiebaChannelSign(
                    miniApi = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = unimplementedProxy<OfficialTiebaApi>(),
                    webApi = unimplementedProxy<WebTiebaApi>(),
                    database = db.database,
                    parameterProvider = fixtureTiebaParameterProvider(),
                )

                val result = sign.sign("42", "测试吧").getOrThrow()

                val request = contract.harness.requests.single()
                assertEquals("/c/c/forum/sign", request.path)
                val fields = request.formFields()
                assertEquals("测试吧", fields["kw"])
                assertEquals("fixture-tbs", fields["tbs"])

                assertEquals(12, result.streakDays)
                assertEquals(8, result.bonusPoints)
                assertEquals(31, result.rank)
                contract.harness.assertExhausted()
            }
        }
    }

    // ---- getBawuInfo: V12 + common + forum_id, roles mapped from the payload ----

    @Test
    fun rosterSendsForumIdOnV12AndMapsServerRoles() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/forum/getBawuInfo",
                GetBawuInfoResponse(
                    error = Error(error_code = 0),
                    data_ = GetBawuInfoResponseData(
                        bawu_team_info = BawuTeam(
                            total_num = 1,
                            bawu_team_list = listOf(
                                BawuRoleDes(
                                    role_name = "吧主",
                                    role_info = listOf(
                                        BawuRoleInfoPub(
                                            user_id = 11,
                                            user_name = "alice",
                                            name_show = "Alice",
                                            portrait = "portrait-1",
                                            user_level = 5,
                                            level_name = "Lv5",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        ).use { contract ->
            val roster = TiebaChannelRoster(
                protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                parameterProvider = provider,
            )

            val result = roster.getRoster("42").getOrThrow()

            val recorded = contract.harness.requests.single()
            assertEquals("cmd=301007&format=protobuf", recorded.query)
            assertEquals("12.60.1.0", recorded.multipartField("_client_version"))
            val proto = recorded.multipartProto(GetBawuInfoRequest.ADAPTER).data_
            assertNotNull(proto)
            assertEquals(42L, proto.forum_id)
            assertNotNull(proto.common, "getBawuInfo must carry `common`")

            val member = result.members.single()
            assertEquals("Alice", member.name)
            assertEquals("吧主", member.roleName)
            assertEquals("11", member.userId)
            assertEquals(5, member.level)
            assertEquals(1, result.totalStaff)
            contract.harness.assertExhausted()
        }
    }

    // ---- gethistoryforum: cmd + empty history param, rows mapped to 最近访问 ----

    @Test
    fun historyForumSendsCmdAndMapsRecentBoards() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/forum/gethistoryforum",
                GetHistoryForumResponse(
                    error = Error(error_code = 0),
                    data_ = GetHistoryForumResponseData(
                        history_forum = listOf(
                            HistoryForumInfo(forum_id = 42, forum_name = "测试吧", avatar = "abc"),
                        ),
                        this_week_forums = listOf(
                            HistoryForumInfo(forum_id = 43, forum_name = "周榜吧"),
                        ),
                    ),
                ),
            ),
        ).use { contract ->
            val history = TiebaChannelHistory(
                protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                parameterProvider = provider,
            )

            val result = history.getRecentChannels().getOrThrow()

            val recorded = contract.harness.requests.single()
            assertEquals("/c/f/forum/gethistoryforum", recorded.path)
            assertEquals("cmd=309601&format=protobuf", recorded.query)
            val proto = recorded.multipartProto(GetHistoryForumRequest.ADAPTER).data_
            assertNotNull(proto)
            assertEquals("", proto.history)
            assertNotNull(proto.common, "gethistoryforum must carry `common` and stoken")

            assertEquals(listOf("42", "43"), result.map { it.id })
            assertEquals("测试吧", result.first().name)
            assertEquals("最近访问", result.first().groupName)
            contract.harness.assertExhausted()
        }
    }

    private fun protobuf(path: String, message: Message<*, *>) = FixtureExchange(
        method = HttpMethod.Post,
        path = path,
        status = 200,
        bodyBytes = message.encode(),
        contentType = ContentType.Application.ProtoBuf,
    )

    private inline fun <reified T> unimplementedProxy(): T = Proxy.newProxyInstance(
        T::class.java.classLoader,
        arrayOf(T::class.java),
    ) { _, method, _ ->
        throw UnsupportedOperationException("${T::class.simpleName}.${method.name} not stubbed")
    } as T
}
