package ai.saniou.thread.data.contract

import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.tieba.TiebaPostActionConnector
import ai.saniou.thread.data.source.tieba.TiebaSource
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createWebTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialTiebaApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The reader's 点赞 button goes through [TiebaPostActionConnector], which had no connector at
 * all before: `TiebaSource` advertised `hasUpvote` while `Di.kt` registered only a
 * `ReactionConnector`, so every floor's like failed on tap. These tests pin the real
 * `opAgree` request shape so the wiring cannot silently regress:
 *
 * - a floor like is `obj_type = 1` (topic is 3, 楼中楼 is 2 — TiebaLite
 *   `ThreadViewModel.kt:411,435`, `SubPostsViewModel.kt:128`);
 * - `op_type = 0` agrees and `1` cancels;
 * - a non-zero `error_code` becomes a failure instead of a success.
 */
class TiebaPostActionContractTest {

    @Test
    fun likingAFloorSendsObjTypeOneAndCancellingUsesOpTypeOne() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"0","error_msg":"","data":{"agree":{"score":"1"}}}""",
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"0","error_msg":"","data":{"agree":{"score":"0"}}}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider(
                    tbs = "fixture-tbs",
                    stoken = "fixture-stoken",
                    uid = "fixture-uid",
                )
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                connector.like(topicId = "100", postId = "101").getOrThrow()
                connector.unlike(topicId = "100", postId = "101").getOrThrow()

                val like = contract.harness.requests[0]
                assertEquals("/c/c/agree/opAgree", like.path)
                val likeFields = like.formFields()
                assertEquals("101", likeFields["post_id"])
                assertEquals("100", likeFields["thread_id"])
                assertEquals("1", likeFields["obj_type"])
                assertEquals("0", likeFields["op_type"])
                assertEquals("fixture-tbs", likeFields["tbs"])
                assertEquals("fixture-stoken", likeFields["stoken"])

                val cancel = contract.harness.requests[1]
                assertEquals("1", cancel.formFields()["op_type"])
                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun likingTheThreadItselfSendsObjTypeThree() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"0","error_msg":""}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider(tbs = "fixture-tbs")
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                // The reader passes the thread id as the post id for the original post, and
                // some payloads spell it `op-<threadId>`; both mean "the thread itself".
                connector.like(topicId = "100", postId = "100").getOrThrow()
                assertEquals("3", contract.harness.requests.single().formFields()["obj_type"])
            }
        }
    }

    @Test
    fun aServerErrorCodeBecomesAFailure() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/agree/opAgree",
                status = 200,
                body = """{"error_code":"110001","error_msg":"未登录"}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider()
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                val error = connector.like(topicId = "100", postId = "101").exceptionOrNull()

                assertTrue(error is IllegalStateException, error?.toString().orEmpty())
                assertTrue(error.message.orEmpty().contains("未登录"), error.message.orEmpty())
            }
        }
    }

    @Test
    fun reportingPointsAtTheOfficialPageInsteadOfFakingASubmission() = runTest {
        tiebaKtorfitContract().use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider()
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                assertTrue(connector.flagReasons().isFailure)
                assertTrue(connector.report(
                    ai.saniou.thread.domain.model.forum.PostReport(postId = "101", reasonId = 1),
                ).isFailure)
                assertTrue(connector.deletePost("101").isFailure)
            }
        }
    }

    @Test
    fun deletingOwnThreadSendsForumContextAndDeleteMyThreadFlag() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/bawu/delthread",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider(tbs = "fixture-tbs")
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                connector.deleteOwnPost(
                    topicId = "100",
                    postId = "100",
                    isOriginalPost = true,
                    channelId = "42",
                    channelName = "测试吧",
                ).getOrThrow()

                val request = contract.harness.requests.single()
                assertEquals("/c/c/bawu/delthread", request.path)
                val fields = request.formFields()
                assertEquals("42", fields["fid"])
                assertEquals("测试吧", fields["word"])
                assertEquals("100", fields["z"])
                // 1 is "this is mine", exactly what the reference sends for self threads.
                assertEquals("1", fields["delete_my_thread"])
                assertEquals("fixture-tbs", fields["tbs"])
            }
        }
    }

    @Test
    fun deletingOwnFloorSendsPostIdAndDeleteMyPostFlag() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/bawu/delpost",
                status = 200,
                body = """{"error_code":0,"error_msg":""}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider(tbs = "fixture-tbs")
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                connector.deleteOwnPost(
                    topicId = "100",
                    postId = "101",
                    isOriginalPost = false,
                    channelId = "42",
                    channelName = "测试吧",
                ).getOrThrow()

                val request = contract.harness.requests.single()
                assertEquals("/c/c/bawu/delpost", request.path)
                val fields = request.formFields()
                assertEquals("42", fields["fid"])
                assertEquals("测试吧", fields["word"])
                assertEquals("100", fields["z"])
                assertEquals("101", fields["pid"])
                assertEquals("0", fields["isfloor"])
                assertEquals("1", fields["delete_my_post"])
                assertEquals("fixture-tbs", fields["tbs"])
            }
        }
    }

    @Test
    fun aRefusedDeleteSurfacesTheServerMessage() = runTest {
        tiebaKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/c/c/bawu/delpost",
                status = 200,
                body = """{"error_code":4,"error_msg":"只能删除自己的帖子"}""",
            ),
        ).use { contract ->
            TestDb().use { db ->
                val parameterProvider = fixtureTiebaParameterProvider()
                val connector = TiebaPostActionConnector(
                    source = tiebaSource(db, contract, parameterProvider),
                    api = contract.ktorfit.createMiniTiebaApi(),
                    officialApi = contract.ktorfit.createOfficialTiebaApi(),
                    webApi = contract.ktorfit.createWebTiebaApi(),
                    parameterProvider = parameterProvider,
                )

                val error = connector.deleteOwnPost(
                    topicId = "100",
                    postId = "101",
                    isOriginalPost = false,
                    channelId = "42",
                    channelName = "测试吧",
                ).exceptionOrNull()

                assertTrue(error is IllegalStateException, error?.toString().orEmpty())
                assertTrue(
                    error.message.orEmpty().contains("只能删除自己的帖子"),
                    error.message.orEmpty(),
                )
            }
        }
    }

    private fun tiebaSource(
        db: TestDb,
        contract: KtorfitContract,
        parameterProvider: ai.saniou.thread.data.source.tieba.TiebaParameterProvider,
    ): TiebaSource = TiebaSource(
        officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
        officialProtobufTiebaApiV12 = contract.ktorfit.createOfficialProtobufTiebaApi(),
        database = db.database,
        tiebaParameterProvider = parameterProvider,
        miniTiebaApi = contract.ktorfit.createMiniTiebaApi(),
    )
}
