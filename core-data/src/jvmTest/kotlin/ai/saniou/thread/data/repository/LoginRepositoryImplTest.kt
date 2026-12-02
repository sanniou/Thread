package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.activity.SourceIdentityStatus
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.IdentityRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.LoginConnector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

class LoginRepositoryImplTest {
    @Test
    fun successfulLoginAddsAccountAndMarksIdentityAuthenticated() = runBlocking {
        val accounts = RecordingAccountRepository()
        val identity = RecordingIdentityRepository()
        val account = account("nmb", "account-1")
        val repository = LoginRepositoryImpl(
            registry = DefaultConnectorRegistry(
                sources = emptySet(),
                loginConnectors = setOf(LoginConnectorStub("nmb", account)),
            ),
            accountRepository = accounts,
            identityRepository = identity,
        )

        val result = repository.login("nmb", mapOf("user" to "alice"))

        assertEquals(account, result)
        assertEquals(listOf(account), accounts.added)
        assertEquals(listOf("nmb"), identity.authenticated)
    }

    @Test
    fun unsupportedSourceAndMismatchedConnectorResultAreRejectedWithoutMutation() = runBlocking {
        val accounts = RecordingAccountRepository()
        val repository = LoginRepositoryImpl(
            registry = DefaultConnectorRegistry(
                sources = emptySet(),
                loginConnectors = setOf(LoginConnectorStub("nmb", account("other", "account-1"))),
            ),
            accountRepository = accounts,
        )

        assertFailsWith<UnsupportedOperationException> {
            repository.login("unknown", emptyMap())
        }
        assertFailsWith<IllegalArgumentException> {
            repository.login("nmb", emptyMap())
        }
        assertTrue(accounts.added.isEmpty())
    }

    @Test
    fun loginWithoutIdentityRepositoryStillPersistsAccount() = runBlocking {
        val accounts = RecordingAccountRepository()
        val repository = LoginRepositoryImpl(
            registry = DefaultConnectorRegistry(
                sources = emptySet(),
                loginConnectors = setOf(LoginConnectorStub("nmb", account("nmb", "account-1"))),
            ),
            accountRepository = accounts,
            identityRepository = null,
        )

        repository.login("nmb", emptyMap())

        assertEquals(1, accounts.added.size)
    }

    private fun account(sourceId: String, id: String) = Account(
        id = id,
        sourceId = sourceId,
        alias = "Alice",
        value = "cookie",
        uid = "uid",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = Instant.fromEpochMilliseconds(1),
        createdAt = Instant.fromEpochMilliseconds(1),
    )
}

private class LoginConnectorStub(
    override val sourceId: String,
    private val account: Account,
) : LoginConnector {
    override val strategy: LoginStrategy = LoginStrategy.Api(title = "test")
    override suspend fun login(inputs: Map<String, String>): Account = account
}

private class RecordingAccountRepository : AccountRepository {
    val added = mutableListOf<Account>()
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
    override suspend fun addAccount(account: Account) {
        added += account
    }

    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

private class RecordingIdentityRepository : IdentityRepository {
    val authenticated = mutableListOf<String>()
    override fun observe(): Flow<List<SourceIdentityStatus>> = flowOf(emptyList())
    override suspend fun markAuthenticated(sourceId: String, validatedAtEpochMillis: Long) {
        authenticated += sourceId
    }

    override suspend fun markExpired(sourceId: String, message: String?, detectedAtEpochMillis: Long) = Unit
    override suspend fun clear(sourceId: String) = Unit
}
