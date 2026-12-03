package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.article.ArticleSummaryV2
import ai.saniou.thread.v2.article.ArticleV2
import ai.saniou.thread.v2.article.testArticleV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.reduceWorkbenchNav
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Shell wiring for the Reader route: the Library header opens it, the reader
 * page owns its header, an article row pushes the article route, and back pops
 * Reader → Library.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderHostWiringTest {

    private val shellSource = ThreadV2Source(
        id = "feed",
        name = "订阅",
        accent = ThreadSourceV2.Feed,
    )

    @Composable
    private fun Host(
        reader: ReaderDependenciesV2,
        article: ArticleDependenciesV2,
    ) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(shellSource),
                feedDependencies = EmptyReaderFeedDependencies,
                threadDependencies = FailingReaderThreadDependencies,
                libraryDependencies = EmptyReaderLibraryDependencies,
                inboxDependencies = EmptyReaderInboxDependencies,
                articleDependencies = article,
                readerDependencies = reader,
                initialNavState = libraryNav(),
            )
        }
    }

    @Test
    fun libraryOpensReaderAndAnArticleRowOpensTheArticleRoute() = runComposeUiTest {
        val reader = FakeHostReaderDependencies()
        val article = FakeHostArticleDependencies()
        setContent { Host(reader, article) }
        waitForIdle()

        onNodeWithTag("v2-library-page").assertExists()
        onNodeWithContentDescription("打开订阅").performClick()
        waitUntil(timeoutMillis = 5_000) { reader.pageCalls > 0 }
        waitForIdle()

        onNodeWithTag("v2-reader-page").assertExists()
        assertTrue(onAllNodesWithText("从资料库进入订阅").fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("订阅源").fetchSemanticsNodes().isNotEmpty())

        onAllNodesWithText("从资料库进入订阅")[0].performClick()
        waitUntil(timeoutMillis = 5_000) { article.loadCalls > 0 }
        waitForIdle()

        onNodeWithTag("v2-article-page").assertExists()
        assertEquals(listOf("article-1" to true), article.readCalls)

        onNodeWithContentDescription("返回").performClick()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("从资料库进入订阅").fetchSemanticsNodes().isNotEmpty()
        }
        waitForIdle()
        onNodeWithTag("v2-reader-page").assertExists()
        assertTrue(reader.pageCalls >= 2)

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()
        onNodeWithTag("v2-reader-page").assertDoesNotExist()
        onNodeWithTag("v2-library-page").assertExists()
    }

    private fun libraryNav(): WorkbenchNavState = reduceWorkbenchNav(
        WorkbenchNavState(),
        WorkbenchAction.SelectDestination(WorkbenchDestination.Library),
    )
}

private class FakeHostReaderDependencies : ReaderDependenciesV2 {
    var pageCalls: Int = 0

    override fun observeSources(): Flow<List<ReaderSourceV2>> = flowOf(
        listOf(readerSource("src-tech", "技术与生活")),
    )

    override fun observeScheduler(): Flow<ReaderSchedulerV2?> = flowOf(null)

    override suspend fun articlePage(
        query: ReaderArticleQueryV2,
        offset: Int,
        limit: Int,
    ): Result<ReaderArticlePageV2> {
        pageCalls += 1
        return Result.success(
            ReaderArticlePageV2(
                items = listOf(
                    readerArticle(
                        id = "article-1",
                        sourceId = "src-tech",
                        sourceName = "技术与生活",
                        title = "从资料库进入订阅",
                    ),
                ),
                totalCount = 1,
            ),
        )
    }

    override suspend fun articleCounts(
        query: ReaderArticleQueryV2,
    ): Result<ReaderFilterCountsV2> =
        Result.success(ReaderFilterCountsV2(all = 1, unread = 1, bookmarked = 0))

    override suspend fun refreshAll(): Result<ReaderRefreshReportV2> =
        Result.success(ReaderRefreshReportV2())

    override suspend fun refreshSource(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun refreshDueNow(): Result<ReaderRefreshReportV2> =
        Result.failure(UnsupportedOperationException("scheduler is not part of this wiring test"))

    override suspend fun updateSourceRefresh(
        sourceId: String,
        autoRefresh: Boolean,
        refreshIntervalMs: Long,
    ): Result<ReaderSourceV2> = Result.success(readerSource("src-tech", "技术与生活"))

    override suspend fun addSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2> =
        Result.failure(UnsupportedOperationException())

    override suspend fun updateSource(draft: ReaderSourceDraftV2): Result<ReaderSourceV2> =
        Result.failure(UnsupportedOperationException())

    override suspend fun deleteSource(sourceId: String): Result<Unit> = Result.success(Unit)

    override suspend fun exportSubscriptions(
        format: ReaderTransferFormatV2,
    ): Result<String> = Result.success("")

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderTransferFormatV2,
    ): Result<ReaderImportSummaryV2> = Result.success(ReaderImportSummaryV2())

    override fun openArticle(articleId: String) = Unit

    override fun copyArticleLink(link: String) = Unit

    override fun shareArticle(title: String, link: String) = Unit

    override fun copyText(text: String) = Unit
}

private class FakeHostArticleDependencies : ArticleDependenciesV2 {
    var loadCalls: Int = 0
    val readCalls = mutableListOf<Pair<String, Boolean>>()

    override suspend fun load(articleId: String): Result<ArticleV2> {
        loadCalls += 1
        return Result.success(
            testArticleV2(
                id = articleId,
                title = "从资料库进入订阅",
                imageUrl = null,
            ),
        )
    }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> =
        Result.success(Unit)

    override suspend fun setRead(articleId: String, read: Boolean): Result<Unit> {
        readCalls += articleId to read
        return Result.success(Unit)
    }

    override suspend fun related(articleId: String, limit: Int): List<ArticleSummaryV2> =
        emptyList()

    override fun openOriginal(link: String) = Unit

    override fun share(title: String, link: String) = Unit

    override fun copyLink(link: String) = Unit
}

private object EmptyReaderLibraryDependencies : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(LibraryPageDataV2(items = emptyList(), nextOffset = null))

    override suspend fun remove(bookmarkId: String): Result<Unit> = Result.success(Unit)
}

private object EmptyReaderFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private object FailingReaderThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this wiring test"))
}

private object EmptyReaderInboxDependencies : InboxDependenciesV2 {
    override fun observe(limit: Int): Flow<List<InboxItemV2>> = flowOf(emptyList())

    override suspend fun markRead(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(): Result<Unit> = Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)
}
