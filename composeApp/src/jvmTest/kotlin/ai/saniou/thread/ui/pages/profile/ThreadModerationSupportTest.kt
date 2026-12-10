package ai.saniou.thread.ui.pages.profile

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.PendingPost as DomainPendingPost
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.UserProfileConnector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/**
 * The gate that decides whether 举报与审核 exists at all.
 *
 * The board's panel assumes a staff queue, but the connectors only expose the *caller's own*
 * queue and one write (`withdrawPendingPost`). So the section may appear only when four facts
 * hold: the source declares `supportsPendingPosts`, a `UserProfileConnector` is registered, a
 * signed-in account resolves to a username, and the server's own profile payload marks that
 * account as staff. These tests fail if any one of them stops gating the surface.
 */
class ThreadModerationSupportTest {

    private val account = Account(
        id = "discourse-alice",
        sourceId = "discourse",
        alias = "alice",
        value = "alice",
        uid = "42",
        avatar = null,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = EPOCH,
        createdAt = EPOCH,
    )

    private fun loader(
        connector: UserProfileConnector?,
        declaresPending: Boolean = true,
        declaresStaff: Boolean = true,
        accounts: List<Account> = listOf(account),
    ): ThreadProfileLoader {
        val source = ModerationSource(declaresPending)
        return ThreadProfileLoader(
            accountRepository = ModerationAccounts(accounts),
            connectorRegistry = DefaultConnectorRegistry(
                sources = setOf(source),
                userProfileConnectors = setOfNotNull(connector?.staff(declaresStaff)),
            ),
        )
    }

    @Test
    fun aStaffAccountWithBothHalvesGetsASupport() = runTest {
        val support = loader(ModerationConnector()).moderationSupport()

        assertNotNull(support)
        assertEquals("discourse", support.sourceId)
        assertEquals("alice", support.username)
        assertEquals("版主", support.staffLabel)
        assertTrue(!support.exposesReviewReason, "the serializer carries no review reason")
    }

    @Test
    fun aSourceThatNeverDeclaredTheQueueGetsNothing() = runTest {
        val support = loader(ModerationConnector(), declaresPending = false).moderationSupport()

        assertNull(
            support,
            "a source without supportsPendingPosts must not render a queue section",
        )
    }

    @Test
    fun aStaffFlagWithoutAProfileConnectorGetsNothing() = runTest {
        // The queue lives on UserProfileConnector; a site that advertises the capability but
        // registers no connector cannot serve a single row.
        val support = loader(connector = null).moderationSupport()

        assertNull(support)
    }

    @Test
    fun aNonStaffAccountGetsNothingEvenWithTheCapabilityAndConnector() = runTest {
        val support = loader(
            ModerationConnector(),
            declaresStaff = false,
        ).moderationSupport()

        assertNull(
            support,
            "only a server-declared moderator/admin may see the review section",
        )
    }

    @Test
    fun anAdminIsLabelledWithTheServersOwnWord() = runTest {
        val connector = ModerationConnector(admin = true, moderator = false)

        val support = loader(connector).moderationSupport()

        assertEquals("管理员", assertNotNull(support).staffLabel)
    }

    @Test
    fun withNoSignedInAccountThereIsNoQueueToRead() = runTest {
        val support = loader(ModerationConnector(), accounts = emptyList()).moderationSupport()

        assertNull(support)
    }

    @Test
    fun theQueueRowsComeFromTheConnectorAndKeepTheServersTime() = runTest {
        val connector = ModerationConnector(
            rows = listOf(
                DomainPendingPost(
                    id = "7001",
                    raw = "一段待审正文",
                    title = "待审主题",
                    topicId = null,
                    createdAt = Instant.fromEpochMilliseconds(1_000_000L),
                ),
                DomainPendingPost(
                    id = "7002",
                    raw = "回复正文",
                    title = null,
                    topicId = "9",
                    createdAt = null,
                ),
            ),
        )
        val support = assertNotNull(loader(connector).moderationSupport())

        val rows = support.load().getOrThrow()

        assertEquals(listOf("7001", "7002"), rows.map { it.id })
        assertEquals("待审主题", rows[0].title)
        assertTrue(rows[0].isNewTopic)
        assertTrue(!rows[1].isNewTopic, "a reply carries its topic_id")
        assertEquals("待审回复", rows[1].kindLabel)
        assertNotNull(rows[0].timeLabel, "a real created_at becomes a relative label")
        assertNull(rows[1].timeLabel, "no created_at means no invented time")
    }

    @Test
    fun withdrawReachesTheConnectorWithTheReviewableId() = runTest {
        val connector = ModerationConnector()
        val support = assertNotNull(loader(connector).moderationSupport())

        support.withdraw("7001").getOrThrow()

        assertEquals(listOf("7001"), connector.withdrawn)
    }

    @Test
    fun aFailedReadSurfacesTheServersMessageVerbatim() = runTest {
        val connector = ModerationConnector(
            rowsResult = Result.failure(IllegalStateException("审核队列暂不可用")),
        )
        val support = assertNotNull(loader(connector).moderationSupport())

        val failure = support.load().exceptionOrNull()

        assertEquals("审核队列暂不可用", failure?.message)
    }

    private companion object {
        val EPOCH: Instant = Instant.fromEpochMilliseconds(1_700_000_000_000)
    }
}

private fun UserProfileConnector.staff(staff: Boolean): UserProfileConnector =
    ModerationStaffConnector(this, staff)

private class ModerationSource(private val declaresPending: Boolean) : Source {
    override val id: String = "discourse"
    override val name: String = "Discourse"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsUserProfile = true,
        supportsPendingPosts = declaresPending,
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())
    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

/** The real connector surface: only the two review methods matter here. */
private open class ModerationConnector(
    private val rows: List<DomainPendingPost> = emptyList(),
    private val rowsResult: Result<List<DomainPendingPost>>? = null,
    private val admin: Boolean = false,
    private val moderator: Boolean = true,
) : UserProfileConnector {
    override val sourceId: String = "discourse"
    val withdrawn = mutableListOf<String>()
    var withdrawResult: Result<Unit> = Result.success(Unit)

    override suspend fun getProfile(username: String): Result<UserProfile> = Result.success(
        UserProfile(
            id = "42",
            username = username,
            name = "Alice",
            moderator = moderator,
            admin = admin,
        ),
    )

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        getProfile(username)

    override suspend fun getSummary(username: String): Result<UserSummary> =
        Result.success(UserSummary())

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> = Result.success(emptyList())

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getPendingPosts(username: String): Result<List<DomainPendingPost>> =
        rowsResult ?: Result.success(rows)

    override suspend fun withdrawPendingPost(reviewableId: String): Result<Unit> {
        withdrawn += reviewableId
        return withdrawResult
    }
}

/** Wraps any connector and forces the staff flags, so the gate can be isolated. */
private class ModerationStaffConnector(
    private val delegate: UserProfileConnector,
    private val staff: Boolean,
) : UserProfileConnector by delegate {
    override suspend fun getProfile(username: String): Result<UserProfile> =
        delegate.getProfile(username).map { profile ->
            profile.copy(
                moderator = staff && profile.moderator,
                admin = staff && profile.admin,
            )
        }
}

private class ModerationAccounts(private val accounts: List<Account>) : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(accounts)
    override fun getAccounts(sourceId: String): Flow<List<Account>> =
        flowOf(accounts.filter { it.sourceId == sourceId })

    override fun getCurrentAccount(sourceId: String): Flow<Account?> =
        flowOf(accounts.firstOrNull { it.sourceId == sourceId })

    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}
