package ai.saniou.thread.v2.channels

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
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChannelsHostWiringTest {

    @Composable
    private fun Host(width: Dp = 1280.dp, height: Dp = 800.dp) {
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(ThreadV2Source("nmb", "A岛", ThreadSourceV2.Nmbxd)),
                feedDependencies = EmptyFeedDependencies,
                threadDependencies = FailingThreadDependencies,
                channelDependencies = channelDependencies,
                libraryDependencies = EmptyLibraryDependencies,
                inboxDependencies = EmptyInboxDependencies,
                initialNavState = WorkbenchNavState(
                    destination = WorkbenchDestination.Channels,
                    sourceId = "nmb",
                ),
            )
        }
    }

    private val channelDependencies = FakeChannelDependencies()

    @Test
    fun channelsDestinationRendersTheBrowserAndOpensAThreadRoute() = runComposeUiTest {
        setContent { Host() }
        waitForIdle()

        // The shell list header is the page title; Channels starts below it with the
        // filter/refresh toolbar and never renders a second "板块" title.
        onNodeWithText("板块").assertExists()
        onNodeWithText("综合版").assertExists()

        onNodeWithText("技术版").performClick()
        waitForIdle()
        onNodeWithText("Compose 布局怎么选").assertExists()

        onNodeWithText("Compose 布局怎么选").performClick()
        waitForIdle()

        // The topic click pushed WorkbenchRoutes.thread onto the Channels stack. The
        // thread page owns its reading header, so the shell header is intentionally
        // absent; assert the real page root instead of the shell placeholder text.
        onNodeWithTag("v2-thread-page").assertExists()
        assertTrue(channelDependencies.topicRequests.any { it.second == "2" })
    }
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
