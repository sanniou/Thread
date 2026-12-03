package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SearchShellIntegrationTest {

    @Composable
    private fun Host(dependencies: SearchDependenciesV2) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(
                    ThreadV2Source("nmb", "A岛", ThreadSourceV2.Nmbxd),
                ),
                feedDependencies = EmptyFeedDependencies,
                threadDependencies = FailingThreadDependencies,
                libraryDependencies = EmptyLibraryDependencies,
                inboxDependencies = EmptyInboxDependencies,
                searchDependencies = dependencies,
            )
        }
    }

    @Test
    fun submittingTheShellOverlayPushesTheSearchRouteAndRendersResults() = runComposeUiTest {
        val dependencies = FakeShellSearchDependencies()
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Slash) }
        waitForIdle()
        onNodeWithTag("workbench-search-overlay").assertExists()

        onNode(hasSetTextAction()).performTextInput("kotlin")
        onNode(hasSetTextAction()).performImeAction()
        waitForIdle()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("搜索结果标题").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("kotlin", dependencies.lastQuery)
        onNodeWithTag("workbench-search-overlay").assertDoesNotExist()
        onNodeWithTag("v2-search-page").assertExists()

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()
        onNodeWithTag("v2-search-page").assertDoesNotExist()
        onNodeWithText("继续阅读").assertExists()
    }

    @Test
    fun clickingASearchResultPushesTheThreadRoute() = runComposeUiTest {
        val dependencies = FakeShellSearchDependencies()
        setContent { Host(dependencies) }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Slash) }
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("kotlin")
        onNode(hasSetTextAction()).performImeAction()
        waitForIdle()
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("搜索结果标题").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText("搜索结果标题").performClick()
        waitForIdle()

        onNodeWithTag("v2-thread-page").assertExists()
    }

    @Test
    fun searchRouteCarriesTheQueryArgument() {
        val route = WorkbenchRoutes.search("  kotlin  ")

        assertEquals(WorkbenchRoutes.Search, route.name)
        assertEquals("kotlin", route.arguments["q"])
        assertEquals(emptyMap(), WorkbenchRoutes.search("   ").arguments)
    }
}

private class FakeShellSearchDependencies : SearchDependenciesV2 {
    var lastQuery: String? = null

    override suspend fun sources(): List<SearchSourceV2> = searchFixtureSources

    override suspend fun search(
        sourceId: String?,
        query: String,
        page: Int,
    ): Result<SearchPageV2Data> {
        lastQuery = query
        return Result.success(
            SearchPageV2Data(
                topics = listOf(
                    searchTopic("1", title = "搜索结果标题", excerpt = "真实连接器返回的摘要"),
                ),
                page = page,
            ),
        )
    }

    override suspend fun recent(sourceId: String?): Result<List<String>> =
        Result.success(listOf("compose"))

    override suspend fun suggest(
        sourceId: String?,
        query: String,
    ): Result<List<SearchSuggestionV2>> = Result.success(emptyList())
}

private object EmptyFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<ai.saniou.thread.v2.feed.FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private object FailingThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this wiring test"))
}

private object EmptyLibraryDependencies : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(LibraryPageDataV2(items = emptyList(), nextOffset = null))

    override suspend fun remove(bookmarkId: String): Result<Unit> = Result.success(Unit)
}

private object EmptyInboxDependencies : InboxDependenciesV2 {
    override fun observe(limit: Int): Flow<List<InboxItemV2>> = flowOf(emptyList())

    override suspend fun markRead(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(): Result<Unit> = Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(
        event: ai.saniou.thread.domain.model.inbox.InboxEvent,
    ): Result<Unit> = Result.success(Unit)
}
