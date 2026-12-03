package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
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
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.search.SearchPageV2Data
import ai.saniou.thread.v2.search.SearchSuggestionV2
import ai.saniou.thread.v2.search.searchFixtureSources
import ai.saniou.thread.v2.search.searchUser
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ProfileShellIntegrationTest {

    @Composable
    private fun Host(
        searchDependencies: SearchDependenciesV2 = EmptySearchDependencies,
        profileDependencies: ProfileDependenciesV2,
        initialNavState: WorkbenchNavState = WorkbenchNavState(),
        threadDependencies: ThreadDependenciesV2 = FailingThreadDependencies,
    ) {
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(
                    ThreadV2Source("discourse", "Discourse", ThreadSourceV2.Discourse),
                ),
                feedDependencies = EmptyFeedDependencies,
                threadDependencies = threadDependencies,
                libraryDependencies = EmptyLibraryDependencies,
                inboxDependencies = EmptyInboxDependencies,
                searchDependencies = searchDependencies,
                profileDependencies = profileDependencies,
                initialNavState = initialNavState,
            )
        }
    }

    @Test
    fun searchUserOpensTheProfileAndBackReturnsToSearch() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val search = FakeUserSearchDependencies()
        setContent {
            Host(
                searchDependencies = search,
                profileDependencies = FakeProfileDependencies(),
            )
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Slash) }
        waitForIdle()
        onNode(hasSetTextAction()).performTextInput("alice")
        onNode(hasSetTextAction()).performImeAction()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithContentDescription("用户：Alice").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("用户：Alice").performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("v2-profile-page").assertExists()
        onNodeWithTag("workbench-shell").assertExists()

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()

        onNodeWithTag("v2-profile-page").assertDoesNotExist()
        onNodeWithTag("v2-search-page").assertExists()
    }

    @Test
    fun threadPostAuthorOpensTheProfileRoute() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val initial = WorkbenchNavState(
            destination = WorkbenchDestination.Feed,
            stacks = WorkbenchNavState.defaultStacks() + (
                WorkbenchDestination.Feed to listOf(
                    WorkbenchRoutes.root(WorkbenchDestination.Feed),
                    WorkbenchRoutes.thread("discourse", "t1"),
                )
                ),
            sourceId = "discourse",
        )
        setContent {
            Host(
                profileDependencies = FakeProfileDependencies(),
                initialNavState = initial,
                threadDependencies = FakeThreadDependencies(),
            )
        }

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithContentDescription("打开 Alice 的用户主页").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithContentDescription("打开 Alice 的用户主页").performClick()

        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("社区数据").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("v2-profile-page").assertExists()

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()
        onNodeWithTag("v2-profile-page").assertDoesNotExist()
        onNodeWithTag("v2-thread-page").assertExists()
    }
}

private class FakeUserSearchDependencies : SearchDependenciesV2 {
    override suspend fun sources() = searchFixtureSources

    override suspend fun search(
        sourceId: String?,
        query: String,
        page: Int,
    ): Result<SearchPageV2Data> = Result.success(
        SearchPageV2Data(
            users = listOf(
                searchUser(
                    id = "alice",
                    sourceId = "discourse",
                    sourceName = "Discourse",
                    name = "Alice",
                ),
            ),
            page = page,
        ),
    )

    override suspend fun recent(sourceId: String?): Result<List<String>> = Result.success(emptyList())

    override suspend fun suggest(
        sourceId: String?,
        query: String,
    ): Result<List<SearchSuggestionV2>> = Result.success(emptyList())
}

private object EmptySearchDependencies : SearchDependenciesV2

private object EmptyFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<ai.saniou.thread.v2.feed.FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private object FailingThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this test"))
}

private class FakeThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.success(
            ThreadPageDataV2(
                header = ThreadHeaderV2(
                    topicId = "t1",
                    sourceId = "discourse",
                    sourceName = "Discourse",
                    accent = ThreadSourceV2.Discourse,
                    channelName = "开发",
                    title = "Compose 多平台状态管理笔记",
                    authorName = "Alice",
                    replyCount = 1,
                ),
                capabilities = SourceCapabilities.Default,
                posts = listOf(
                    ThreadPostV2(
                        id = "op-t1",
                        topicId = "t1",
                        kind = PostKindV2.Original,
                        floor = 1L,
                        authorId = "alice",
                        authorName = "Alice",
                        timeLabel = "2 小时前",
                        body = "正文",
                    ),
                ),
            ),
        )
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
