package ai.saniou.thread.data.repository

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.tiebaKtorfitContract
import ai.saniou.thread.data.source.tieba.TiebaChannelSign
import ai.saniou.thread.data.source.tieba.TiebaForumRuleService
import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.domain.model.forum.Channel
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Direct boundary tests for [ChannelActionRepositoryImpl]. The repository is a thin,
 * source-gated facade over the Tieba sign/rules services, so the tests pin the gate, the
 * success formatting and the remote error propagation.
 */
class ChannelActionRepositoryImplTest {

    @Test
    fun nonTiebaSourcesAreRejectedBeforeAnyRemoteCall() = runTest {
        val repository = unreachableRepository()

        val channel = testChannel("tieba")
        assertEquals(
            "当前源不支持签到",
            assertFailsWith<IllegalArgumentException> {
                repository.signChannel("nmb", channel)
            }.message,
        )
        assertEquals(
            "当前源不支持一键签到",
            assertFailsWith<IllegalArgumentException> {
                repository.signFavoriteChannels("nmb")
            }.message,
        )
        assertEquals(
            "当前源不支持吧规",
            assertFailsWith<IllegalArgumentException> {
                repository.getForumRules("nmb", "1")
            }.message,
        )
    }

    @Test
    fun signChannelFormatsTheTiebaResponse() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/sign",
                status = 200,
                body = """
                    {"error_code":"0","user_info":{"cont_sign_num":"5","sign_bonus_point":"8"}}
                """.trimIndent(),
            ),
        ).use { contract ->
            val repository = repository(
                miniApi = contract.ktorfit.createMiniTiebaApi(),
            )

            val message = repository.signChannel("tieba", testChannel("测试吧"))

            assertEquals("测试吧 签到成功 · 连续 5 天 · +8 经验", message)
            assertEquals(1, contract.harness.requests.size)
        }
    }

    @Test
    fun signChannelPropagatesTheRemoteError() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/c/c/forum/sign",
                status = 200,
                body = """{"error_code":"340006","error_msg":"需要验证码"}""",
            ),
        ).use { contract ->
            val repository = repository(miniApi = contract.ktorfit.createMiniTiebaApi())

            val error = assertFailsWith<IllegalStateException> {
                repository.signChannel("tieba", testChannel("测试吧"))
            }
            assertEquals("需要验证码", error.message)
        }
    }

    private fun repository(miniApi: MiniTiebaApi = unimplementedProxy()): ChannelActionRepositoryImpl {
        val provider = TiebaParameterProvider(NoopAccountRepository()).apply {
            // Pre-seed TBS so the sign path never refreshes credentials over the network.
            updateCredentials(bduss = "bduss", stoken = "stoken", tbs = "tbs")
        }
        val database = TestDb()
        val sign = TiebaChannelSign(
            miniApi = miniApi,
            officialApi = unimplementedProxy<OfficialTiebaApi>(),
            webApi = unimplementedProxy<WebTiebaApi>(),
            database = database.database,
            parameterProvider = provider,
        )
        val rules = TiebaForumRuleService(
            protobufApi = unimplementedProxy<OfficialProtobufTiebaApi>(),
            parameterProvider = provider,
        )
        return ChannelActionRepositoryImpl(sign, rules)
    }

    private fun unreachableRepository(): ChannelActionRepositoryImpl = repository()

    private fun testChannel(name: String) = Channel(
        id = "42",
        name = name,
        displayName = name,
        description = "",
        descriptionText = null,
        groupId = "g1",
        groupName = "Group",
        sourceName = "贴吧",
        sort = null,
        topicCount = null,
        postCount = null,
        autoDelete = null,
        sourceId = "tieba",
    )
}
