package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.user.LoginSourceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.time.Instant

internal const val USER_SOURCE_ID = "tieba"

internal fun testAccount(
    id: String,
    sort: Long = 0,
    uid: String? = id,
): Account = Account(
    id = id,
    sourceId = USER_SOURCE_ID,
    alias = id,
    value = "cookie-$id",
    uid = uid,
    avatar = null,
    extraData = null,
    sort = sort,
    isCurrent = false,
    lastUsedAt = Instant.fromEpochMilliseconds(0),
    createdAt = Instant.fromEpochMilliseconds(0),
)

internal fun userTestSource(
    supportsLogin: Boolean = true,
    loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test"),
): Source = object : Source {
    override val id: String = USER_SOURCE_ID
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities =
        SourceCapabilities(supportsLogin = supportsLogin)
    override val loginStrategy: LoginStrategy = loginStrategy

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeUserSourceRepository(
    private val source: Source?,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = listOfNotNull(source)

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(getAvailableSources())

    override fun getSource(sourceId: String): Source? = source?.takeIf { it.id == sourceId }
}

internal class FakeAccountRepository(
    private val accounts: Map<String, Flow<List<Account>>> = emptyMap(),
    private val currentAccount: Account? = null,
) : AccountRepository {
    val updated = mutableListOf<Account>()
    val deleted = mutableListOf<String>()
    var accountsFailure: Throwable? = null
    var updateFailure: Throwable? = null
    var deleteFailure: Throwable? = null

    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())

    override fun getAccounts(sourceId: String): Flow<List<Account>> {
        accountsFailure?.let { failure -> return flow { throw failure } }
        return accounts[sourceId] ?: flowOf(emptyList())
    }

    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(currentAccount)

    override suspend fun addAccount(account: Account) = Unit

    override suspend fun updateAccount(account: Account) {
        updateFailure?.let { throw it }
        updated += account
    }

    override suspend fun deleteAccount(id: String) {
        deleteFailure?.let { throw it }
        deleted += id
    }

    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

internal class FakeLoginRepository(private val result: Account? = null) : LoginRepository {
    val calls = mutableListOf<Pair<String, Map<String, String>>>()
    var failure: Throwable? = null

    override suspend fun login(sourceId: String, inputs: Map<String, String>): Account {
        failure?.let { throw it }
        calls += sourceId to inputs
        return result ?: testAccount("new")
    }
}

internal fun userDependencies(
    source: Source? = userTestSource(),
    accountRepository: AccountRepository = FakeAccountRepository(),
    loginRepository: LoginRepository = FakeLoginRepository(),
): UserDependencies = UserDependencies(
    getAvailableSources = GetAvailableSourcesUseCase(FakeUserSourceRepository(source)),
    accounts = accountRepository,
    login = LoginSourceUseCase(loginRepository),
)

/** Collects holder effects on the test scope so tests can assert them. */
internal fun CoroutineScope.collectUserEffects(
    holder: UserStateHolder,
): MutableList<UserEffect> {
    val effects = mutableListOf<UserEffect>()
    launch { holder.effects.collect { effects += it } }
    return effects
}

