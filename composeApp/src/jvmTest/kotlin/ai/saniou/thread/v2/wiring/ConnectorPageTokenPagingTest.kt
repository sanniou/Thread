package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.CHAT_CONNECTOR_FAMILY
import ai.saniou.thread.data.paging.ConnectorPageTokens
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PROFILE_CONNECTOR_FAMILY
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.FollowListPage
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.v2.chat.ChatListEventV2
import ai.saniou.thread.v2.chat.ChatListStoreV2
import ai.saniou.thread.v2.chat.ChatListTabV2
import ai.saniou.thread.v2.chat.ChatPmFolderV2
import ai.saniou.thread.v2.profile.ProfileEventV2
import ai.saniou.thread.v2.profile.ProfileFollowKindV2
import ai.saniou.thread.v2.profile.ProfileStateV2
import ai.saniou.thread.v2.profile.ProfileStoreV2
import ai.saniou.thread.v2.profile.ProfileTabV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

/**
 * The last two connector surfaces, end to end: the real v2 store + reducer + production
 * adapter + a fake connector that records the native page it was asked for.
 *
 * This is the proof that the UI only ever holds the opaque token and that a load-more
 * continues at the connector's next page instead of re-fetching page 0.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectorPageTokenPagingTest {

    private val nowMs = 2_000_000_000L

    // ---- Store-driven integration per surface --------------------------------

    @Test
    fun topicsWalkZeroOneTwoWithoutRefetchingPageZero() = runTest {
        val connector = RecordingProfileConnector()
        val store = profileStore(connector)

        store.start()
        advanceUntilIdle()
        store.dispatch(ProfileEventV2.SelectTab(ProfileTabV2.Topics))
        advanceUntilIdle()
        assertEquals(listOf(0), connector.topicPages)

        val firstToken = store.state.value.topics.nextToken
        assertTrue(store.state.value.topics.hasMore)
        assertEquals(1, topicsTokens().decode(checkNotNull(firstToken)))

        store.dispatch(ProfileEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(listOf(0, 1), connector.topicPages)

        val secondToken = store.state.value.topics.nextToken
        assertEquals(2, topicsTokens().decode(checkNotNull(secondToken)))
        store.dispatch(ProfileEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 2), connector.topicPages)

        // Page 2 is the connector's last page (no more_url): no phantom page 3.
        assertNull(store.state.value.topics.nextToken)
        store.dispatch(ProfileEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 2), connector.topicPages)
    }

    @Test
    fun repliesStopAfterThePageTheConnectorHasNoMoreSignalFor() = runTest {
        val connector = RecordingProfileConnector()
        val store = profileStore(connector)

        store.start()
        advanceUntilIdle()
        store.dispatch(ProfileEventV2.SelectTab(ProfileTabV2.Replies))
        advanceUntilIdle()

        // user_actions has neither total nor more: one page, no fabricated token.
        assertEquals(listOf(0), connector.actionOffsets)
        assertFalse(store.state.value.replies.hasMore)
        store.dispatch(ProfileEventV2.LoadMore)
        advanceUntilIdle()
        assertEquals(listOf(0), connector.actionOffsets)
    }

    @Test
    fun followersLoadTheWholeListOnceAndNeverGuessAnotherPage() = runTest {
        val connector = RecordingProfileConnector()
        val store = profileStore(connector, supportsFollowLists = true)

        store.start()
        advanceUntilIdle()
        store.dispatch(ProfileEventV2.OpenFollowList(ProfileFollowKindV2.Followers))
        advanceUntilIdle()

        assertEquals(listOf(0), connector.followerPages)
        assertEquals(2, store.state.value.followList?.users?.size)
        // Discourse follow returns the whole list with more = false on page 0.
        assertFalse(store.state.value.followList?.hasMore == true)
        store.dispatch(ProfileEventV2.LoadMoreFollowList)
        advanceUntilIdle()
        assertEquals(listOf(0), connector.followerPages)
    }

    @Test
    fun theMailboxWalksZeroOneTwoAtTheToken() = runTest {
        val pm = PmPagingRecorder()
        val store = chatStore(pm)

        store.start()
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))
        advanceUntilIdle()
        assertEquals(listOf(PrivateMessageFolder.Inbox to 0), pm.pages)

        val firstToken = store.state.value.pmNextToken
        assertEquals(1, pmTokens(ChatPmFolderV2.Inbox).decode(checkNotNull(firstToken)))
        store.dispatch(ChatListEventV2.LoadMorePrivateMessages)
        advanceUntilIdle()
        assertEquals(
            listOf(PrivateMessageFolder.Inbox to 0, PrivateMessageFolder.Inbox to 1),
            pm.pages,
        )

        store.dispatch(ChatListEventV2.LoadMorePrivateMessages)
        advanceUntilIdle()
        assertEquals(2, pm.pages.last().second)
        assertNull(store.state.value.pmNextToken)
    }

    // ---- Adapter token → connector page mapping (0 / 1 / 2) ------------------

    @Test
    fun theActivityAdapterMapsTokensToTheConnectorsOffset() = runTest {
        val connector = RecordingProfileConnector()
        val deps = profileDependencies(connector)
        val tokens = profileActionsTokens(
            sourceId = "discourse",
            userId = "alice",
            tab = ProfileTabV2.Replies,
            filter = "5",
        )

        for (page in 0..2) {
            val anchor = if (page == 0) {
                PageAnchor.Start
            } else {
                PageAnchor.After(tokens.encode(page))
            }
            deps.actions(
                sourceId = "discourse",
                userId = "alice",
                tab = ProfileTabV2.Replies,
                filter = "5",
                anchor = anchor,
            ).getOrThrow()
        }

        assertEquals(listOf(0, 30, 60), connector.actionOffsets)
        assertNull(
            deps.actions(
                "discourse",
                "alice",
                ProfileTabV2.Replies,
                "5",
                PageAnchor.Start,
            ).getOrThrow().nextToken,
        )
    }

    @Test
    fun theFollowAdapterMapsTokensToTheConnectorsPage() = runTest {
        val connector = RecordingProfileConnector()
        val deps = profileDependencies(connector, supportsFollowLists = true)
        val tokens = profileFollowersTokens(
            sourceId = "discourse",
            userId = "alice",
            kind = ProfileFollowKindV2.Followers,
        )

        for (page in 0..2) {
            val anchor = if (page == 0) {
                PageAnchor.Start
            } else {
                PageAnchor.After(tokens.encode(page))
            }
            deps.followers("discourse", "alice", anchor).getOrThrow()
        }

        assertEquals(listOf(0, 1, 2), connector.followerPages)
    }

    @Test
    fun theTopicAndMailboxAdaptersAlsoMapPagesZeroOneTwo() = runTest {
        val connector = RecordingProfileConnector()
        val deps = profileDependencies(connector)
        val topics = topicsTokens()
        for (page in 0..2) {
            val anchor = if (page == 0) {
                PageAnchor.Start
            } else {
                PageAnchor.After(topics.encode(page))
            }
            deps.topics("discourse", "alice", anchor).getOrThrow()
        }
        assertEquals(listOf(0, 1, 2), connector.topicPages)

        val pm = PmPagingRecorder()
        val chat = chatDependencies(pm)
        val pmTokens = pmTokens(ChatPmFolderV2.Inbox)
        for (page in 0..2) {
            val anchor = if (page == 0) {
                PageAnchor.Start
            } else {
                PageAnchor.After(pmTokens.encode(page))
            }
            chat.loadPrivateMessages(ChatPmFolderV2.Inbox, anchor).getOrThrow()
        }
        assertEquals((0..2).map { PrivateMessageFolder.Inbox to it }, pm.pages)
    }

    // ---- Stale tokens and fingerprint equality -------------------------------

    @Test
    fun aTokenForAnotherUserIsStaleAndTheAdapterRejectsIt() = runTest {
        val connector = RecordingProfileConnector()
        val deps = profileDependencies(connector)
        val bobToken = profileTopicsTokens("discourse", "bob").encode(1)

        val result = deps.topics("discourse", "alice", PageAnchor.After(bobToken))
        assertTrue(result.exceptionOrNull() is StalePageToken)
        // The stale request never reached the connector.
        assertTrue(connector.topicPages.isEmpty())
    }

    @Test
    fun aMailboxTokenForAnotherFolderIsStale() = runTest {
        val pm = PmPagingRecorder()
        val chat = chatDependencies(pm)
        val sentToken = pmTokens(ChatPmFolderV2.Sent).encode(1)

        val result = chat.loadPrivateMessages(
            ChatPmFolderV2.Inbox,
            PageAnchor.After(sentToken),
        )
        assertTrue(result.exceptionOrNull() is StalePageToken)
        assertTrue(pm.pages.isEmpty())
    }

    @Test
    fun theAdapterAndTheCanonicalFingerprintAgreeByteForByte() = runTest {
        // The adapter's internal factory must use exactly the canonical fingerprint
        // function; a token it produced decodes under a helper built from
        // LocalPagingQueries directly, and vice versa.
        val canonicalTopics = ConnectorPageTokens(
            family = PagingFamily("discourse", PROFILE_CONNECTOR_FAMILY),
            surface = PagingSurfaces.PROFILE_TOPICS,
            query = LocalPagingQueries.profileTopics("discourse", "alice"),
        )
        val adapterToken: PageToken = profileTopicsTokens("discourse", "alice").encode(1)
        assertEquals(1, canonicalTopics.decode(adapterToken))
        assertEquals(adapterToken, canonicalTopics.encode(1))

        val canonicalPm = ConnectorPageTokens(
            family = PagingFamily("discourse", CHAT_CONNECTOR_FAMILY),
            surface = PagingSurfaces.CHAT_PM,
            query = LocalPagingQueries.chatPm("discourse", ChatPmFolderV2.Inbox.name),
        )
        val pmToken = pmTokens(ChatPmFolderV2.Inbox).encode(2)
        assertEquals(2, canonicalPm.decode(pmToken))
    }

    // ---- Harness -------------------------------------------------------------

    private fun topicsTokens(): ConnectorPageTokens =
        profileTopicsTokens("discourse", "alice")

    private fun pmTokens(folder: ChatPmFolderV2): ConnectorPageTokens =
        chatPmTokens("discourse", folder)

    private fun kotlinx.coroutines.test.TestScope.profileStore(
        connector: RecordingProfileConnector,
        supportsFollowLists: Boolean = false,
    ): ProfileStoreV2 {
        val deps = profileDependencies(connector, supportsFollowLists)
        return ProfileStoreV2(
            dependencies = deps,
            scope = this,
            initialState = ProfileStateV2(sourceId = "discourse", userId = "alice"),
        )
    }

    private fun kotlinx.coroutines.test.TestScope.chatStore(
        pm: PmPagingRecorder,
    ): ChatListStoreV2 {
        val deps = chatDependencies(pm)
        return ChatListStoreV2(
            dependencies = deps,
            scope = this,
            initialState = deps.initialState(),
        )
    }

    private fun profileDependencies(
        connector: RecordingProfileConnector,
        supportsFollowLists: Boolean = false,
    ): DomainProfileDependenciesV2 {
        val source = testSource(
            capabilities = SourceCapabilities(
                supportsUserProfile = true,
                supportsFollowLists = supportsFollowLists,
            ),
        )
        return DomainProfileDependenciesV2(
            sourceRepository = TestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                userProfileConnectors = setOf(connector),
            ),
            nowMs = { nowMs },
        )
    }

    private fun chatDependencies(pm: PmPagingRecorder): DomainChatDependenciesV2 {
        val source = testSource()
        return DomainChatDependenciesV2(
            sourceId = "discourse",
            sourceRepository = TestSourceRepository(listOf(source)),
            registry = DefaultConnectorRegistry(
                sources = setOf(source),
                privateMessageConnectors = setOf(pm),
            ),
            nowMs = { nowMs },
        )
    }

    private fun testSource(
        capabilities: SourceCapabilities = SourceCapabilities.Default,
    ): Source = object : Source {
        override val id: String = "discourse"
        override val name: String = "Discourse"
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
}

private class TestSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<ai.saniou.thread.domain.model.feed.AggregatedFeedPage> =
        Result.success(ai.saniou.thread.domain.model.feed.AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

/** Records the native page number the adapter asked the connector for. */
private class RecordingProfileConnector : UserProfileConnector {
    override val sourceId: String = "discourse"
    val topicPages = mutableListOf<Int>()
    val actionOffsets = mutableListOf<Int>()
    val followerPages = mutableListOf<Int>()

