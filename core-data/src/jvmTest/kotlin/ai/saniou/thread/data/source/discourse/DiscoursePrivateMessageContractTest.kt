package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.http.HttpMethod

class DiscoursePrivateMessageContractTest {

    @Test
    fun mailboxesResolveTheCurrentUserAndMapPrivateMessageTopics() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                "discourse/session-current.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/topics/private-messages/alice.json",
                200,
                "discourse/private-messages.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/topics/private-messages-sent/alice.json",
                200,
                "discourse/private-messages.json",
            ),
            FixtureExchange(
                HttpMethod.Get,
                "/topics/private-messages-archive/alice.json",
                200,
                "discourse/private-messages.json",
            ),
        ).use { contract ->
            val connector = contract.privateMessageConnector()

            val inbox = connector.list(PrivateMessageFolder.Inbox, page = 0).getOrThrow()
            val sent = connector.list(PrivateMessageFolder.Sent, page = 2).getOrThrow()
            val archive = connector.list(PrivateMessageFolder.Archive, page = 1).getOrThrow()

            val topic = inbox.data.single()
            assertEquals("300", topic.id)
            assertEquals("Re: Deploy plan", topic.title)
            assertEquals("Forum", topic.channelName)
            assertEquals("forum", topic.sourceId)
            assertEquals("bob", topic.author.id)
            assertEquals("Bob", topic.author.name)
            assertEquals(
                "https://fixture.thread.test/user_avatar/forum/bob/80/2.png",
                topic.author.avatar,
            )
            assertEquals("https://fixture.thread.test/t/re-deploy-plan/300", topic.sourceUrl)
            assertNotNull(topic.lastReplyAt)
            assertEquals("1", inbox.nextCursor)
            assertNull(inbox.prevCursor)
            assertEquals("1", sent.prevCursor)
            assertEquals("3", sent.nextCursor)
            assertEquals("0", archive.prevCursor)
            assertEquals("2", archive.nextCursor)
            assertEquals(1, sent.data.size)
            assertEquals(1, archive.data.size)

            val requests = contract.harness.requests
            assertEquals(mapOf("page" to listOf("0")), requests[1].queryParameters())
            assertEquals(mapOf("page" to listOf("2")), requests[2].queryParameters())
            assertEquals(mapOf("page" to listOf("1")), requests[3].queryParameters())
            assertExhausted(contract)
        }
    }

    @Test
    fun composeCreatesAPrivateMessageTopicWithTheDocumentedFormFields() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/posts.json", 200, "discourse/post-created.json"),
        ).use { contract ->
            val connector = contract.privateMessageConnector()

            val result = connector.compose(
                targetRecipients = listOf("bob", "alice"),
                title = "Deploy plan",
                body = "Can you review it?",
                draftKey = "new_private_message_7",
            ).getOrThrow()

            assertEquals("forum", result.sourceId)
            assertEquals("501", result.postId)
            assertEquals("300", result.topicId)

            val fields = contract.harness.requests.single().formFields()
            assertEquals("Deploy plan", fields["title"])
            assertEquals("Can you review it?", fields["raw"])
            assertEquals("private_message", fields["archetype"])
            assertEquals("bob,alice", fields["target_recipients"])
            // The reference composer sends the sheet's draft key so the saved draft cannot
            // resurrect after the PM is published (`CFluxDo/lib/services/discourse/_utils.dart:52-72`).
            assertEquals("new_private_message_7", fields["draft_key"])
            assertExhausted(contract)
        }
    }

    @Test
    fun composeWithoutADraftKeyOmitsTheFieldInsteadOfSendingAnEmptyOne() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Post, "/posts.json", 200, "discourse/post-created.json"),
        ).use { contract ->
            val connector = contract.privateMessageConnector()

            connector.compose(
                targetRecipients = listOf("bob"),
                title = "Deploy plan",
                body = "Can you review it?",
            ).getOrThrow()

            val fields = contract.harness.requests.single().formFields()
            assertEquals("bob", fields["target_recipients"])
            assertNull(fields["draft_key"])
            assertExhausted(contract)
        }
    }

    @Test
    fun archiveAndMoveToInboxUseTopicStateEndpoints() = runBlocking {
        contract(
            FixtureExchange(HttpMethod.Put, "/t/300/archive-message.json", 200),
            FixtureExchange(HttpMethod.Put, "/t/300/move-to-inbox.json", 200),
        ).use { contract ->
            val connector = contract.privateMessageConnector()

            connector.archive("300", archive = true).getOrThrow()
            connector.archive("300", archive = false).getOrThrow()

            assertEquals(2, contract.harness.requests.size)
            assertTrue(contract.harness.requests.all { it.queryParameters().isEmpty() })
            assertExhausted(contract)
        }
    }

    @Test
    fun missingCurrentUserFailsWithoutInventingAMailboxName() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/session/current.json",
                200,
                body = """{"current_user":null}""",
            ),
        ).use { contract ->
            val connector = contract.privateMessageConnector()

            val error = runCatching {
                connector.list(PrivateMessageFolder.Inbox).getOrThrow()
            }.exceptionOrNull()

            assertNotNull(error)
            assertTrue(error.message.orEmpty().contains("current user"))
            assertExhausted(contract)
        }
    }

    @Test
    fun participantsComeFromAllowedUsersAndMutationsUseTheDocumentedForms() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/t/300.json",
                200,
                body = """
                    {
                      "id": 300,
                      "title": "Deploy plan",
                      "details": {
                        "allowed_users": [
                          {
                            "id": 2,
                            "username": "bob",
                            "name": "Bob",
                            "avatar_template": "/user_avatar/forum/bob/{size}/2.png"
                          },
                          {
                            "id": 3,
                            "username": "carol",
                            "name": null,
                            "avatar_template": "/user_avatar/forum/carol/{size}/3.png"
                          }
                        ]
                      }
                    }
                """.trimIndent(),
            ),
            FixtureExchange(
                HttpMethod.Post,
                "/t/300/invite.json",
                200,
                body = """{"id":4,"username":"dave","name":"Dave"}""",
            ),
            FixtureExchange(HttpMethod.Put, "/t/300/remove-allowed-user.json", 200),
        ).use { contract ->
            val connector = contract.privateMessageConnector()
            assertTrue(connector.supportsParticipantManagement)

            val participants = connector.participants("300").getOrThrow()
            assertEquals(listOf("bob", "carol"), participants.map { it.username })
            assertEquals("2", participants.first().userId)
            assertEquals("Bob", participants.first().name)
            assertEquals("carol", participants[1].displayName)

            connector.addParticipant("300", " dave ").getOrThrow()
            connector.removeParticipant("300", "bob").getOrThrow()

            val invite = contract.harness.requests[1].formFields()
            assertEquals("dave", invite["user"])
            val remove = contract.harness.requests[2].formFields()
            assertEquals("bob", remove["username"])
            assertExhausted(contract)
        }
    }

    @Test
    fun participantMutationRejectsABlankUsernameWithoutCallingTheServer() = runBlocking {
        contract().use { contract ->
            val connector = contract.privateMessageConnector()

            val failure = connector.addParticipant("300", "   ").exceptionOrNull()

            assertTrue(failure is IllegalArgumentException, failure?.toString().orEmpty())
            assertEquals(0, contract.harness.requests.size)
        }
    }

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun assertExhausted(contract: KtorfitContract) = contract.harness.assertExhausted()

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.privateMessageConnector(): DiscoursePrivateMessageConnector =
        DiscoursePrivateMessageConnector(
            DiscourseConnectorContext(
                api = api,
                sourceId = SOURCE_ID,
                sourceName = SOURCE_NAME,
                baseUrl = "https://fixture.thread.test",
            ),
        )

    private companion object {
        const val SOURCE_ID = "forum"
        const val SOURCE_NAME = "Forum"
    }
}
