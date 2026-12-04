package ai.saniou.thread.v2.article

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.v2.EmptyInboxPortV2
import ai.saniou.thread.v2.EmptyLibraryPortV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.library.LibraryTypeV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Shell wiring for the article route: Library article bookmarks open the reader,
 * the route renders without the shell's reading header, and back pops the route.
 */
@OptIn(ExperimentalTestApi::class)
class ArticleHostWiringTest {

    private val source = ThreadV2Source(
        id = "feed",
        name = "订阅",
        accent = ThreadSourceV2.Feed,
    )

    @Composable
    private fun Host(
        dependencies: ArticleDependenciesV2,
        library: LibraryDependenciesV2,
        nav: WorkbenchNavState,
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
    ) {
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(source),
                feedDependencies = EmptyArticleFeedDependencies,
                threadDependencies = FailingArticleThreadDependencies,
                libraryDependencies = library,
                inboxDependencies = EmptyArticleInboxDependencies,
                articleDependencies = dependencies,
                initialNavState = nav,
            )
        }
    }

    private fun libraryNav(): WorkbenchNavState = reduceWorkbenchNav(
        WorkbenchNavState(),
        WorkbenchAction.SelectDestination(WorkbenchDestination.Library),
    )

    @Test
    fun aLibraryArticleBookmarkOpensTheReaderAndBackPopsIt() = runComposeUiTest {
        val article = FakeArticleDependencies()
        setContent { Host(article, ArticleLibraryDependencies, libraryNav()) }
        waitForIdle()

        onNodeWithTag("v2-library-page").assertExists()
        // The row opens the stored-payload detail sheet; its primary action hands
        // the article to the host route grammar.
        onNodeWithText("收藏的文章").performClick()
        onNodeWithText("阅读文章").performClick()
        waitUntil(timeoutMillis = 5_000) { article.loadCalls > 0 }
        waitForIdle()

        onNodeWithTag("v2-article-page").assertExists()
        onAllNodesWithText("Slow reading in a fast feed")[0].assertExists()
        // Mark-read happens once for the opened article.
        assertEquals(listOf("a1" to true), article.readCalls)

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()

        onNodeWithTag("v2-article-page").assertDoesNotExist()
        onNodeWithTag("v2-library-page").assertExists()
    }

    @Test
    fun theArticleRouteOwnsItsHeaderAndHidesThePendingPlaceholder() = runComposeUiTest {
        val article = FakeArticleDependencies()
        val nav = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.article("feed", "a1")),
        )
        setContent { Host(article, EmptyArticleLibraryDependencies, nav) }
        waitUntil(timeoutMillis = 5_000) { article.loadCalls > 0 }
        waitForIdle()

        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("v2-article-page").assertExists()
        onNodeWithContentDescription("返回").assertExists()
        onNodeWithText(
            "该路由仍在迁移到 Thread 2.0，暂未接入真实数据；当前只保留导航与返回。",
        ).assertDoesNotExist()
    }

    @Test
    fun aRelatedArticleOpensInTheSameReadingPane() = runComposeUiTest {
        val article = FakeArticleDependencies(
            article = testArticleV2(
                blocks = listOf(
                    ArticleBlockV2(ArticleBlockKindV2.Paragraph, "只有一段正文。"),
                ),
                imageUrl = null,
            ),
            related = listOf(testArticleSummary("a2", title = "下一篇长文")),
        )
        val nav = reduceWorkbenchNav(
            WorkbenchNavState(),
            WorkbenchAction.OpenRoute(WorkbenchRoutes.article("feed", "a1")),
        )
        setContent { Host(article, EmptyArticleLibraryDependencies, nav) }
        waitUntil(timeoutMillis = 5_000) { article.loadCalls > 0 }
        waitForIdle()

        onNodeWithText("下一篇长文").performClick()
        waitUntil(timeoutMillis = 5_000) { article.loadCalls >= 2 }
        waitForIdle()

        // The related row pushes `article(source=feed, article=a2)`, not a thread.
        onNodeWithTag("v2-article-page").assertExists()
        assertEquals(2, article.loadCalls)
    }
}

private object ArticleLibraryDependencies : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(
            LibraryPageDataV2(
                items = listOf(
                    LibraryItemV2(
                        bookmark = Bookmark.Quote(
                            id = "article_a1",
                            createdAt = Instant.fromEpochMilliseconds(1_000_000),
                            tags = emptyList(),
                            content = "收藏的文章",
                            sourceId = "a1",
                            sourceType = "article",
                        ),
                        type = LibraryTypeV2.Quote,
                        title = "收藏的文章",
                        snippet = "摘录",
                        meta = "2 小时前",
                        articleId = "a1",
                        source = ThreadSourceV2.Feed,
                    ),
                ),
                nextOffset = null,
            ),
        )

    override suspend fun remove(item: LibraryItemV2): Result<Unit> = Result.success(Unit)

    override suspend fun restore(bookmark: Bookmark): Result<Unit> = Result.success(Unit)
}

private val EmptyArticleLibraryDependencies: LibraryDependenciesV2 = EmptyLibraryPortV2

private object EmptyArticleFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private object FailingArticleThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this wiring test"))
}

private val EmptyArticleInboxDependencies: InboxDependenciesV2 = EmptyInboxPortV2