    override suspend fun getProfile(username: String): Result<UserProfile> =
        Result.success(
            UserProfile(
                id = "42",
                username = "alice",
                name = "Alice",
                createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 86_400_000),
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
    ): Result<List<UserActionItem>> {
        actionOffsets += offset
        return Result.success(
            listOf(
                UserActionItem(
                    kind = "900",
                    topicId = "t$offset",
                    postNumber = 1,
                    postId = null,
                    title = "主题 $offset",
                    excerpt = "",
                    username = "alice",
                    name = "Alice",
                    slug = "topic",
                    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 60_000),
                    url = "",
                ),
            ),
        )
    }

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<PagedResult<Topic>> {
        topicPages += page
        return Result.success(
            PagedResult(
                data = listOf(topic("t$page")),
                // The real connector's "there is another page" signal.
                nextCursor = if (page < 2) "${page + 1}" else null,
            ),
        )
    }

    override suspend fun getFollowers(username: String, page: Int): Result<FollowListPage> {
        followerPages += page
        return if (page == 0) {
            Result.success(
                FollowListPage(
                    users = listOf(
                        FollowUser(id = "1", username = "bob"),
                        FollowUser(id = "2", username = "carol"),
                    ),
                    page = 0,
                    more = false,
                ),
            )
        } else {
            Result.success(FollowListPage(page = page, more = false))
        }
    }

    override suspend fun getFollowing(username: String, page: Int): Result<FollowListPage> =
        getFollowers(username, page)
}

private class PmPagingRecorder : PrivateMessageConnector {
    override val sourceId: String = "discourse"
    val pages = mutableListOf<Pair<PrivateMessageFolder, Int>>()

    override suspend fun list(
        folder: PrivateMessageFolder,
        page: Int,
    ): Result<PagedResult<Topic>> {
        pages += folder to page
        return Result.success(
            PagedResult(
                data = listOf(topic("pm-$folder-$page")),
                nextCursor = if (page < 2) "${page + 1}" else null,
            ),
        )
    }
}

private fun topic(id: String): Topic = Topic(
    id = id,
    channelId = "dev",
    channelName = "开发",
    title = "主题 $id",
    content = "正文",
    summary = "摘要 $id",
    author = Author(id = "42", name = "Alice"),
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 60_000),
    commentCount = 1,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://discourse.example.com/t/$id",
    tags = emptyList(),
)
