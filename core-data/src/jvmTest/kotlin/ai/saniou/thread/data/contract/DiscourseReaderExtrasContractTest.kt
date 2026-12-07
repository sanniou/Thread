package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscoursePostRevisionConnector
import ai.saniou.thread.data.source.discourse.DiscourseTopicLiveConnector
import ai.saniou.thread.data.source.discourse.DiscourseTopicSummaryConnector
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseChatAiApi
import ai.saniou.thread.domain.model.forum.TopicLiveKind
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wire contracts for the four reader features added in the 1.4 pass:
 *
 * - post revisions (`GET /posts/{id}/revisions/{version}.json`),
 * - AI topic summaries (`GET`/`POST /discourse-ai/summarization/t/{id}`),
 * - MessageBus long-poll (`POST /message-bus/{clientId}/poll`),
 * - typing presence (`GET /presence/get`, `POST /presence/update`).
 *
 * Every assertion is on the serialized request and on the mapped domain fact, never on a
 * captured fake: a wrong path, a JSON body where the server reads a form, or a missing
 * `stream=true` would all pass a state-only test while failing on a live site.
 */
class DiscourseReaderExtrasContractTest {

    private fun connectorContext(contract: KtorfitContract) = DiscourseConnectorContext(
        api = contract.ktorfit.createDiscourseApi(),
        sourceId = SOURCE_ID,
        sourceName = SOURCE_NAME,
        baseUrl = BASE_URL,
        chatAi = contract.ktorfit.createDiscourseChatAiApi(),
        httpClient = contract.client,
    )

