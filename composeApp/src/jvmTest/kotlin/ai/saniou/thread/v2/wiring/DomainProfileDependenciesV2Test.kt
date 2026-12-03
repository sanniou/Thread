package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.UserProfileConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.v2.profile.ProfileOriginV2
import ai.saniou.thread.v2.profile.ProfileUnsupportedExceptionV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

class DomainProfileDependenciesV2Test {

    private val nowMs = 2_000_000_000L

    @Test
    fun fullProfileConnectorMapsEveryReturnedField() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()

        assertEquals(ProfileOriginV2.Full, profile.origin)
        assertEquals("discourse", profile.sourceId)
        assertEquals("Discourse", profile.sourceName)
        assertEquals("alice", profile.username)
        assertEquals("Alice", profile.displayName)
        assertEquals("https://cdn.example.com/alice.png", profile.avatarUrl)
        assertEquals("Hello world", profile.bio)
        assertEquals("Regular", profile.title)
        assertEquals(3, profile.trustLevel)
        assertTrue(profile.isModerator)
        assertFalse(profile.isAdmin)
        assertEquals(12, profile.topicCount)
        assertEquals(345, profile.postCount)
        assertEquals(890, profile.likesReceived)
        assertEquals(90, profile.followerCount)
        assertEquals(8, profile.followingCount)
        assertFalse(profile.isFollowing)
        // Discourse advertises can_follow but registers no relation connector.
        assertFalse(profile.canFollow)
        assertFalse(profile.canReport)
        assertNotNull(profile.joinedLabel)
        assertNotNull(profile.lastSeenLabel)
        assertEquals(ThreadSourceV2.Discourse, profile.accent)
    }

    @Test
    fun relationFallbackMapsOnlyTheFieldsItProvides() = runTest {
        val relation = ProfileTestUserRelationConnector(
            sourceId = "tieba",
            profile = Result.success(
                UserRelationProfile(
                    userId = "778899",
                    name = "贴吧用户",
                    avatar = "https://cdn.example.com/tieba.png",
                    intro = "只在贴吧出现。",
                    isFollowing = true,
                    fansCount = 41L,
                    followCount = 7L,
                    sex = 2,
                ),
            ),
        )
        val dependencies = dependencies(
            profile = null,
            relation = relation,
            source = profileTestSource("tieba", "贴吧"),
        )

        val profile = dependencies.load("tieba", "778899").getOrThrow()

        assertEquals(ProfileOriginV2.RelationOnly, profile.origin)
        assertEquals("贴吧用户", profile.displayName)
        assertEquals("", profile.username)
        assertEquals("只在贴吧出现。", profile.bio)
        assertEquals(41, profile.followerCount)
        assertEquals(7, profile.followingCount)
        assertTrue(profile.isFollowing)
        assertTrue(profile.canFollow)
        assertNull(profile.trustLevel)
        assertNull(profile.topicCount)
        assertNull(profile.postCount)
        assertNull(profile.joinedLabel)
        assertFalse(profile.isAdmin)
        assertFalse(profile.isModerator)
        assertEquals(ThreadSourceV2.Tieba, profile.accent)
    }

    @Test
    fun sourceWithoutProfileOrRelationIsUnsupported() = runTest {
        val dependencies = dependencies(
            profile = null,
            relation = null,
            source = profileTestSource("nmb", "A岛"),
        )

        val result = dependencies.load("nmb", "anon")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ProfileUnsupportedExceptionV2)
    }

    @Test
    fun summaryTopicsAndActionsKeepRealFieldsAndPaging() = runTest {
        val connector = ProfileTestUserProfileConnector(
            profile = Result.success(domainProfile()),
            summary = Result.success(
                UserSummary(
                    daysVisited = 128,
                    postsReadCount = 9_876,
                    topicsEntered = 543,
                    likesGiven = 67,
                    likesReceived = 890,
                    topicCount = 12,
                    postCount = 345,
                    timeReadSeconds = 7_200,
                    bookmarkCount = 21,
                ),
            ),
            topics = Result.success(
                PagedResult(
                    data = listOf(domainTopic("t1", "第一条")),
                    nextCursor = "2",
                ),
            ),
            actions = Result.success(
                listOf(
                    domainAction("t1", postNumber = 12, title = "第一条", excerpt = "真实摘要"),
                ),
            ),
        )
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val summary = dependencies.summary("discourse", "alice").getOrThrow()
        assertEquals(128, summary.daysVisited)
        assertEquals(9_876, summary.postsReadCount)
        assertEquals(543, summary.topicsEntered)
        assertEquals(7_200, summary.timeReadSeconds)
        assertEquals(21, summary.bookmarkCount)

        val topics = dependencies.topics("discourse", "alice", page = 0).getOrThrow()
        assertEquals(listOf("t1"), topics.items.map { it.topicId })
        assertEquals("第一条", topics.items.single().feed.title)
        assertEquals(2, topics.nextPage)
        assertEquals(listOf(0), connector.topicRequests)

        val actions = dependencies.actions("discourse", "alice", filter = "5", offset = 20)
            .getOrThrow()
        assertEquals(1, actions.items.size)
        assertEquals("回复 #12", actions.items.single().label)
        assertEquals("t1", actions.items.single().topicId)
        assertEquals(21, actions.nextOffset)
        assertEquals(Triple("alice", "5", 20), connector.actionRequests.single())
    }

    @Test
    fun followBlockCopyAndOpenThreadReachTheirPorts() = runTest {
        val relation = ProfileTestUserRelationConnector(
            sourceId = "tieba",
            followResult = Result.success("已关注"),
            unfollowResult = Result.success("已取消关注"),
        )
        val blocks = ProfileTestContentBlockRepository()
        var copied: String? = null
        var opened: Pair<String, String>? = null
        val dependencies = DomainProfileDependenciesV2(
            sourceRepository = ProfileTestSourceRepository(
                listOf(profileTestSource("tieba", "贴吧")),
            ),
            registry = DefaultConnectorRegistry(
                sources = setOf(profileTestSource("tieba", "贴吧")),
                userRelationConnectors = setOf(relation),
            ),
            contentBlockRepository = blocks,
            onCopy = { copied = it },
            onOpenThread = { sourceId, topicId -> opened = sourceId to topicId },
            nowMs = { nowMs },
        )

        assertEquals("已关注", dependencies.follow("tieba", "778899").getOrThrow())
        assertEquals("已取消关注", dependencies.unfollow("tieba", "778899").getOrThrow())
        assertEquals(listOf("778899"), relation.follows)
        assertEquals(listOf("778899"), relation.unfollows)

        dependencies.block("tieba", "778899").getOrThrow()
        assertEquals(listOf("778899"), blocks.blockedUsers)
        assertEquals(listOf("778899"), blocks.rules.map { it.userId })

        dependencies.copyId("778899")
        assertEquals("778899", copied)

        dependencies.openThread("tieba", "t1")
        assertEquals("tieba" to "t1", opened)
    }

    @Test
    fun reportRemainsUnavailable() = runTest {
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val dependencies = dependencies(
            profile = connector,
            relation = null,
            source = profileTestSource("discourse", "Discourse"),
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()
        val report = dependencies.report("discourse", "alice")

        assertFalse(profile.canReport)
        assertTrue(report.isFailure)
    }

    @Test
    fun currentAccountMarksTheProfileAsSelfAndDisablesFollow() = runTest {
        val account = Account(
            id = "account-1",
            sourceId = "discourse",
            alias = "alice",
            value = "cookie",
            uid = "alice",
            avatar = null,
            extraData = null,
            sort = 0,
            isCurrent = true,
            lastUsedAt = Instant.fromEpochMilliseconds(0),
            createdAt = Instant.fromEpochMilliseconds(0),
        )
        val connector = ProfileTestUserProfileConnector(profile = Result.success(domainProfile()))
        val relation = ProfileTestUserRelationConnector(sourceId = "discourse")
        val dependencies = DomainProfileDependenciesV2(
            sourceRepository = ProfileTestSourceRepository(
                listOf(profileTestSource("discourse", "Discourse")),
            ),
            registry = DefaultConnectorRegistry(
                sources = setOf(profileTestSource("discourse", "Discourse")),
                userProfileConnectors = setOf(connector),
                userRelationConnectors = setOf(relation),
            ),
            accountRepository = ProfileTestAccountRepository(listOf(account)),
            nowMs = { nowMs },
        )

        val profile = dependencies.load("discourse", "alice").getOrThrow()

        assertTrue(profile.isCurrentUser)
        assertFalse(profile.canFollow)
    }

    private fun dependencies(
        profile: UserProfileConnector?,
        relation: UserRelationConnector?,
        source: Source,
    ): DomainProfileDependenciesV2 = DomainProfileDependenciesV2(
        sourceRepository = ProfileTestSourceRepository(listOf(source)),
        registry = DefaultConnectorRegistry(
            sources = setOf(source),
            userProfileConnectors = setOfNotNull(profile),
            userRelationConnectors = setOfNotNull(relation),
        ),
        nowMs = { nowMs },
    )
}

