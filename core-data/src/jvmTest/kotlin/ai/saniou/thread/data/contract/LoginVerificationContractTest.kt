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
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.AccountRepository
import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Pins the one rule a login connector must never break: a credential is stored only after the
 * server itself confirmed it belongs to somebody.
 *
 * Both NMB and Discourse used to persist whatever the user typed — any non-blank cookie, any API
 * key — and report success. The failure then surfaced on the next real action, far from the login
 * form. These tests drive the connectors against a recorded HTTP boundary, so the probe request is
 * asserted as a wire shape rather than trusted as a method call.
 */
class LoginVerificationContractTest {

    // ---- NMB ----

    @Test
    fun nmbLoginProbesTheCandidateCookieBeforeStoringIt() = runTest {
        nmbContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/Member/User/Cookie/index.html",
                status = 200,
                body = NMB_SESSION_VALID,
            ),
        ).use { contract ->
            val account = contract.nmbLoginConnector().login(mapOf("cookie" to "abc123"))

            val request = contract.harness.requests.single()
            assertEquals("GET", request.method)
            assertEquals("/Member/User/Cookie/index.html", request.path)
            assertEquals("XMLHttpRequest", request.header("X-Requested-With"))
            // The shared client also advertises its own content types; the probe's is present.
            assertTrue(request.header("Accept").orEmpty().contains("application/json"))
            // The harness redacts credential values but keeps the header, which is the proof
            // the probe carried a cookie of its own instead of the stored account's.
            assertTrue(
                request.headers.keys.any { it.equals("cookie", ignoreCase = true) },
                "the probe must send a Cookie header",
            )
            assertEquals("<redacted>", request.header("Cookie"))

            assertEquals("abc123", account.value)
            assertEquals("hash-from-server", account.uid)
            assertEquals("匿名用户", account.alias)
        }
    }

    @Test
    fun nmbLoginRejectsACookieTheSiteDoesNotRecognise() = runTest {
        nmbContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/Member/User/Cookie/index.html",
                status = 200,
                body = NMB_SESSION_INVALID,
            ),
        ).use { contract ->
            val error = assertFailsWith<IllegalArgumentException> {
                contract.nmbLoginConnector().login(mapOf("cookie" to "bogus"))
            }

            // The server's own words are the message: it says why the cookie was refused.
            assertEquals("并没有权限访问_(:з」∠)_，请等待自动跳转", error.message)
        }
    }

    @Test
    fun nmbLoginAcceptsAValidCookieEvenWhenTheSiteOmitsTheUserObject() = runTest {
        nmbContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/Member/User/Cookie/index.html",
                status = 200,
                body = """{"status":1,"info":"","url":""}""",
            ),
        ).use { contract ->
            val account = contract.nmbLoginConnector().login(mapOf("cookie" to "abc123"))

            // A strict `status == 1 && user != null` rule would turn a future success shape into
            // a login lockout; only an explicit refusal may reject a cookie.
            assertEquals("abc123", account.value)
            assertEquals(null, account.uid)
        }
    }

    @Test
    fun nmbLoginKeepsAnExplicitAliasOverTheServerName() = runTest {
        nmbContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/Member/User/Cookie/index.html",
                status = 200,
                body = NMB_SESSION_VALID,
            ),
        ).use { contract ->
            val account = contract.nmbLoginConnector().login(
                mapOf("cookie" to "abc123", "alias" to "小号"),
            )

            assertEquals("小号", account.alias)
        }
    }

    // ---- Discourse ----

    @Test
    fun discourseLoginProbesTheCandidateKeyAndAdoptsTheServerIdentity() = runTest {
        discourseContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/session/current.json",
                status = 200,
                body = DISCOURSE_SESSION_VALID,
            ),
        ).use { contract ->
            val credentials = DiscourseCredentialProvider("discourse", null, NoAccounts)
            val account = DiscourseLoginConnector(
                source = contract.discourseSource(),
                credentialProvider = credentials,
                api = contract.ktorfit.createDiscourseApi(),
                baseUrl = BASE_URL.trimEnd('/'),
            ).login(mapOf("apiKey" to "good-key"))

            val request = contract.harness.requests.single()
            assertEquals("GET", request.method)
            assertEquals("/session/current.json", request.path)
            assertEquals("good-key", credentials.apiKey, "the key must be installed for the probe")

            assertEquals("good-key", account.value)
            assertEquals("42", account.uid)
            assertEquals("张三", account.alias)
            assertEquals(
                "https://forum.example.com/user_avatar/example.com/zhangsan/96/1.png",
                account.avatar,
            )
        }
    }

    @Test
    fun discourseLoginRejectsAKeyThatResolvesToNoUser() = runTest {
        discourseContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/session/current.json",
                status = 200,
                body = DISCOURSE_SESSION_ANONYMOUS,
            ),
        ).use { contract ->
            val credentials = DiscourseCredentialProvider("discourse", "previous-key", NoAccounts)

            assertFailsWith<IllegalArgumentException> {
                DiscourseLoginConnector(
                    source = contract.discourseSource(),
                    credentialProvider = credentials,
                    api = contract.ktorfit.createDiscourseApi(),
                    baseUrl = BASE_URL.trimEnd('/'),
                ).login(mapOf("apiKey" to "bad-key"))
            }

            // A rejected key must not replace the credential that was working before.
            assertEquals("previous-key", credentials.apiKey)
        }
    }

    // ---- fixtures ----

    private fun nmbContract(vararg exchanges: FixtureExchange): KtorfitContract =
        ktorfitContract(*exchanges, baseUrl = NMB_BASE_URL)

    private fun discourseContract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges, baseUrl = BASE_URL)

    private fun KtorfitContract.nmbLoginConnector(): NmbLoginConnector {
        val db = TestDb()
        val api = ktorfit.createNmbXdApi()
        val source = NmbSource(
            nmbXdApi = api,
            db = db.database,
            settingsRepository = SettingsRepositoryImpl(db.database),
            cdnManager = CdnManager(api),
        )
        return NmbLoginConnector(source, api)
    }

    private fun KtorfitContract.discourseSource(): DiscourseSource {
        val db = TestDb().database
        val api = ktorfit.createDiscourseApi()
        return DiscourseSource(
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
    }

    private object NoAccounts : AccountRepository {
        override fun getCurrentAccounts() = flowOf(emptyList<Account>())
        override fun getAccounts(sourceId: String) = flowOf(emptyList<Account>())
        override fun getCurrentAccount(sourceId: String) = flowOf(null as Account?)
        override suspend fun addAccount(account: Account) = Unit
        override suspend fun updateAccount(account: Account) = Unit
        override suspend fun deleteAccount(id: String) = Unit
        override suspend fun switchAccount(sourceId: String, id: String) = Unit
    }

    private companion object {
        const val NMB_BASE_URL = "https://www.nmbxd1.com/"
        const val BASE_URL = "https://forum.example.com/"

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
    }
}