    // ---------------------------------------------------------------------------------------------
    // Revisions
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theLatestRevisionIsReadFromTheLatestRouteAndKeepsTheNeighbourChain() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/posts/900/revisions/latest.json",
                200,
                body = REVISION_BODY,
            ),
        ).use { contract ->
            val revision = DiscoursePostRevisionConnector(connectorContext(contract))
                .latest("900")
                .getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/posts/900/revisions/latest.json", request.path)
            assertEquals(emptyMap(), request.queryParameters())

            assertEquals(3, revision.currentRevision)
            assertEquals(2, revision.previousRevision)
            assertNull(revision.nextRevision)
            assertEquals(5, revision.lastRevision)
            assertEquals(5, revision.versionCount)
            assertEquals("alice", revision.username)
            assertEquals("补上回滚步骤", revision.editReason)
            assertTrue(assertNotNull(revision.inlineDiff).contains("<ins>回滚</ins>"))
            assertEquals("旧标题", revision.titleChange?.previous)
            assertEquals("新标题", revision.titleChange?.current)
            assertTrue(revision.hasPrevious)
            assertTrue(!revision.hasNext)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun oneConcreteVersionTravelsInThePathAndANonPositiveVersionNeverLeaves() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/posts/900/revisions/2.json",
                200,
                body = REVISION_BODY,
            ),
        ).use { contract ->
            val connector = DiscoursePostRevisionConnector(connectorContext(contract))

            connector.revision("900", 2).getOrThrow()
            assertEquals("/posts/900/revisions/2.json", contract.harness.requests.single().path)

            val rejected = connector.revision("900", 0)
            assertTrue(rejected.isFailure)
            assertEquals(1, contract.harness.requests.size, "version 0 is rejected before a request")
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aHiddenRevisionIsFlaggedInsteadOfPrintedAsAnEmptyDiff() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/posts/901/revisions/latest.json",
                200,
                body = """{"post_id":901,"current_revision":4,"version_count":4,
                    "previous_hidden":true,"current_hidden":true,"diff_error":true}""",
            ),
        ).use { contract ->
            val revision = DiscoursePostRevisionConnector(connectorContext(contract))
                .latest("901")
                .getOrThrow()

            assertTrue(revision.previousHidden)
            assertTrue(revision.currentHidden)
            assertTrue(revision.diffError)
            assertNull(revision.inlineDiff, "a hidden diff has no body to print")
        }
    }

    // ---------------------------------------------------------------------------------------------
    // AI summaries
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theCachedSummaryIsAGetWithNoGenerationParameters() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/discourse-ai/summarization/t/42",
                200,
                body = SUMMARY_ENVELOPE,
            ),
        ).use { contract ->
            val summary = DiscourseTopicSummaryConnector(connectorContext(contract))
                .cached("42")
                .getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Get.value, request.method)
            assertEquals("/discourse-ai/summarization/t/42", request.path)
            assertEquals(emptyMap(), request.queryParameters())
            assertEquals("大家主要讨论了发布节奏。", summary?.text)
            assertEquals("v1", summary?.algorithm)
            assertEquals(true, summary?.canRegenerate)
            assertEquals(2, summary?.newPostsSinceSummary)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aMissingCacheIsNullAndNotAFailedRead() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/discourse-ai/summarization/t/42",
                404,
                body = """{"errors":["没有缓存"]}""",
            ),
        ).use { contract ->
            val cached = DiscourseTopicSummaryConnector(connectorContext(contract))
                .cached("42")
                .getOrThrow()

            assertNull(cached, "404 means the site has no summary yet")
        }
    }

    @Test
    fun generationPostsStreamTrueAndOnlyAsksToSkipTheAgeCheckOnRegeneration() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/t/42",
                200,
                body = SUMMARY_ENVELOPE,
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/t/42",
                200,
                body = SUMMARY_ENVELOPE,
            ),
        ).use { contract ->
            val connector = DiscourseTopicSummaryConnector(connectorContext(contract))

            connector.generate("42").getOrThrow()
            connector.generate("42", skipAgeCheck = true).getOrThrow()

            val requests = contract.harness.requests
            assertEquals(2, requests.size)
            assertEquals(
                mapOf("stream" to "true"),
                requests[0].formFields(),
                "a first generation must not bypass the cache",
            )
            assertEquals(
                mapOf("stream" to "true", "skip_age_check" to "true"),
                requests[1].formFields(),
            )
            assertTrue(
                requests.all { it.bodyContentType?.startsWith("application/x-www-form-urlencoded") == true },
                "the plugin reads form fields, not JSON",
            )
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aSiteWithoutThePluginFailsInsteadOfReturningAnEmptySummary() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/discourse-ai/summarization/t/42",
                404,
                body = """{"errors":["Not Found"]}""",
            ),
        ).use { contract ->
            val result = DiscourseTopicSummaryConnector(connectorContext(contract)).generate("42")

            assertTrue(result.isFailure)
            assertEquals(
                "/discourse-ai/summarization/t/42",
                contract.harness.requests.single().path,
            )
            assertTrue(result.exceptionOrNull()?.message.orEmpty().isNotBlank())
        }
    }

    // ---------------------------------------------------------------------------------------------
    // MessageBus / presence
    // ---------------------------------------------------------------------------------------------

    @Test
    fun thePollIsAFormPostWithOneFieldPerChannelAndAnIncrementingSequence() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/message-bus/client123/poll",
                200,
                body = """[{"channel":"/topic/42","message_id":7,
                    "data":{"type":"created","id":900,"post_number":12}},
                    {"channel":"/presence/discourse-presence/reply/42","message_id":8,
                    "data":{"entering_users":[{"id":3,"username":"bob"}]}}]""",
            ),
        ).use { contract ->
            val live = DiscourseTopicLiveConnector(connectorContext(contract), clientId = "client123")

            val poll = live.poll(
                mapOf(
                    "/topic/42" to -1L,
                    "/presence/discourse-presence/reply/42" to 5L,
                ),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(HttpMethod.Post.value, request.method)
            assertEquals("/message-bus/client123/poll", request.path)
            assertEquals(
                mapOf(
                    "/topic/42" to "-1",
                    "/presence/discourse-presence/reply/42" to "5",
                    "__seq" to "1",
                ),
                request.formFields(),
            )
            assertEquals("true", request.header("Dont-Chunk"))
            assertEquals(2, poll.messages.size)
            val created = poll.messages.first()
            assertEquals(TopicLiveKind.PostCreated, created.kind)
            assertEquals("900", created.postId)
            assertEquals(12L, created.postNumber)
            val typing = poll.messages.last()
            assertEquals(TopicLiveKind.Typing, typing.kind)
            assertEquals(listOf("bob"), typing.entering.map { it.username })
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aRateLimitIsASuccessfulPollWithTheServersBackoff() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/message-bus/client123/poll",
                429,
                body = "",
                responseHeaders = mapOf("Retry-After" to "17"),
            ),
        ).use { contract ->
            val poll = DiscourseTopicLiveConnector(connectorContext(contract), clientId = "client123")
                .poll(mapOf("/topic/42" to -1L))
                .getOrThrow()

            assertEquals(17, poll.retryAfterSeconds)
            assertTrue(poll.messages.isEmpty())
        }
    }

    @Test
    fun presenceReadsTheUnprefixedChannelAndTheTypingRoster() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Get,
                "/presence/get",
                200,
                body = """{"/discourse-presence/reply/42":{"message_id":9,"users":[
                    {"id":3,"username":"bob","name":"Bob","avatar_template":"/u/bob/{size}.png"}]}}""",
            ),
        ).use { contract ->
            val presence = DiscourseTopicLiveConnector(connectorContext(contract), clientId = "c")
                .presence("42")
                .getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals(
                mapOf("channels[]" to listOf("/discourse-presence/reply/42")),
                request.queryParameters(),
            )
            assertEquals(9L, presence.messageId)
            assertEquals("bob", presence.users.single().username)
            assertEquals("$BASE_URL/u/bob/48.png", presence.users.single().avatarUrl)
        }
    }

    @Test
    fun typingIsReportedWithTheSameClientIdThePollUses() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Post,
                "/presence/update",
                200,
                body = """{"/discourse-presence/reply/42":true}""",
            ),
        ).use { contract ->
            DiscourseTopicLiveConnector(connectorContext(contract), clientId = "client123")
                .reportTyping("42")
                .getOrThrow()

            assertEquals(
                mapOf(
                    "client_id" to "client123",
                    "present_channels[]" to "/discourse-presence/reply/42",
                ),
                contract.harness.requests.single().formFields(),
            )
        }
    }

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
        const val BASE_URL = "https://fixture.thread.test"

        const val REVISION_BODY = """
            {"post_id":900,"first_revision":1,"previous_revision":2,"current_revision":3,
             "last_revision":5,"current_version":5,"version_count":5,
             "username":"alice","display_username":"Alice","created_at":"2026-01-02T03:04:05Z",
             "edit_reason":"补上回滚步骤","can_edit":true,
             "title_changes":["旧标题","新标题"],
             "tags_changes":["alpha","alpha,beta"],
             "body_changes":{"inline":"<p>新增 <ins>回滚</ins> 步骤</p>"}}
        """

        const val SUMMARY_ENVELOPE = """
            {"ai_topic_summary":{"summarized_text":"大家主要讨论了发布节奏。","algorithm":"v1",
             "outdated":false,"can_regenerate":true,"new_posts_since_summary":2,
             "updated_at":"2026-01-02T03:04:05Z","done":true}}
        """
    }
}
