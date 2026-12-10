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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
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
    fun heroDotsFollowTheShownTopicAndShuffleAsksForTheNextPage() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val sources = ParitySourceRepository(
                pages = mapOf(
                    1 to listOf(
                        parityTopic("rec-1", "推荐话题一"),
                        parityTopic("rec-2", "推荐话题二"),
                        parityTopic("rec-3", "推荐话题三"),
                        parityTopic("rec-4", "推荐话题四"),
                    ),
                    2 to listOf(parityTopic("rec-5", "第二批话题")),
                    3 to listOf(parityTopic("rec-6", "第三批话题")),
                ),
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(dependencies = homeDependencies(sources = sources))
                }
            }
            waitForIdle()

            // Exactly three dots for `topics.take(3)`; the fourth topic is not a page.
            onNodeWithTag(HomeHeroTestTags.dot(0)).assertExists()
            onNodeWithTag(HomeHeroTestTags.dot(2)).assertExists()
            onNodeWithTag(HomeHeroTestTags.dot(3)).assertDoesNotExist()
            onNodeWithTag(HomeHeroTestTags.dot(0)).assertIsSelected()
            onNodeWithText("推荐 · 推荐话题一").assertExists()

            // The visible mark stays 6/8dp, but the hit target is the 44dp minimum: a 6dp
            // dot is not a control anyone can hit.
            val dot = onNodeWithTag(HomeHeroTestTags.dot(1)).getBoundsInRoot()
            assertTrue(
                dot.right.value - dot.left.value >= 44f,
                "dot hit target must be at least 44dp wide, was ${dot.right.value - dot.left.value}",
            )
            assertTrue(
                dot.bottom.value - dot.top.value >= 44f,
                "dot hit target must be at least 44dp tall, was ${dot.bottom.value - dot.top.value}",
            )

            // The dot names the topic it selects; the label follows the shown page.
            onNodeWithTag(HomeHeroTestTags.dot(1)).performClick()
            waitForIdle()
            onNodeWithTag(HomeHeroTestTags.dot(1)).assertIsSelected()
            onNodeWithText("推荐 · 推荐话题二").assertExists()

            // 换一批 asks for the *next* anchor, and the hero shows that page's rows.
            assertEquals(listOf(1), sources.requestedPages)
            onNodeWithTag(HomeHeroTestTags.Shuffle).performClick()
            waitForIdle()
            assertEquals(
                listOf(1, 2),
                sources.requestedPages,
                "换一批 must request the next aggregate page, not re-read page 1",
            )
            onNodeWithText("推荐 · 第二批话题").assertExists()

            // A second click advances again: the cursor follows the served page, so the
            // aggregate is walked page by page instead of re-reading page 1 forever.
            onNodeWithTag(HomeHeroTestTags.Shuffle).performClick()
            waitForIdle()
            assertEquals(listOf(1, 2, 3), sources.requestedPages)
            onNodeWithText("推荐 · 第三批话题").assertExists()
        }

    @Test
    fun shuffleWrapsToPageOneWhenTheNextPageIsEmpty() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val sources = ParitySourceRepository(
                pages = mapOf(
                    1 to listOf(parityTopic("rec-1", "推荐话题一"), parityTopic("rec-2", "推荐话题二")),
                    2 to emptyList(),
                ),
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(dependencies = homeDependencies(sources = sources))
                }
            }
            waitForIdle()

            onNodeWithTag(HomeHeroTestTags.Shuffle).performClick()
            waitForIdle()

            // The empty page 2 wrapped back to page 1 in the same click: the carousel still
            // shows real rows rather than an empty hero.
            assertEquals(listOf(1, 2, 1), sources.requestedPages)
            onNodeWithText("推荐 · 推荐话题一").assertExists()
            // The wrap returned the rows already on screen, so 换一批 stops pretending and
            // says so instead of offering another identical batch.
            onNodeWithText("没有更多推荐").assertExists()
            onNodeWithTag(HomeHeroTestTags.Shuffle).assertDoesNotExist()
        }

    @Test
    fun aPageThatSaysThereIsNoMoreEndsTheAggregateWithoutAThirdRequest() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val sources = ParitySourceRepository(
                pages = mapOf(
                    1 to listOf(parityTopic("rec-1", "推荐话题一"), parityTopic("rec-2", "推荐话题二")),
                    2 to listOf(parityTopic("rec-3", "第二批话题")),
                ),
                // Page 2 really has rows, but the repository also says it is the last page.
                hasMorePages = mapOf(2 to false),
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(dependencies = homeDependencies(sources = sources))
                }
            }
            waitForIdle()

            onNodeWithTag(HomeHeroTestTags.Shuffle).performClick()
            waitForIdle()

            // The page that ended the aggregate stays on screen, and the hero stops offering
            // a next batch because the repository already said there is none.
            onNodeWithText("推荐 · 第二批话题").assertExists()
            onNodeWithText("没有更多推荐").assertExists()
            onNodeWithTag(HomeHeroTestTags.Shuffle).assertDoesNotExist()
            assertEquals(
                listOf(1, 2),
                sources.requestedPages,
                "hasMore == false must not be followed by a third request",
            )
        }

    @Test
    fun anEmptyFirstPageSaysThereIsNothingMoreInsteadOfReReading() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val sources = ParitySourceRepository(pages = mapOf(1 to emptyList()))
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadHomePage(dependencies = homeDependencies(sources = sources))
                }
            }
            waitForIdle()

            onNodeWithText("没有更多推荐").assertExists()
            onNodeWithTag(HomeHeroTestTags.Shuffle).assertDoesNotExist()
            assertEquals(listOf(1), sources.requestedPages, "no batch exists, so nothing may be re-read")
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

/**
 * Repository double that records the exact aggregate anchors the page asked for.
 *
 * [pages] is the paging the repository really serves: a page number missing from the map is
 * an empty page, which is how the end of the aggregate is expressed. The read counter alone
 * cannot prove 换一批 advanced, so the anchors themselves are asserted.
 */
internal class ParitySourceRepository(
    followable: Boolean = false,
    followsNothing: Boolean = false,
    private val recommendedTopics: List<Topic> = listOf(parityTopic("rec-1", "推荐话题一")),
    private val hotTopics: List<Topic> = emptyList(),
    private val pages: Map<Int, List<Topic>>? = null,
    // The repository's own answer about a further page. It is what the page must honour, so
    // it is supplied by the test instead of being hardcoded false in every read.
    private val hasMorePages: Map<Int, Boolean> = emptyMap(),
    private val defaultHasMore: Boolean = true,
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

    /** Every aggregate page the page asked for, in order. */
    val requestedPages: MutableList<Int> = mutableListOf()

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> {
        requestedPages += page
        val served = pages?.let { it[page].orEmpty() } ?: recommendedTopics
        val hasMore = hasMorePages[page] ?: defaultHasMore
        return Result.success(AggregatedFeedPage(topics = served, hasMore = hasMore))
    }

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
