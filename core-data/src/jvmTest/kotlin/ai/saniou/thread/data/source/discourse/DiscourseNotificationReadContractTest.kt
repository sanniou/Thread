package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.network.HttpStatusException
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The server half of inbox mark-read, at the HTTP boundary.
 *
 * The v2 Inbox writes the local row first and then asks the source's
 * `NotificationConnector`; that second call is the only request the read path adds.
 * These assertions pin its path, method and form body — `id=<server id>` for one row
 * and an empty body for "all read" — plus the failure shape the UI banner names.
 *
 * The adapter that decides *whether* a source gets this call (capability +
 * `{sourceId}:notif:{id}` parsing) is covered by
 * `composeApp/src/jvmTest/.../feature/wiring/DomainInboxDependenciesTest.kt`, which cannot
 * build this connector itself: its constructor is module-internal.
 */
class DiscourseNotificationReadContractTest {

    @Test
    fun markOneReadPutsTheServerNotificationIdAsAFormField() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/notifications/mark-read",
                200,
                "discourse/success.json",
            ),
        ).use { contract ->
            val connector = DiscourseNotificationConnector(contract.context())

            connector.markRead("9001").getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/notifications/mark-read", request.path)
            assertEquals(
                "application/x-www-form-urlencoded",
                request.bodyContentType?.substringBefore(';'),
            )
            assertEquals(mapOf("id" to "9001"), request.formFields())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun markAllReadPutsAnEmptyFormBody() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/notifications/mark-read",
                200,
                "discourse/success.json",
            ),
        ).use { contract ->
            val connector = DiscourseNotificationConnector(contract.context())

            // "全部已读" reaches the connector through markAllRead, which the v2 adapter
            // calls once per source that still has unread rows.
            connector.markAllRead().getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/notifications/mark-read", request.path)
            assertTrue(request.formFields().isEmpty())
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aRejectedMarkReadKeepsTheStatusSoTheBannerCanNameIt() = runBlocking {
        discourseKtorfitContract(
            FixtureExchange(
                HttpMethod.Put,
                "/notifications/mark-read",
                403,
                "discourse/rate-limited.json",
            ),
        ).use { contract ->
            val connector = DiscourseNotificationConnector(contract.context())

            val error = connector.markRead("9001").exceptionOrNull()

            assertIs<HttpStatusException>(error)
            assertEquals(403, error.statusCode)
            assertEquals("PUT", contract.harness.requests.single().method)
            contract.harness.assertExhausted()
        }
    }

    private fun KtorfitContract.context() =
        DiscourseConnectorContext(
            api = ktorfit.createDiscourseApi(),
            sourceId = "forum",
            sourceName = "Forum",
            baseUrl = "https://fixture.thread.test",
        )
}
