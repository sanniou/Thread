package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.ui.pilot.WorkspaceInboxRepository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Home / Library structural parity: the continue-reading grid only paints rows that really
 * carry art, the rail only appears at the wide breakpoint, 推荐关注 exists only when a source
 * reports a followable channel, and 热门 is a real filtered read rather than the 推荐 list.
 */
@OptIn(ExperimentalTestApi::class)
class HomeParityTest {

    private fun homeDependencies(
        history: HistoryRepository = ParityHistoryRepository(historyRows()),
        sources: ParitySourceRepository = ParitySourceRepository(),
    ) = ThreadHomeDependencies(
        historyRepository = history,
        inboxRepository = WorkspaceInboxRepository(),
        sourceRepository = sources,
        onOpenDestination = {},
    )

    @Test
    fun continueReadingGridSkipsRowsWithoutACover() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadHomePage(dependencies = homeDependencies())
            }
        }
        waitForIdle()

        onNodeWithText("有封面的帖子").assertExists()
        onNodeWithText("另一篇有封面的帖子").assertExists()
        // No cover → no tile; the reply row has no art of its own either.
        onNodeWithText("没有封面的帖子").assertDoesNotExist()
        onNodeWithText("一条回复记录").assertDoesNotExist()
    }

    @Test
    fun railOnlyAppearsAtTheWideBreakpoint() = runDesktopComposeUiTest(width = 1000, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadHomePage(dependencies = homeDependencies())
            }
        }
        waitForIdle()
        onNodeWithText("推荐话题").assertDoesNotExist()
    }

    @Test
    fun wideRailShowsRealRecommendedTopicsAndFollowSuggestions() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(
                        dependencies = homeDependencies(sources = ParitySourceRepository(followable = true)),
                    )
                }
            }
            waitForIdle()

            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("推荐关注").assertExists()
            onNodeWithText("尚未关注的话题").assertExists()
        }

    @Test
    fun railOmitsFollowSuggestionsWhenNoSourceReportsFollowState() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(dependencies = homeDependencies())
                }
            }
            waitForIdle()

            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("推荐关注").assertDoesNotExist()
        }

    @Test
    fun aFollowCapableSourceWithNothingFollowedStillOmitsTheSection() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(
                        dependencies = homeDependencies(
                            sources = ParitySourceRepository(followable = true, followsNothing = true),
                        ),
                    )
                }
            }
            waitForIdle()

            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("推荐关注").assertDoesNotExist()
        }

    @Test
    fun hotTabAsksTheRepositoryForTheHotFilter() = runDesktopComposeUiTest(width = 1200, height = 900) {
        val sources = ParitySourceRepository(hotTopics = listOf(parityTopic("hot-1", "热门话题一")))
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadHomePage(dependencies = homeDependencies(sources = sources))
            }
        }
        waitForIdle()

        onNodeWithText("热门").performClick()
        waitForIdle()

        assertEquals(1, sources.hotReads)
        assertEquals(FeedFilter.HOT, sources.lastFilter)
        onNodeWithText("热门话题一").assertExists()
    }
}

/** The empty/paging store: only [observeRecent] answers, with the rows the test supplies. */
internal class ParityHistoryRepository(
    private val recent: List<HistoryItem>,
) : HistoryRepository {
    override fun getHistory(typeFilter: String?) = flowOf(PagingData.empty<HistoryItem>())

    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(recent.take(limit))

    override suspend fun addToHistory(item: HistoryItem) = Unit

    override suspend fun clearHistory() = Unit
}

internal fun historyRows(): List<HistoryItem> = listOf(
    historyPost("p1", "有封面的帖子", withImage = true),
    historyPost("p2", "没有封面的帖子", withImage = false),
    historyPost("p3", "另一篇有封面的帖子", withImage = true),
    historyPost("p4", "第三篇有封面的帖子", withImage = true),
    historyPost("p5", "第四篇有封面的帖子", withImage = true),
    HistoryReply(
        replyId = "r1",
        sourceId = "discourse",
        topicId = "p1",
        topicTitle = "一条回复记录",
        postId = "1",
        floor = 2,
        excerpt = "回复内容",
        accessTime = Instant.fromEpochMilliseconds(1_700_000_000_000),
    ),
)

internal fun historyPost(id: String, title: String, withImage: Boolean) = HistoryPost(
    post = parityTopic(id, title).copy(
        images = if (withImage) {
            listOf(Image(originalUrl = "https://example.com/$id.jpg", thumbnailUrl = ""))
        } else {
            emptyList()
        },
    ),
    accessTime = Instant.fromEpochMilliseconds(1_700_000_000_000),
)

internal fun parityTopic(id: String, title: String): Topic = Topic(
    id = id,
    channelId = "c1",
    channelName = "综合版",
    title = title,
    content = "正文",
    summary = null,
    author = Author(id = "a1", name = "Alice"),
    createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
    commentCount = 3,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t/$id",
)

/** Source double: declares aggregation, optionally channel follow, and the latest/hot filters. */
internal class ParitySource(
    override val id: String = "discourse",
    private val channels: List<Channel> = emptyList(),
    private val followable: Boolean = false,
) : Source {
    override val name: String = "Discourse"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("Login")
    override val capabilities = SourceCapabilities(
        supportsFeedAggregation = true,
        supportsChannelFollow = followable,
        feed = FeedCapabilities(filters = setOf(FeedFilter.LATEST, FeedFilter.HOT)),
    )

    override fun observeChannels(): Flow<List<Channel>> = flowOf(channels)
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())

    override fun getChannel(channelId: String): Flow<Channel?> =
        flowOf(channels.firstOrNull { it.id == channelId })
}

internal fun parityChannel(id: String, name: String, followed: Boolean?) = Channel(
    id = id,
    name = name,
    displayName = name,
    description = "板块说明",
    descriptionText = null,
    groupId = "g1",
    groupName = "综合",
    sourceName = "Discourse",
    sort = 1,
    topicCount = 42,
    postCount = 84,
    autoDelete = null,
    isFollowed = followed,
)

/** Repository double that records which aggregate read the page asked for. */
internal class ParitySourceRepository(
    followable: Boolean = false,
    followsNothing: Boolean = false,
    private val recommendedTopics: List<Topic> = listOf(parityTopic("rec-1", "推荐话题一")),
    private val hotTopics: List<Topic> = emptyList(),
) : SourceRepository {
    var hotReads: Int = 0
    var lastFilter: FeedFilter? = null
    private val sources = listOf(
        ParitySource(
            channels = if (followable && followsNothing) {
                listOf(parityChannel("c1", "尚未关注的话题", followed = false))
            } else if (followable) {
                // A real following source: one channel already followed, one not yet.
                listOf(
                    parityChannel("c0", "已经关注的板块", followed = true),
                    parityChannel("c1", "尚未关注的话题", followed = false),
                )
            } else {
                listOf(parityChannel("c1", "已经关注的板块", followed = true))
            },
            followable = followable,
        ),
    )

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(
        AggregatedFeedPage(topics = recommendedTopics, hasMore = false),
    )

    override suspend fun getAggregatedFeedFiltered(
        page: Int,
        filter: FeedFilter,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> {
        hotReads += 1
        lastFilter = filter
        return Result.success(AggregatedFeedPage(topics = hotTopics, hasMore = false))
    }

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
