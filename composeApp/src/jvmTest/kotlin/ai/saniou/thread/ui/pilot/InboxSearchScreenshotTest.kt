package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.ui.pages.inbox.ThreadInboxDependencies
import ai.saniou.thread.ui.pages.inbox.ThreadInboxPage
import ai.saniou.thread.ui.pages.inbox.ThreadInboxTestTags
import ai.saniou.thread.ui.pages.search.SourceSearchConnector
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.search.ThreadSearchPage
import ai.saniou.thread.ui.pages.search.ThreadSearchTestTags
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The E5 screenshot: Inbox's three panes with a selected event's detail on top, Search's
 * empty state with the real query-history 热门搜索 block below, stitched into one
 * `design-inbox-search.png`.
 *
 * Both halves render the real pages against real-shaped ports, so the shot proves the
 * layout and the honesty rules (a selected event's own fields in the detail column, a hot
 * block that exists only because a query history exists).
 */
@OptIn(ExperimentalTestApi::class)
class InboxSearchScreenshotTest {

    @Test
    fun inboxThreePaneAndSearchEmptyState() {
        val (inbox, canvas) = shootInbox()
        val search = shootSearch()
        // The panels are captured from roots that fill the test window; stitched raw they
        // left a transparent gutter (the report read 80% see-through pixels). `stitchPanels`
        // trims and flattens onto the theme canvas, and the assertion makes a regression
        // fail the build instead of shipping another hole.
        val combined = stitchPanels(inbox, search, gutterColor = canvas)
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-inbox-search.png"))
        combined.assertNoDefectBands("design-inbox-search.png")
    }

    private fun shootInbox(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var canvas = 0
        runDesktopComposeUiTest(width = 1440, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    // Painted with the theme canvas: the page does not fill its own root, and
                    // an unpainted root captures as a transparent hole in the stitched board.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e5-inbox-root"),
                    ) {
                        canvas = ThreadTheme.colors.canvas.toArgb()
                        ThreadInboxPage(
                            dependencies = ThreadInboxDependencies(
                                inboxRepository = E5InboxRepository,
                                inboxPagingRepository = E5InboxPagingRepository,
                                onOpen = {},
                                sourceLabel = { id -> if (id == "nmb") "A岛" else null },
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            // The rail, list and detail are all on screen at this width.
            onNodeWithTag(ThreadInboxTestTags.Rail).assertExists()
            onNodeWithTag(ThreadInboxTestTags.List).assertExists()
            onNodeWithTag(ThreadInboxTestTags.Detail).assertExists()
            onNodeWithText("清风徐来 在帖子中提到了你").performClick()
            waitForIdle()
            onNodeWithText("A岛").assertExists()
            image = onNodeWithTag("e5-inbox-root").captureToImage().toAwtImage()
        }
        return image to canvas
    }

    private fun shootSearch(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1440, height = 460) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e5-search-root"),
                    ) {
                        ThreadSearchPage(
                            dependencies = ThreadSearchDependencies(
                                connectors = listOf(SourceSearchConnector("nmb", E5SearchConnector)),
                                sourceLabel = { "A岛" },
                                searchHistory = E5SearchHistory,
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            // 热门搜索 exists because this device really recorded these queries.
            onNodeWithTag(ThreadSearchTestTags.RecentQueries).assertExists()
            onNodeWithText("热门搜索").assertExists()
            image = onNodeWithTag("e5-search-root").captureToImage().toAwtImage()
        }
        return image
    }
}

/** Real-shaped inbox rows: one mention (with body), one like, one system notice. */
private object E5InboxEvents {
    val rows = listOf(
        InboxEvent(
            id = "n1",
            kind = InboxKind.MENTION,
            sourceId = "nmb",
            title = "提到了你",
            summary = "最近在用 Pi Coding Agent 处理邮件，想请教社区里有没有推荐的邮件工具？",
            reference = ContentReference(
                kind = ContentReferenceKind.TOPIC,
                id = "1024",
                sourceId = "nmb",
            ),
            occurredAt = Instant.fromEpochMilliseconds(1_000_000),
            actorName = "清风徐来",
        ),
        InboxEvent(
            id = "n2",
            kind = InboxKind.LIKE,
            sourceId = "nmb",
            title = "赞了你的帖子",
            summary = "赞了你的帖子",
            reference = ContentReference(
                kind = ContentReferenceKind.TOPIC,
                id = "2048",
                sourceId = "nmb",
            ),
            occurredAt = Instant.fromEpochMilliseconds(900_000),
            actorName = "猫的天空",
        ),
        InboxEvent(
            id = "n3",
            kind = InboxKind.REPLY,
            sourceId = "nmb",
            title = "回复了你的帖子",
            summary = "也可以试试网易邮箱大师，配置简单。",
            reference = ContentReference(
                kind = ContentReferenceKind.TOPIC,
                id = "4096",
                sourceId = "nmb",
            ),
            occurredAt = Instant.fromEpochMilliseconds(800_000),
            actorName = "猫的天空",
            readAt = Instant.fromEpochMilliseconds(810_000),
        ),
    )
}

private object E5InboxRepository : InboxRepository {
    override fun getInbox(filter: InboxFilter) = flowOf(PagingData.empty<InboxEvent>())
    override fun observeSummary() = flowOf(InboxSummary(total = 3, unread = 2))
    override suspend fun upsert(event: InboxEvent) = Unit
    override suspend fun markRead(id: String, read: Boolean) = Unit
    override suspend fun markAllRead(filter: InboxFilter) = Unit
    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = Unit
    override suspend fun delete(id: String) = Unit
}

private object E5InboxPagingRepository : InboxPagingRepository {
    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int) =
        InboxPage(items = E5InboxEvents.rows)

    override suspend fun getInboxPage(
        filter: InboxFilter,
        request: PageRequest,
    ): Result<Page<InboxEvent>> = Result.success(Page(items = E5InboxEvents.rows))

    override suspend fun getInboxFilterCounts() = InboxFilterCounts(all = 3, unread = 2, mentions = 1)

    override suspend fun getUnreadSourceIds(filter: InboxFilter) = listOf("nmb")

    override suspend fun getInboxEvent(id: String) = E5InboxEvents.rows.firstOrNull { it.id == id }

    override fun observeMutedSourceIds(): Flow<Set<String>> = flowOf(emptySet())
}

/** The device's own query log, exactly what SearchHistoryRepositoryImpl would return. */
private object E5SearchHistory : SearchHistoryRepository {
    override fun observeRecent(limit: Int) = flowOf(
        listOf("Pi Coding Agent", "Arch Linux", "Thread 客户端", "邮件工具"),
    )

    override suspend fun record(query: String) = Unit
    override suspend fun clear() = Unit
}

private object E5SearchConnector : ForumSearchConnector {
    override val sourceId: String = "nmb"
    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())
    override fun searchComments(query: String): Flow<PagingData<Comment>> = flowOf(PagingData.empty())
    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.success(ForumSearchResult())

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = Result.success(
        SearchHitPage(
            topics = Page(
                items = listOf(
                    Topic(
                        id = "t1",
                        channelId = "c1",
                        channelName = "综合版",
                        title = "主题 $query",
                        content = "正文",
                        summary = null,
                        author = Author(id = "a1", name = "清风徐来"),
                        createdAt = Instant.fromEpochMilliseconds(0),
                        commentCount = 28,
                        agreeCount = 96,
                        sourceId = "nmb",
                        sourceName = "A岛",
                        sourceUrl = "https://example.com",
                    ),
                ),
            ),
        ),
    )
}
