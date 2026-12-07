package ai.saniou.thread.data.contract

import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.discourse.DiscourseConnectionConfig
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscourseCredentialProvider
import ai.saniou.thread.data.source.discourse.DiscourseFeedConnector
import ai.saniou.thread.data.source.discourse.DiscourseLoginConnector
import ai.saniou.thread.data.source.discourse.DiscourseSource
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.installDynamicHeader
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Revoking a credential is a server-side, irreversible action, so it needs the same proof as
 * login: the request must really go out, with the account's own key, and only the site's success
 * may be reported as success.
 *
 * The route is `POST /user-api-key/revoke`, the one the reference client uses
 * (`docs/reference/cfluxdo-inventory.md:164`) and the only `user-api-key` write that exists
 * without an admin key. Discourse authenticates it with the key in `User-Api-Key`, which the
 * production client installs from the credential provider (`DiscourseSourceFactory.kt`), so the
 * test observes that same dynamic header rather than a constant.
 */
class CredentialRevocationContractTest {

    @Test
    fun revokePostsToTheUserApiKeyRouteWithTheAccountsKey() = runTest {
        val credentials = DiscourseCredentialProvider("discourse", "dev-key", NoAccountsForRevoke)
        val engine = Engine(
            path = "/user-api-key/revoke",
            status = 200,
            body = """{"success":"OK"}""",
        )
        val connector = engine.connector(credentials)

        val result = connector.revoke(discourseAccount(value = "stored-key"))

        assertTrue(result.isSuccess)
        val request = engine.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/user-api-key/revoke", request.path)
        assertEquals("stored-key", request.userApiKey)
        assertEquals("dev-key", credentials.apiKey, "the installed key must be put back")
    }

    @Test
    fun aRefusedRevokeIsAFailureAndStillRestoresTheKey() = runTest {
        val credentials = DiscourseCredentialProvider("discourse", "dev-key", NoAccountsForRevoke)
        val engine = Engine(
            path = "/user-api-key/revoke",
            status = 403,
            body = """{"errors":["不支持的凭据"]}""",
        )
        val connector = engine.connector(credentials)

        val result = connector.revoke(discourseAccount(value = "stored-key"))

        assertTrue(result.isFailure)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty().startsWith("站点未确认注销"),
            "got ${result.exceptionOrNull()?.message}",
        )
        assertEquals("dev-key", credentials.apiKey)
    }

    @Test
    fun onlyDiscourseDeclaresRevokeSupport() {
        val credentials = DiscourseCredentialProvider("discourse", null, NoAccountsForRevoke)
        val engine = Engine(path = "/session/current.json", status = 200, body = "{}")

        assertTrue(engine.connector(credentials).supportsRevoke)
        val plain = object : ai.saniou.thread.domain.source.LoginConnector {
            override val sourceId: String = "nmb"
            override val strategy =
                ai.saniou.thread.domain.model.user.LoginStrategy.Api(title = "nmb")
            override suspend fun login(inputs: Map<String, String>): Account =
                error("not used")
        }
        assertFalse(plain.supportsRevoke)
    }

    @Test
    fun aRevokeForAnotherSourceIsRejectedBeforeAnyRequest() = runTest {
        val credentials = DiscourseCredentialProvider("discourse", "dev-key", NoAccountsForRevoke)
        val engine = Engine(path = "/user-api-key/revoke", status = 200, body = """{"success":"OK"}""")
        val connector = engine.connector(credentials)

        val result = connector.revoke(discourseAccount(value = "stored-key").copy(sourceId = "other"))

        assertTrue(result.isFailure)
        assertIs<IllegalArgumentException>(result.exceptionOrNull())
        assertTrue(engine.requests.isEmpty())
    }

    // ---- fixtures ----

    private fun discourseAccount(value: String) = Account(
        id = "discourse:$value",
        sourceId = "discourse",
        alias = "张三",
        value = value,
        uid = "42",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Instant.fromEpochMilliseconds(0),
        createdAt = Instant.fromEpochMilliseconds(0),
    )

    private fun Engine.connector(credentials: DiscourseCredentialProvider): DiscourseLoginConnector {
        val ktorfit = SaniouKtorfit(
            BASE_URL,
            SaniouHttpClient(engine) {
                installDynamicHeader("User-Api-Key") { credentials.apiKey }
            },
        )
        val db = TestDb().database
        val api = ktorfit.createDiscourseApi()
        val source = DiscourseSource(
            api = api,
            cache = SqlDelightSourceCache(db),
            db = db,
            settingsRepository = SettingsRepositoryImpl(db),
            feedConnector = DiscourseFeedConnector(
                DiscourseConnectorContext(
                    api = api,
                    sourceId = "discourse",
                    sourceName = "Discourse",
                    baseUrl = BASE_URL,
                ),
            ),
            connection = DiscourseConnectionConfig(
                sourceId = "discourse",
                displayName = "Discourse",
                baseUrl = BASE_URL,
                sourceType = SourceType.DISCOURSE,
            ),
        )
        return DiscourseLoginConnector(
            source = source,
            credentialProvider = credentials,
            api = api,
            baseUrl = BASE_URL.trimEnd('/'),
        )
    }

    private companion object {
        const val BASE_URL = "https://fixture.thread.test/"
    }
}

private class RecordedCall(val method: String, val path: String, val userApiKey: String?)

/** Records the key header as sent (the shared harness redacts it). */
private class Engine(path: String, status: Int, body: String) {
    private val expectedPath = path
    private val status = status
    private val body = body
    private val recorded = mutableListOf<RecordedCall>()

    val requests: List<RecordedCall> get() = recorded.toList()

    val engine: MockEngine = MockEngine { request ->
        recorded += RecordedCall(
            method = request.method.value,
            path = request.url.encodedPath,
            userApiKey = request.headers["User-Api-Key"],
        )
        check(request.url.encodedPath == expectedPath) {
            "Unexpected request ${request.method.value} ${request.url}"
        }
        respond(
            content = body,
            status = HttpStatusCode.fromValue(status),
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
}

private object NoAccountsForRevoke : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
