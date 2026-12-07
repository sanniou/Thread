package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.source.CredentialRejectedException
import ai.saniou.thread.v2.account.AccountVerificationV2
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainAccountDependenciesV2Test {

    private val sources = listOf(
        FakeLoginSource(
            id = "tieba",
            name = "贴吧",
            loginStrategy = LoginStrategy.WebView(
                url = "https://tieba.baidu.com",
                targetCookieKeys = listOf("BDUSS"),
            ),
        ),
        FakeLoginSource(
            id = "nmb",
            name = "A岛",
            loginStrategy = LoginStrategy.Manual(
                title = "饼干导入",
                description = "",
                fields = emptyList(),
            ),
        ),
        FakeLoginSource(
            id = "feed",
            name = "订阅",
            supportsLogin = false,
            loginStrategy = LoginStrategy.Manual("", "", emptyList()),
        ),
    )

    private fun dependencies(
        accountRepository: AccountRepository = FakeAccountRepository(),
        loginRepository: LoginRepository = FakeLoginRepository(
            result = { _, _ -> error("login is not part of this test") },
        ),
    ) = DomainAccountDependenciesV2(
        accountRepository = accountRepository,
        loginRepository = loginRepository,
        sourceRepository = FakeAccountSourceRepository(sources),
    )

    @Test
    fun sourcesKeepCatalogIdentityAndLoginCapability() {
        val mapped = dependencies().sources()

        assertEquals(listOf("tieba", "nmb", "feed"), mapped.map { it.id })
        assertEquals(listOf("贴吧", "A岛", "订阅"), mapped.map { it.name })
        assertEquals(ThreadSourceV2.Tieba, mapped[0].accent)
        assertEquals(ThreadSourceV2.Nmbxd, mapped[1].accent)
        assertEquals(ThreadSourceV2.Feed, mapped[2].accent)
        assertTrue(mapped[0].supportsLogin)
        assertTrue(mapped[1].supportsLogin)
        assertFalse(mapped[2].supportsLogin)
    }

    @Test
    fun strategyComesFromTheSourceAndIsNullForUnknownSources() {
        val dependencies = dependencies()

        assertIs<LoginStrategy.WebView>(dependencies.strategy("tieba"))
        assertIs<LoginStrategy.Manual>(dependencies.strategy("nmb"))
        assertNull(dependencies.strategy("missing"))
    }

    @Test
    fun observeAccountsMergesEverySourceAndNeverUsesTheCredentialAsALabel() = runTest {
        val repository = FakeAccountRepository(
            initial = mapOf(
                "tieba" to listOf(
                    account(
                        id = "a",
                        sourceId = "tieba",
                        alias = "旧账号",
                        uid = "41",
                        value = "BDUSS=secret",
                        isCurrent = true,
                    ),
                ),
                "nmb" to listOf(
                    account(
                        id = "b",
                        sourceId = "nmb",
                        alias = null,
                        uid = "7",
                        value = "cookie-secret",
                        isCurrent = true,
                    ),
                ),
            ),
        )

        val accounts = dependencies(repository).observeAccounts().first()

        assertEquals(listOf("a", "b"), accounts.map { it.id })
        assertEquals("旧账号", accounts[0].displayName)
        assertEquals("UID 41", accounts[0].detail)
        assertEquals("7", accounts[1].displayName, "uid is the fallback label")
        assertNull(accounts[1].detail)
        assertFalse(accounts.any { it.displayName.contains("secret") })
        assertTrue(accounts.all { it.isCurrent })
    }

    @Test
    fun observeAccountsReemitsWhenTheRepositoryChanges() = runTest {
        val repository = FakeAccountRepository()
        val dependencies = dependencies(repository)
        val emitted = mutableListOf<List<String>>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch {
            dependencies.observeAccounts().collect { rows -> emitted += rows.map { it.id } }
        }
        repository.add(account("a", "tieba", alias = "新账号"))
        job.cancel()

        assertEquals(listOf(emptyList(), listOf("a")), emitted)
    }

    @Test
    fun switchAndSignOutDelegateToTheAccountRepository() = runTest {
        val repository = FakeAccountRepository()
        val dependencies = dependencies(repository)

        assertTrue(dependencies.switchAccount("tieba", "a").isSuccess)
        assertEquals(listOf("tieba" to "a"), repository.switchCalls)
        assertTrue(dependencies.signOut("tieba", "a").isSuccess)
        assertEquals(listOf("a"), repository.deleted)
    }

    @Test
    fun repositoryFailuresAreWrappedWithoutThrowing() = runTest {
        val repository = FakeAccountRepository(failSwitch = true, failDelete = true)
        val dependencies = dependencies(repository)

        val switch = dependencies.switchAccount("tieba", "a")
        val signOut = dependencies.signOut("tieba", "a")

        assertTrue(switch.isFailure)
        assertTrue(signOut.isFailure)
        assertEquals("switch failed", switch.exceptionOrNull()?.message)
        assertEquals("delete failed", signOut.exceptionOrNull()?.message)
    }

    @Test
    fun loginDelegatesAndMapsThePersistedAccount() = runTest {
        val created = account("c", "nmb", alias = "新昵称", uid = "9", isCurrent = true)
        val loginRepository = FakeLoginRepository(
            result = { sourceId, _ ->
                assertEquals("nmb", sourceId)
                created
            },
        )
        val dependencies = dependencies(loginRepository = loginRepository)

        val result = dependencies.login("nmb", mapOf("cookie" to "abc"))

        assertEquals("新昵称", result.getOrNull()?.displayName)
        assertEquals("nmb", result.getOrNull()?.sourceId)
        assertEquals(listOf("nmb" to mapOf("cookie" to "abc")), loginRepository.calls)
    }

    @Test
    fun loginFailureIsAResultFailure() = runTest {
        val dependencies = dependencies(
            loginRepository = FakeLoginRepository(
                result = { _, _ -> throw IllegalArgumentException("饼干无效") },
            ),
        )

        val result = dependencies.login("nmb", emptyMap())

        assertTrue(result.isFailure)
        assertEquals("饼干无效", result.exceptionOrNull()?.message)
    }

    @Test
    fun verifyReadsTheStoredAccountAndMapsEachConnectorAnswerToItsOwnOutcome() = runTest {
        val repository = FakeAccountRepository(
            initial = mapOf("nmb" to listOf(account("b", "nmb", value = "stored-cookie"))),
        )

        val valid = dependencies(
            accountRepository = repository,
            loginRepository = FakeLoginRepository(
                ::unexpectedLogin,
                verifyResult = { Result.success(Unit) },
            ),
        ).verifyAccount("nmb", "b")
        assertEquals(AccountVerificationV2.Valid, valid)

        val expired = dependencies(
            accountRepository = repository,
            loginRepository = FakeLoginRepository(
                ::unexpectedLogin,
                verifyResult = {
                    Result.failure(CredentialRejectedException(it.sourceId, "饼干已失效"))
                },
            ),
        ).verifyAccount("nmb", "b")
        assertEquals(AccountVerificationV2.Expired("饼干已失效"), expired)

        val unsupported = dependencies(
            accountRepository = repository,
            loginRepository = FakeLoginRepository(
                ::unexpectedLogin,
                verifyResult = {
                    Result.failure(UnsupportedOperationException("该来源无法校验登录状态"))
                },
            ),
        ).verifyAccount("nmb", "b")
        assertIs<AccountVerificationV2.Unsupported>(unsupported)

        val failed = dependencies(
            accountRepository = repository,
            loginRepository = FakeLoginRepository(
                ::unexpectedLogin,
                verifyResult = { Result.failure(IllegalStateException("连接超时")) },
            ),
        ).verifyAccount("nmb", "b")
        assertEquals(AccountVerificationV2.Failed("连接超时"), failed)
    }

    @Test
    fun verifyUsesTheAccountThatIsStoredRightNow() = runTest {
        val repository = FakeAccountRepository(
            initial = mapOf("nmb" to listOf(account("b", "nmb", value = "first-cookie"))),
        )
        val seen = mutableListOf<String>()
        val loginRepository = FakeLoginRepository(
            ::unexpectedLogin,
            verifyResult = { account ->
                seen += account.value
                Result.success(Unit)
            },
        )
        val dependencies = dependencies(accountRepository = repository, loginRepository = loginRepository)

        dependencies.verifyAccount("nmb", "b")
        repository.add(account("c", "nmb", value = "second-cookie"))
        dependencies.verifyAccount("nmb", "c")

        assertEquals(listOf("first-cookie", "second-cookie"), seen)
    }

    @Test
    fun verifyForAMissingAccountNeverCallsTheConnector() = runTest {
        val loginRepository = FakeLoginRepository(::unexpectedLogin)
        val dependencies = dependencies(loginRepository = loginRepository)

        val result = dependencies.verifyAccount("nmb", "gone")

        assertEquals(AccountVerificationV2.Failed("账户不存在"), result)
        assertTrue(loginRepository.verified.isEmpty())
    }

    @Test
    fun credentialReturnsTheStoredValueAndFailsForAMissingRow() = runTest {
        val repository = FakeAccountRepository(
            initial = mapOf("nmb" to listOf(account("b", "nmb", value = "raw-cookie"))),
        )
        val dependencies = dependencies(accountRepository = repository)

        assertEquals("raw-cookie", dependencies.credential("nmb", "b").getOrNull())

        val missing = dependencies.credential("nmb", "gone")
        assertTrue(missing.isFailure)
        assertEquals("该账户没有可复制的凭据", missing.exceptionOrNull()?.message)
    }

    @Test
    fun revokeDelegatesAndSupportIsAdvertisedPerSource() = runTest {
        val repository = FakeAccountRepository(
            initial = mapOf("discourse" to listOf(account("d", "discourse"))),
        )
        val loginRepository = FakeLoginRepository(
            ::unexpectedLogin,
            revokeSupport = setOf("discourse"),
        )
        val sources = listOf(
            FakeLoginSource(
                id = "discourse",
                name = "Discourse",
                loginStrategy = LoginStrategy.Api(title = "API"),
            ),
            FakeLoginSource(
                id = "nmb",
                name = "A岛",
                loginStrategy = LoginStrategy.Manual("", "", emptyList()),
            ),
        )
        val dependencies = DomainAccountDependenciesV2(
            accountRepository = repository,
            loginRepository = loginRepository,
            sourceRepository = FakeAccountSourceRepository(sources),
        )

        assertEquals(
            listOf(true, false),
            dependencies.sources().map { it.supportsRevoke },
        )
        assertTrue(dependencies.revoke("discourse", "d").isSuccess)
        assertEquals(listOf("d"), loginRepository.revoked)

        val missing = dependencies.revoke("discourse", "gone")
        assertTrue(missing.isFailure)
        assertEquals("账户不存在", missing.exceptionOrNull()?.message)
    }

    private suspend fun unexpectedLogin(sourceId: String, inputs: Map<String, String>): Account =
        error("login is not part of this test ($sourceId, $inputs)")
}

