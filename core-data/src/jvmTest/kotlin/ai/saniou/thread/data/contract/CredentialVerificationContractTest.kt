package ai.saniou.thread.data.contract

import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.discourse.DiscourseConnectionConfig
import ai.saniou.thread.data.source.discourse.DiscourseConnectorContext
import ai.saniou.thread.data.source.discourse.DiscourseCredentialProvider
import ai.saniou.thread.data.source.discourse.DiscourseFeedConnector
import ai.saniou.thread.data.source.discourse.DiscourseLoginConnector
import ai.saniou.thread.data.source.discourse.DiscourseSource
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.data.source.nmb.NmbLoginConnector
import ai.saniou.thread.data.source.nmb.NmbSource
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.data.source.tieba.TiebaAccountMetadata
import ai.saniou.thread.data.source.tieba.TiebaLoginConnector
import ai.saniou.thread.data.source.tieba.TiebaSource
import ai.saniou.thread.data.source.tieba.serialize
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createWebTiebaApi
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.source.CredentialCheck
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.installDynamicHeader
import de.jensklingenberg.ktorfit.Ktorfit
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * A stored credential can only be called dead by the server that issued it.
 *
 * These tests drive the three real login connectors' `verify(account)` against a recording
 * HTTP boundary. They assert the **raw** outgoing credential (the shared contract harness
 * redacts cookie/api-key values, which would hide the one fact that matters here: verification
 * must present the account's stored value, not whatever key/cookie happens to be installed)
 * and that a refusal becomes `Rejected` while a transport failure is thrown instead of being
 * blamed on the account.
 */
class CredentialVerificationContractTest {

    @Test
    fun nmbVerifyProbesTheStoredHashAndAcceptsIt() = runTest {
        val engine = RecordingEngine(exchange("/Member/User/Cookie/index.html", NMB_SESSION_VALID))
        val connector = engine.nmbLoginConnector()

        val check = connector.verify(nmbAccount(value = "stored-hash"))

        assertEquals(CredentialCheck.Valid, check)
        val request = engine.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/Member/User/Cookie/index.html", request.path)
        assertEquals("userhash=stored-hash", request.cookie)
        assertEquals("XMLHttpRequest", request.headers["x-requested-with"])
        assertTrue(request.accept.orEmpty().contains("application/json"))
    }

    @Test
    fun nmbVerifyReportsTheSitesRefusalInItsOwnWords() = runTest {
        val engine = RecordingEngine(exchange("/Member/User/Cookie/index.html", NMB_SESSION_INVALID))
        val connector = engine.nmbLoginConnector()

        val check = connector.verify(nmbAccount(value = "stale-hash"))

        val rejected = assertIs<CredentialCheck.Rejected>(check)
        assertEquals("并没有权限访问_(:з」∠)_，请等待自动跳转", rejected.message)
        assertEquals("userhash=stale-hash", engine.requests.single().cookie)
    }

    @Test
    fun nmbVerifyThrowsOnTransportFailureInsteadOfBlamingTheCookie() = runTest {
        val engine = RecordingEngine(
            exchange("/Member/User/Cookie/index.html", "", status = 503),
        )
        val connector = engine.nmbLoginConnector()

        val error = assertFailsWith<IllegalStateException> {
            connector.verify(nmbAccount(value = "stored-hash"))
        }

        assertTrue(error.message.orEmpty().startsWith("无法校验饼干"))
    }

    @Test
    fun discourseVerifyPresentsTheAccountsKeyAndPutsTheInstalledOneBack() = runTest {
        val credentials = DiscourseCredentialProvider("discourse", "dev-key", NoAccountsForVerify)
        val engine = RecordingEngine(exchange("/session/current.json", DISCOURSE_SESSION_VALID))
        val connector = engine.discourseLoginConnector(credentials)

        val check = connector.verify(discourseAccount(value = "stored-key"))

        assertEquals(CredentialCheck.Valid, check)
        // The probe carried the account's key, not the development key installed at startup.
        assertEquals(listOf("stored-key"), engine.requests.map { it.userApiKey })
        assertEquals("dev-key", credentials.apiKey, "verification must not replace the installed key")
    }

    @Test
    fun discourseVerifyRejectsAKeyThatResolvesToNobodyAndStillRestoresTheKey() = runTest {
        val credentials = DiscourseCredentialProvider("discourse", "dev-key", NoAccountsForVerify)
        val engine = RecordingEngine(exchange("/session/current.json", DISCOURSE_SESSION_ANONYMOUS))
        val connector = engine.discourseLoginConnector(credentials)

        val check = connector.verify(discourseAccount(value = "revoked-key"))

        val rejected = assertIs<CredentialCheck.Rejected>(check)
        assertEquals("API Key 无效或已失效，请重新生成", rejected.message)
        assertEquals(listOf("revoked-key"), engine.requests.map { it.userApiKey })
        assertEquals("dev-key", credentials.apiKey)
    }

    @Test
    fun tiebaVerifySendsTheStoredBdussAndStokenToMyInfo() = runTest {
        val engine = RecordingEngine(
            exchange("/mo/q/newmoindex", TIEBA_MY_INFO_VALID, query = "need_user=1"),
        )
        val connector = engine.tiebaLoginConnector()

        val check = connector.verify(
            tiebaAccount(
                value = "stored-bduss",
                extraData = TiebaAccountMetadata(stoken = "stored-stoken").serialize(),
            ),
        )

        assertEquals(CredentialCheck.Valid, check)
        val request = engine.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/mo/q/newmoindex", request.path)
        assertEquals("need_user=1", request.query)
        assertEquals("BDUSS=stored-bduss; STOKEN=stored-stoken", request.cookie)
    }

    @Test
    fun tiebaVerifyWithoutAStokenStillProbesWithTheBduss() = runTest {
        val engine = RecordingEngine(
            exchange("/mo/q/newmoindex", TIEBA_MY_INFO_VALID, query = "need_user=1"),
        )
        val connector = engine.tiebaLoginConnector()

        val check = connector.verify(tiebaAccount(value = "stored-bduss", extraData = null))

        assertEquals(CredentialCheck.Valid, check)
        assertEquals("BDUSS=stored-bduss", engine.requests.single().cookie)
    }

    @Test
    fun tiebaVerifyRejectsACookieTheServerSaysIsNotLoggedIn() = runTest {
        val engine = RecordingEngine(
            exchange("/mo/q/newmoindex", TIEBA_MY_INFO_ANONYMOUS, query = "need_user=1"),
        )
        val connector = engine.tiebaLoginConnector()

        val check = connector.verify(tiebaAccount(value = "stale-bduss", extraData = null))

        val rejected = assertIs<CredentialCheck.Rejected>(check)
        assertEquals("贴吧 Cookie 未登录或已失效", rejected.message)
    }

    @Test
    fun aConnectorWithoutAProbeNeverPretendsTheCredentialIsValid() = runBlocking {
        val plain = object : LoginConnector {
            override val sourceId: String = "plain"
            override val strategy: LoginStrategy = LoginStrategy.Api(title = "plain")
            override suspend fun login(inputs: Map<String, String>): Account =
                error("not part of this test")
        }

        assertEquals(CredentialCheck.Unsupported, plain.verify(nmbAccount(value = "x")))
    }

    // ---- fixtures ----

    private fun nmbAccount(value: String) = Account(
        id = "nmb:$value",
        sourceId = "nmb",
        alias = null,
        value = value,
        uid = null,
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Instant.fromEpochMilliseconds(0),
        createdAt = Instant.fromEpochMilliseconds(0),
    )

    private fun discourseAccount(value: String) = nmbAccount(value).copy(
        id = "discourse:$value",
        sourceId = "discourse",
        uid = "42",
    )

    private fun tiebaAccount(value: String, extraData: String?) = nmbAccount(value).copy(
        id = "tieba:7",
        sourceId = "tieba",
        uid = "7",
        extraData = extraData,
    )

    private fun RecordingEngine.nmbLoginConnector(): NmbLoginConnector {
        val db = TestDb()
        val api = plainKtorfit.createNmbXdApi()
        val source = NmbSource(
            nmbXdApi = api,
            db = db.database,
            settingsRepository = SettingsRepositoryImpl(db.database),
            cdnManager = CdnManager(api),
        )
        return NmbLoginConnector(source, api)
    }

    private fun RecordingEngine.discourseLoginConnector(
        credentials: DiscourseCredentialProvider,
    ): DiscourseLoginConnector {
        // Production installs the key header from the provider itself
        // (`DiscourseSourceFactory.kt`), so the probe has to be observed through that same
        // dynamic header — a constant test header would pass even if verify never swapped it.
        val discourseKtorfit = SaniouKtorfit(
            FIXTURE_BASE_URL,
            SaniouHttpClient(engine) {
                installDynamicHeader("User-Api-Key") { credentials.apiKey }
            },
        )
        val db = TestDb().database
        val api = discourseKtorfit.createDiscourseApi()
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
                    baseUrl = FIXTURE_BASE_URL,
                ),
            ),
            connection = DiscourseConnectionConfig(
                sourceId = "discourse",
                displayName = "Discourse",
                baseUrl = FIXTURE_BASE_URL,
                sourceType = SourceType.DISCOURSE,
            ),
        )
        return DiscourseLoginConnector(
            source = source,
            credentialProvider = credentials,
            api = api,
            baseUrl = FIXTURE_BASE_URL.trimEnd('/'),
        )
    }

    private fun RecordingEngine.tiebaLoginConnector(): TiebaLoginConnector {
        val db = TestDb()
        val provider = fixtureTiebaParameterProvider()
        val source = TiebaSource(
            officialProtobufTiebaApiV11 = plainKtorfit.createOfficialProtobufTiebaApi(),
            officialProtobufTiebaApiV12 = plainKtorfit.createOfficialProtobufTiebaApi(),
            database = db.database,
            tiebaParameterProvider = provider,
            miniTiebaApi = plainKtorfit.createMiniTiebaApi(),
        )
        return TiebaLoginConnector(
            source = source,
            webApi = plainKtorfit.createWebTiebaApi(),
            parameterProvider = provider,
        )
    }

    private companion object {
        const val NMB_SESSION_VALID = """
            {"status":1,"info":"","url":"","user":{"user_hash":"hash-from-server","name":"匿名用户"}}
        """

        const val NMB_SESSION_INVALID = """
            {"info":"并没有权限访问_(:з」∠)_，请等待自动跳转","status":0,
             "url":"\/Member\/User\/Index\/login.html"}
        """

        const val DISCOURSE_SESSION_VALID = """
            {"current_user":{"id":42,"username":"zhangsan","name":"张三",
             "avatar_template":"/user_avatar/example.com/zhangsan/{size}/1.png"}}
        """

        const val DISCOURSE_SESSION_ANONYMOUS = """{"current_user":null}"""

        const val TIEBA_MY_INFO_VALID =
            """{"uid":7,"name":"user","name_show":"昵称","tbs":"fixture-tbs","is_login":true}"""

        const val TIEBA_MY_INFO_ANONYMOUS =
            """{"uid":0,"name":"","name_show":"","is_login":false}"""
    }
}