private fun domainProfile(): UserProfile = UserProfile(
    id = "42",
    username = "alice",
    name = "Alice",
    avatar = "https://cdn.example.com/alice.png",
    title = "Regular",
    bio = "<p>Hello <strong>world</strong></p>",
    trustLevel = 3,
    admin = false,
    moderator = true,
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 90L * 24 * 60 * 60 * 1000),
    lastSeenAt = Instant.fromEpochMilliseconds(2_000_000_000L - 3L * 60 * 60 * 1000),
    topicCount = 12,
    postCount = 345,
    likesGiven = 67,
    likesReceived = 890,
    isFollowed = false,
    canFollow = true,
    followerCount = 90,
    followingCount = 8,
)

private fun domainTopic(id: String, title: String): Topic = Topic(
    id = id,
    channelId = "dev",
    channelName = "开发",
    title = title,
    content = "正文",
    summary = "摘要 $id",
    author = Author(id = "alice", name = "Alice"),
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 60_000),
    commentCount = 31,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://discourse.example.com/t/$id",
    tags = emptyList(),
)

private fun domainAction(
    topicId: String,
    postNumber: Int,
    title: String,
    excerpt: String,
): UserActionItem = UserActionItem(
    kind = "900",
    topicId = topicId,
    postNumber = postNumber,
    postId = "900",
    title = title,
    excerpt = excerpt,
    username = "alice",
    name = "Alice",
    slug = "topic",
    createdAt = Instant.fromEpochMilliseconds(2_000_000_000L - 120_000),
    url = "https://discourse.example.com/t/$topicId/$postNumber",
)