private class FakeLoginSource(
    override val id: String,
    override val name: String,
    override val loginStrategy: LoginStrategy,
    supportsLogin: Boolean = true,
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities(supportsLogin = supportsLogin)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this test"))

    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<ai.saniou.thread.domain.model.forum.Comment>> =
        Result.failure(UnsupportedOperationException("not part of this test"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class FakeAccountSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class FakeAccountRepository(
    initial: Map<String, List<Account>> = emptyMap(),
    var failSwitch: Boolean = false,
    var failDelete: Boolean = false,
) : AccountRepository {

    private val flows = mutableMapOf<String, MutableStateFlow<List<Account>>>()
    val switchCalls: MutableList<Pair<String, String>> = mutableListOf()
    val deleted: MutableList<String> = mutableListOf()

    init {
        initial.forEach { (sourceId, accounts) -> flows[sourceId] = MutableStateFlow(accounts) }
    }

    private fun flowFor(sourceId: String): MutableStateFlow<List<Account>> =
        flows.getOrPut(sourceId) { MutableStateFlow(emptyList()) }

    override fun getCurrentAccounts(): Flow<List<Account>> =
        flowOf(flows.values.flatMap { it.value }.filter { it.isCurrent })

    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowFor(sourceId)

    override fun getCurrentAccount(sourceId: String): Flow<Account?> =
        flowFor(sourceId).map { rows -> rows.firstOrNull { it.isCurrent } }

    override suspend fun addAccount(account: Account) {
        val flow = flowFor(account.sourceId)
        flow.value = flow.value + account
    }

    override suspend fun updateAccount(account: Account) {
        val flow = flowFor(account.sourceId)
        flow.value = flow.value.map { if (it.id == account.id) account else it }
    }

    override suspend fun deleteAccount(id: String) {
        if (failDelete) throw IllegalStateException("delete failed")
        deleted += id
        flows.values.forEach { flow ->
            flow.value = flow.value.filterNot { it.id == id }
        }
    }

    override suspend fun switchAccount(sourceId: String, id: String) {
        if (failSwitch) throw IllegalStateException("switch failed")
        switchCalls += sourceId to id
        val flow = flowFor(sourceId)
        flow.value = flow.value.map { it.copy(isCurrent = it.id == id) }
    }

    fun add(account: Account) {
        val flow = flowFor(account.sourceId)
        flow.value = flow.value + account
    }
}

private class FakeLoginRepository(
    private val result: suspend (String, Map<String, String>) -> Account,
    private val verifyResult: (Account) -> Result<Unit> = { Result.success(Unit) },
    private val revokeResult: (Account) -> Result<Unit> = { Result.success(Unit) },
    private val revokeSupport: Set<String> = emptySet(),
) : LoginRepository {
    val calls: MutableList<Pair<String, Map<String, String>>> = mutableListOf()
    val verified: MutableList<String> = mutableListOf()
    val revoked: MutableList<String> = mutableListOf()

    override suspend fun login(sourceId: String, inputs: Map<String, String>): Account {
        calls += sourceId to inputs
        return result(sourceId, inputs)
    }

    override suspend fun verify(account: Account): Result<Unit> {
        verified += account.id
        return verifyResult(account)
    }

    override fun supportsRevoke(sourceId: String): Boolean = sourceId in revokeSupport

    override suspend fun revoke(account: Account): Result<Unit> {
        revoked += account.id
        return revokeResult(account)
    }
}

private fun account(
    id: String,
    sourceId: String,
    alias: String? = null,
    uid: String? = null,
    value: String = "credential-$id",
    isCurrent: Boolean = false,
    sort: Long = 0,
): Account = Account(
    id = id,
    sourceId = sourceId,
    alias = alias,
    value = value,
    uid = uid,
    avatar = null,
    extraData = null,
    sort = sort,
    isCurrent = isCurrent,
    lastUsedAt = Instant.fromEpochMilliseconds(0),
    createdAt = Instant.fromEpochMilliseconds(0),
)