private const val FIXTURE_BASE_URL = "https://fixture.thread.test/"

/** One scripted response; [query] pins the encoded query when the endpoint has one. */
private class ScriptedResponse(
    val path: String,
    val body: String,
    val status: Int = 200,
    val query: String = "",
)

private fun exchange(path: String, body: String, status: Int = 200, query: String = "") =
    ScriptedResponse(path, body, status, query)

private class RawRequest(
    val method: String,
    val path: String,
    val query: String,
    val headers: Map<String, String>,
) {
    // Header names arrive with whatever case the connector declared (`cookie` for Tieba's
    // `@Header("cookie")`), so every lookup here is case-insensitive like HTTP itself.
    val cookie: String? get() = headers[HttpHeaders.Cookie.lowercase()]
    val userApiKey: String? get() = headers["user-api-key"]
    val accept: String? get() = headers[HttpHeaders.Accept.lowercase()]
}

/**
 * Records credentials exactly as they went out.
 *
 * The shared contract harness redacts cookie/api-key values, which is right for regression
 * fixtures and useless for "did we present the account's own secret" — this engine keeps them.
 */
private class RecordingEngine(vararg responses: ScriptedResponse) {
    private val pending = responses.toMutableList()
    private val recorded = mutableListOf<RawRequest>()

    val requests: List<RawRequest> get() = recorded.toList()
    val engine: MockEngine = MockEngine { request ->
        val match = pending.firstOrNull {
            it.path == request.url.encodedPath &&
                (it.query.isEmpty() || it.query == request.url.encodedQuery)
        } ?: error("Unexpected request ${request.method.value} ${request.url}")
        pending.remove(match)
        recorded += RawRequest(
            method = request.method.value,
            path = request.url.encodedPath,
            query = request.url.encodedQuery,
            headers = request.headers.entries().associate { (name, values) ->
                name.lowercase() to values.joinToString(", ")
            },
        )
        respond(
            content = match.body,
            status = HttpStatusCode.fromValue(match.status),
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

    val plainKtorfit: Ktorfit = SaniouKtorfit(FIXTURE_BASE_URL, SaniouHttpClient(engine))
}

private object NoAccountsForVerify : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
