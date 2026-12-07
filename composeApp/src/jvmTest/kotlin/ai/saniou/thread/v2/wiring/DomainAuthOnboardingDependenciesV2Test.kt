package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The first-run flag has to survive a restart and must not write anything on a plain launch.
 *
 * The fake settings repository records the exact key/value pair, so these assertions are on the
 * persisted row (what a real `SettingsRepositoryImpl` would write), not on a callback.
 */
class DomainAuthOnboardingDependenciesV2Test {

    @Test
    fun aMissingFlagMeansTheChoiceWasNeverMade() = runTest {
        val settings = RecordingOnboardingSettings()

        assertFalse(DomainAuthOnboardingDependenciesV2(settings, OnboardingSourceRepository()).isCompleted())
        assertTrue(settings.values.isEmpty(), "reading must not write")
    }

    @Test
    fun anExistingAccountProvesTheInstallAlreadyDecided() = runTest {
        val settings = RecordingOnboardingSettings()
        val accounts = RecordingOnboardingAccounts(
            listOf(
                Account(
                    id = "a1",
                    sourceId = "tieba",
                    alias = null,
                    value = "",
                    uid = "41",
                    avatar = null,
                    extraData = null,
                    sort = 0,
                    isCurrent = true,
                    lastUsedAt = Instant.fromEpochMilliseconds(0),
                    createdAt = Instant.fromEpochMilliseconds(0),
                ),
            ),
        )
        val dependencies = DomainAuthOnboardingDependenciesV2(
            settings,
            OnboardingSourceRepository(),
            accounts,
        )

        assertTrue(dependencies.isCompleted(), "an upgrade must not greet a signed-in reader")
        assertTrue(settings.values.isEmpty(), "reading accounts is not a decision, so nothing is written")
    }

    @Test
    fun anInstallWithoutAccountsAndWithoutTheFlagIsFirstRun() = runTest {
        val settings = RecordingOnboardingSettings()
        val dependencies = DomainAuthOnboardingDependenciesV2(
            settings,
            OnboardingSourceRepository(),
            RecordingOnboardingAccounts(emptyList()),
        )

        assertFalse(dependencies.isCompleted())
    }

    @Test
    fun markingCompletedWritesOneStableKey() = runTest {
        val settings = RecordingOnboardingSettings()
        val dependencies = DomainAuthOnboardingDependenciesV2(settings, OnboardingSourceRepository())

        dependencies.markCompleted()

        assertEquals(listOf(DomainAuthOnboardingDependenciesV2.COMPLETED_KEY), settings.values.keys.toList())
        assertEquals(true, settings.values[DomainAuthOnboardingDependenciesV2.COMPLETED_KEY])
        assertEquals("v2.auth.onboarding.completed", DomainAuthOnboardingDependenciesV2.COMPLETED_KEY)
        assertTrue(dependencies.isCompleted())
    }

    @Test
    fun sourcesKeepTheirIdentityAndOnlyLoginCapableOnesAreOffered() {
        val settings = RecordingOnboardingSettings()
        val dependencies = DomainAuthOnboardingDependenciesV2(
            settings,
            OnboardingSourceRepository(
                listOf(
                    OnboardingSource("tieba", "贴吧", supportsLogin = true),
                    OnboardingSource("feed", "订阅", supportsLogin = false),
                ),
            ),
        )

        val sources = dependencies.sources()

        assertEquals(listOf("tieba", "feed"), sources.map { it.id })
        assertEquals(listOf(true, false), sources.map { it.canLogin })
        assertEquals(listOf("贴吧", "订阅"), sources.map { it.name })
        assertTrue(sources.all { it.name.isNotBlank() })
    }
}

private class RecordingOnboardingSettings : SettingsRepository {
    val values: MutableMap<String, Any?> = linkedMapOf()

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        values[key] = value
    }

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as? T)
}

private class OnboardingSource(
    override val id: String,
    override val name: String,
    supportsLogin: Boolean,
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities(supportsLogin = supportsLogin)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual("", "", emptyList())

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this test"))

    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> =
        Result.failure(UnsupportedOperationException("not part of this test"))
}

private class OnboardingSourceRepository(
    private val sources: List<Source> = emptyList(),
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class RecordingOnboardingAccounts(
    private val accounts: List<Account>,
) : AccountRepository {
    private val flow = flowOf(accounts)

    override fun getCurrentAccounts(): Flow<List<Account>> = flow
    override fun getAccounts(sourceId: String): Flow<List<Account>> = flow
    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(accounts.firstOrNull())
    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