private class ProfileTestUserProfileConnector(
    override val sourceId: String = "discourse",
    var profile: Result<UserProfile> = Result.failure(UnsupportedOperationException("unused")),
    var summary: Result<UserSummary> = Result.success(UserSummary()),
    var topics: Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList())),
    var actions: Result<List<UserActionItem>> = Result.success(emptyList()),
) : UserProfileConnector {
    val topicRequests = mutableListOf<Int>()
    val actionRequests = mutableListOf<Triple<String, String?, Int>>()

    override suspend fun getProfile(username: String): Result<UserProfile> = profile

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> = profile

    override suspend fun getSummary(username: String): Result<UserSummary> = summary

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> {
        actionRequests += Triple(username, filter, offset)
        return actions
    }

    override suspend fun getCreatedTopics(
        username: String,
        page: Int,
    ): Result<PagedResult<Topic>> {
        topicRequests += page
        return topics
    }
}

private class ProfileTestUserRelationConnector(
    override val sourceId: String,
    var profile: Result<UserRelationProfile> = Result.success(
        UserRelationProfile(userId = "778899", name = "贴吧用户"),
    ),
    var followResult: Result<String> = Result.success("已关注"),
    var unfollowResult: Result<String> = Result.success("已取消关注"),
) : UserRelationConnector {
    val follows = mutableListOf<String>()
    val unfollows = mutableListOf<String>()

    override suspend fun getProfile(userId: String): Result<UserRelationProfile> = profile

    override suspend fun follow(userId: String): Result<String> {
        follows += userId
        return followResult
    }

    override suspend fun unfollow(userId: String): Result<String> {
        unfollows += userId
        return unfollowResult
    }
}

private class ProfileTestContentBlockRepository : ContentBlockRepository {
    val rules = mutableListOf<ContentBlock>()
    val blockedUsers = mutableListOf<String>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(rules.toList())

    override suspend fun getBlocks(): List<ContentBlock> = rules.toList()

    override suspend fun addKeywordRule(keywords: List<String>): ContentBlock {
        val block = ContentBlock(id = rules.size + 1L, type = ContentBlockType.KEYWORD, keywords = keywords)
        rules += block
        return block
    }

    override suspend fun addUserRule(userId: String?, userName: String?): ContentBlock {
        userId?.let { blockedUsers += it }
        val block = ContentBlock(
            id = rules.size + 1L,
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
        )
        rules += block
        return block
    }

    override suspend fun removeBlock(id: Long) {
        rules.removeAll { it.id == id }
    }

    override suspend fun clearBlocks() {
        rules.clear()
    }
}

private class ProfileTestAccountRepository(
    accounts: List<Account>,
) : AccountRepository {
    private val flow = MutableStateFlow(accounts)

    override fun getCurrentAccounts(): Flow<List<Account>> =
        flow.map { list -> list.filter { it.isCurrent } }

    override fun getAccounts(sourceId: String): Flow<List<Account>> =
        flow.map { list -> list.filter { it.sourceId == sourceId } }

    override fun getCurrentAccount(sourceId: String): Flow<Account?> =
        flow.map { list -> list.firstOrNull { it.sourceId == sourceId && it.isCurrent } }

    override suspend fun addAccount(account: Account) {
        flow.value = flow.value + account
    }

    override suspend fun updateAccount(account: Account) {
        flow.value = flow.value.map { if (it.id == account.id) account else it }
    }

    override suspend fun deleteAccount(id: String) {
        flow.value = flow.value.filterNot { it.id == id }
    }

    override suspend fun switchAccount(sourceId: String, id: String) {
        flow.value = flow.value.map { account ->
            if (account.sourceId == sourceId) account.copy(isCurrent = account.id == id) else account
        }
    }
}

private class ProfileTestSourceRepository(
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

private fun profileTestSource(id: String, name: String): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities.Default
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
