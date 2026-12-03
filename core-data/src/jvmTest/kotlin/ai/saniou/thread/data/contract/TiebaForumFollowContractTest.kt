package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.TiebaChannelMembership
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createWebTiebaApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract coverage for the forum follow connector: the real Mini Tieba
 * `likeForum`/`unlikeForum` endpoints, form fields and the user-facing error text.
 */
class TiebaForumFollowContractTest {

    @Test
    fun followAndUnfollowUseTheRealEndpointsAndPinEveryFormField() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/forum/like",
                status = 200,
                body = """{"error_code":"0","error":null,"info":{"level_id":"6"}}""",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/forum/unlike",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            val membership = TiebaChannelMembership(
                api = contract.ktorfit.createMiniTiebaApi(),
                webApi = contract.ktorfit.createWebTiebaApi(),
                parameterProvider = fixtureTiebaParameterProvider(tbs = "fixture-tbs"),
            )

            membership.follow("42", "测试吧").getOrThrow()
            membership.unfollow("42", "测试吧").getOrThrow()

            val like = contract.harness.requests[0]
            assertEquals("POST", like.method)
            assertEquals("/c/c/forum/like", like.path)
            assertEquals(
                mapOf("fid" to "42", "kw" to "测试吧", "tbs" to "fixture-tbs"),
                like.formFields(),
            )

            val unlike = contract.harness.requests[1]
            assertEquals("/c/c/forum/unlike", unlike.path)
            assertEquals(
                mapOf("fid" to "42", "kw" to "测试吧", "tbs" to "fixture-tbs"),
                unlike.formFields(),
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun connectorErrorsBecomeFailureResultsInsteadOfFakeSuccess() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/forum/like",
                status = 200,
                body = """{"error_code":"340006","error":{"usermsg":"请先登录"}}""",
            ),
        ).use { contract ->
            val membership = TiebaChannelMembership(
                api = contract.ktorfit.createMiniTiebaApi(),
                webApi = contract.ktorfit.createWebTiebaApi(),
                parameterProvider = fixtureTiebaParameterProvider(),
            )

            val result = membership.follow("42", "测试吧")

            assertTrue(result.isFailure)
            assertEquals("请先登录", result.exceptionOrNull()?.message)
        }
    }
}
