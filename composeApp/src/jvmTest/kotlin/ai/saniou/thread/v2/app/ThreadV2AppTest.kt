package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.preview.ThreadPreviewHostV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.reduceWorkbenchNav
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadV2AppTest {

    private val sources = listOf(
        ThreadV2Source(
            id = "tieba",
            name = "贴吧",
            accent = ThreadSourceV2.Tieba,
            unread = 3,
        ),
        ThreadV2Source(
            id = "nmb",
            name = "A岛",
            accent = ThreadSourceV2.Nmbxd,
            unread = 0,
        ),
    )

    @Test
    fun desktopRendersTheRealShellAndHome() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            ThreadPreviewHostV2(width = 1280.dp, height = 800.dp) {
                ThreadV2ShellHost(
                    homeState = testHomeState(),
                    sources = sources,
                    feedDependencies = FakeFeedDependencies(),
                    threadDependencies = FakeThreadDependencies(),
                    libraryDependencies = FakeLibraryDependencies(),
                    inboxDependencies = FakeInboxDependencies(),
                )
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").assertExists()
        onNodeWithTag("workbench-home").assertExists()
        onNodeWithTag("workbench-rail").assertExists()
        onNodeWithTag("workbench-bottom-bar").assertDoesNotExist()
        onNodeWithText("继续阅读").assertExists()
    }

    @Test
    fun phoneRendersTheBottomBarAndHome() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent {
            ThreadPreviewHostV2(width = 390.dp, height = 844.dp) {
                ThreadV2ShellHost(
                    homeState = testHomeState(),
                    sources = sources,
                    feedDependencies = FakeFeedDependencies(),
                    threadDependencies = FakeThreadDependencies(),
                    libraryDependencies = FakeLibraryDependencies(),
                    inboxDependencies = FakeInboxDependencies(),
                )
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").assertExists()
        onNodeWithTag("workbench-home").assertExists()
        onNodeWithTag("workbench-bottom-bar").assertExists()
        onNodeWithTag("workbench-rail").assertDoesNotExist()
    }

    @Test
    fun openingAThreadPushesTheRouteAndBackPopsIt() {
        var nav = WorkbenchNavState()

        nav = reduceWorkbenchNav(
            nav,
            WorkbenchAction.OpenRoute(WorkbenchRoutes.thread("tieba", "1024")),
        )
        assertEquals(WorkbenchRoutes.Thread, nav.topRoute.name)
        assertTrue(nav.canGoBack)

        nav = reduceWorkbenchNav(nav, WorkbenchAction.Back)
        assertEquals(WorkbenchRoutes.Home, nav.topRoute.name)
        assertFalse(nav.canGoBack)
    }
}

private class FakeFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private class FakeThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this smoke test"))
}

private class FakeLibraryDependencies : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(LibraryPageDataV2(items = emptyList(), nextOffset = null))

    override suspend fun remove(bookmarkId: String): Result<Unit> = Result.success(Unit)
}

private class FakeInboxDependencies : InboxDependenciesV2 {
    override fun observe(limit: Int): Flow<List<InboxItemV2>> = flowOf(emptyList())
    override suspend fun markRead(id: String): Result<Unit> = Result.success(Unit)
    override suspend fun markAllRead(): Result<Unit> = Result.success(Unit)
    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)
    override suspend fun restore(event: ai.saniou.thread.domain.model.inbox.InboxEvent): Result<Unit> =
        Result.success(Unit)
}
