package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.InviteLink
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.InviteConnector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class DomainInvitesDependenciesV2Test {

    private val nowMs = 2_000_000_000_000L

    private fun dependencies(
        connector: InviteConnector?,
        capabilities: SourceCapabilities = SourceCapabilities(supportsInvites = true),
        onCopy: (String) -> Unit = {},
    ): DomainInvitesDependenciesV2 {
        val source = invitesTestSource("discourse", "Linux.do", capabilities)
        return DomainInvitesDependenciesV2(
            sourceRepository = InvitesTestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                inviteConnectors = setOfNotNull(connector),
            ),
            onCopy = onCopy,
            nowMs = { nowMs },
        )
    }

    @Test
    fun availabilityRequiresBothTheCapabilityAndTheConnector() {
        val connector = InvitesTestConnector()

        assertTrue(dependencies(connector).available("discourse"))
        assertFalse(
            dependencies(
                connector,
                capabilities = SourceCapabilities.Default,
            ).available("discourse"),
        )
        assertFalse(dependencies(null).available("discourse"))
        assertFalse(dependencies(connector).available("tieba"))
        assertFalse(dependencies(connector).available(""))
    }

    @Test
    fun listMapsPendingInvitesIncludingDerivedLabels() = runTest {
        val connector = InvitesTestConnector(
            invites = Result.success(
                listOf(
                    InviteLink(
                        id = "1",
                        email = "friend@example.com",
                        redeemedCount = 1,
                        maxRedemptions = 3,
                        createdAt = Instant.fromEpochMilliseconds(nowMs - 3L * 24 * 60 * 60 * 1000),
                        expiresAt = Instant.fromEpochMilliseconds(nowMs + 5L * 24 * 60 * 60 * 1000),
                        url = "https://forum.example.com/invites/abc",
                    ),
                    InviteLink(
                        id = "2",
                        expiresAt = Instant.fromEpochMilliseconds(nowMs - 60_000),
                    ),
                ),
            ),
        )

        val invites = dependencies(connector).list("discourse").getOrThrow()

        assertEquals(listOf("1", "2"), invites.map { it.id })
        assertEquals("friend@example.com", invites[0].email)
        assertEquals("https://forum.example.com/invites/abc", invites[0].url)
        assertEquals("已使用 1 / 3", invites[0].redemptionLabel)
        assertEquals("3 天前", invites[0].createdLabel)
        assertEquals("5 天后过期", invites[0].expiresLabel)
        assertEquals("已过期", invites[1].expiresLabel)
        assertNull(invites[1].url)
    }

    @Test
    fun createConvertsDaysToAnAbsoluteExpiryAndTrimsTheEmail() = runTest {
        val connector = InvitesTestConnector()
        val dependencies = dependencies(connector)

        val created = dependencies.create(
            sourceId = "discourse",
            email = "  friend@example.com ",
            maxRedemptions = 5,
            expiresDays = 10,
        ).getOrThrow()

        val call = assertNotNull(connector.createCalls.single())
        assertEquals("friend@example.com", call.email)
        assertEquals(5, call.maxRedemptions)
        assertEquals(
            nowMs + 10L * 24 * 60 * 60 * 1000,
            call.expiresAt?.toEpochMilliseconds(),
        )
        assertEquals("new-invite", created.id)
    }

    @Test
    fun createRejectsInvalidArgumentsWithoutCallingTheConnector() = runTest {
        val connector = InvitesTestConnector()
        val dependencies = dependencies(connector)

        assertTrue(
            dependencies.create("discourse", "   ", null, null).isFailure,
        )
        assertTrue(
            dependencies.create("discourse", null, 0, null).isFailure,
        )
        assertTrue(
            dependencies.create("discourse", null, null, 0).isFailure,
        )
        assertTrue(connector.createCalls.isEmpty())
    }

    @Test
    fun revokeAndCopyReachTheirPorts() = runTest {
        val connector = InvitesTestConnector()
        var copied: String? = null
        val dependencies = dependencies(connector, onCopy = { copied = it })

        dependencies.revoke("discourse", "invite-9").getOrThrow()
        assertEquals(listOf("invite-9"), connector.revoked)
        assertTrue(dependencies.revoke("discourse", " ").isFailure)

        dependencies.copy("https://forum.example.com/invites/abc")
        assertEquals("https://forum.example.com/invites/abc", copied)
    }

    @Test
    fun unavailableSourceFailsEveryOperation() = runTest {
        val dependencies = dependencies(
            InvitesTestConnector(),
            capabilities = SourceCapabilities.Default,
        )

        assertTrue(dependencies.list("discourse").isFailure)
        assertTrue(dependencies.create("discourse", null, null, null).isFailure)
        assertTrue(dependencies.revoke("discourse", "1").isFailure)
    }
}

private data class InviteCreateCall(
    val email: String?,
    val maxRedemptions: Int?,
    val expiresAt: Instant?,
)

private class InvitesTestConnector(
    override val sourceId: String = "discourse",
    var invites: Result<List<InviteLink>> = Result.success(emptyList()),
) : InviteConnector {
    val createCalls = mutableListOf<InviteCreateCall>()
    val revoked = mutableListOf<String>()

    override suspend fun list(): Result<List<InviteLink>> = invites

    override suspend fun create(
        email: String?,
        maxRedemptions: Int?,
        expiresAt: Instant?,
    ): Result<InviteLink> {
        createCalls += InviteCreateCall(email, maxRedemptions, expiresAt)
        return Result.success(
            InviteLink(
                id = "new-invite",
                email = email,
                maxRedemptions = maxRedemptions,
                expiresAt = expiresAt,
                url = "https://forum.example.com/invites/new",
            ),
        )
    }

    override suspend fun revoke(id: String): Result<Unit> {
        revoked += id
        return Result.success(Unit)
    }
}

private class InvitesTestSourceRepository(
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

private fun invitesTestSource(
    id: String,
    name: String,
    capabilities: SourceCapabilities,
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilities
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}
