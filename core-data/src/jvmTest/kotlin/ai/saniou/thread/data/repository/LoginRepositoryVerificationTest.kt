package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.activity.IdentityValidity
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.source.CredentialCheck
import ai.saniou.thread.domain.source.CredentialRejectedException
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.LoginConnector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * `LoginRepository.verify` is the only place that may decide an account is expired.
 *
 * The assertions are on the **persisted** identity record (`IdentityRepositoryImpl` over a real
 * SQLDelight-backed settings row), not on the connector stub's captured arguments: a rejected
 * credential must leave `EXPIRED` + the server's own words behind, a transport failure must
 * leave the previous `VALID` record alone, and a connector without a probe must not write at all.
 */
class LoginRepositoryVerificationTest {

    @Test
    fun aValidCredentialRefreshesThePersistedIdentityWithoutExpiringIt() = runBlocking {
        TestDb().use { db ->
            val identities = identities(db)
            val repository = repository(
                db,
                identities,
                VerificationStub { CredentialCheck.Valid },
            )

            val result = repository.verify(storedAccount())

            assertTrue(result.isSuccess)
            val status = identities.observe().first().single()
            assertEquals(IdentityValidity.VALID, status.validity)
            assertNull(status.message)
            assertTrue(status.lastValidatedAtEpochMillis ?: 0 > 0)
        }
    }

    @Test
    fun aRejectedCredentialPersistsExpiredWithTheServersMessage() = runBlocking {
        TestDb().use { db ->
            val identities = identities(db)
            val repository = repository(
                db,
                identities,
                VerificationStub { CredentialCheck.Rejected("贴吧 Cookie 未登录或已失效") },
            )

            val result = repository.verify(storedAccount())

            assertTrue(result.isFailure)
            assertIs<CredentialRejectedException>(result.exceptionOrNull())
            assertEquals("贴吧 Cookie 未登录或已失效", result.exceptionOrNull()?.message)
            val status = identities.observe().first().single()
            assertEquals(IdentityValidity.EXPIRED, status.validity)
            assertEquals("贴吧 Cookie 未登录或已失效", status.message)
        }
    }

    @Test
    fun aTransportFailureFailsTheCallButNeverExpiresAWorkingAccount() = runBlocking {
        TestDb().use { db ->
            val identities = identities(db)
            val repository = repository(
                db,
                identities,
                VerificationStub { throw IllegalStateException("网络不可达") },
            )

            val result = repository.verify(storedAccount())

            assertTrue(result.isFailure)
            assertEquals("网络不可达", result.exceptionOrNull()?.message)
            val status = identities.observe().first().single()
            assertEquals(
                IdentityValidity.VALID,
                status.validity,
                "a dead tunnel must not be reported as an expired credential",
            )
            assertNull(status.message)
        }
    }

    @Test
    fun aConnectorWithoutAProbeFailsHonestlyAndWritesNothing() = runBlocking {
        TestDb().use { db ->
            val identities = identities(db)
            val repository = LoginRepositoryImpl(
                registry = DefaultConnectorRegistry(
                    sources = emptySet(),
                    loginConnectors = setOf(PlainLoginStub),
                ),
                accountRepository = AccountRepositoryImpl(db.database),
                identityRepository = identities,
            )

            val result = repository.verify(storedAccount())

            assertTrue(result.isFailure)
            assertEquals(
                "Source 'tieba' cannot verify a stored credential",
                result.exceptionOrNull()?.message,
            )
            assertEquals(IdentityValidity.VALID, identities.observe().first().single().validity)
        }
    }

    @Test
    fun revokeIsOnlyAdvertisedForConnectorsThatImplementItAndDelegatesToThem() = runBlocking {
        val revoking = RevokeStub()
        val repository = LoginRepositoryImpl(
            registry = DefaultConnectorRegistry(sources = emptySet(), loginConnectors = setOf(revoking)),
            accountRepository = NoAccountsForRevocation,
        )

        assertTrue(repository.supportsRevoke("tieba"))
        assertFalse(repository.supportsRevoke("nmb"))
        val result = repository.revoke(storedAccount())

        assertTrue(result.isSuccess)
        assertEquals(listOf("tieba:7"), revoking.revoked)
    }

    @Test
    fun revokeWithoutAConnectorIsAFailureNotASuccess() = runBlocking {
        val repository = LoginRepositoryImpl(
            registry = DefaultConnectorRegistry(sources = emptySet()),
            accountRepository = NoAccountsForRevocation,
        )

        assertFalse(repository.supportsRevoke("tieba"))
        val result = repository.revoke(storedAccount())

        assertTrue(result.isFailure)
        assertIs<UnsupportedOperationException>(result.exceptionOrNull())
        Unit
    }

    // ---- fixtures ----

    private suspend fun identities(db: TestDb) = IdentityRepositoryImpl(
        TestSourceCatalog(
            descriptors = listOf(SourceDescriptor("tieba", SourceType.TIEBA, "贴吧")),
            sources = listOf(
                TestSource(
                    id = "tieba",
                    name = "贴吧",
                    capabilitiesValue = SourceCapabilities(supportsLogin = true),
                ),
            ),
        ),
        AccountRepositoryImpl(db.database).also { it.addAccount(storedAccount()) },
        SettingsRepositoryImpl(db.database),
    )

    private suspend fun repository(
        db: TestDb,
        identities: IdentityRepositoryImpl,
        stub: LoginConnector,
    ) = LoginRepositoryImpl(
        registry = DefaultConnectorRegistry(sources = emptySet(), loginConnectors = setOf(stub)),
        accountRepository = AccountRepositoryImpl(db.database),
        identityRepository = identities,
    )

    private fun storedAccount() = Account(
        id = "tieba:7",
        sourceId = "tieba",
        alias = "旧账号",
        value = "stored-bduss",
        uid = "7",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Instant.fromEpochMilliseconds(1),
        createdAt = Instant.fromEpochMilliseconds(1),
    )
}

private class VerificationStub(
    private val check: suspend () -> CredentialCheck,
) : LoginConnector {
    override val sourceId: String = "tieba"
    override val strategy: LoginStrategy = LoginStrategy.WebView(url = "https://tieba.baidu.com")
    override suspend fun login(inputs: Map<String, String>): Account = error("login is not verified here")
    override suspend fun verify(account: Account): CredentialCheck {
        assertEquals("stored-bduss", account.value)
        return check()
    }
}

private object PlainLoginStub : LoginConnector {
    override val sourceId: String = "tieba"
    override val strategy: LoginStrategy = LoginStrategy.WebView(url = "https://tieba.baidu.com")
    override suspend fun login(inputs: Map<String, String>): Account = error("not used")
}

/** Connector that only revokes, used to prove the capability flags stay per-source. */
private class RevokeStub : LoginConnector {
    val revoked = mutableListOf<String>()
    override val sourceId: String = "tieba"
    override val strategy: LoginStrategy = LoginStrategy.WebView(url = "https://tieba.baidu.com")
    override val supportsRevoke: Boolean = true
    override suspend fun login(inputs: Map<String, String>): Account = error("not used")
    override suspend fun revoke(account: Account): Result<Unit> {
        revoked += account.id
        return Result.success(Unit)
    }
}

private object NoAccountsForRevocation : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
