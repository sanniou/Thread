package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.app.ThreadV2Source
import ai.saniou.thread.v2.channels.FakeChannelDependencies
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.testHomeState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * End-to-end shell integration for Compose:
 * - the Compose route renders the real page inside the shell reading pane;
 * - a successful submit with a topic id pushes the thread route and pops Compose;
 * - a successful submit without a topic id lands on Channels;
 * - a dirty back request is intercepted by the page's discard confirm.
 */
@OptIn(ExperimentalTestApi::class)
class ComposeShellIntegrationTest {

    @Composable
    private fun Host(
        width: Dp,
        height: Dp,
        composeDependencies: ComposeDependenciesV2,
        initialNavState: WorkbenchNavState = composeNavState(),
    ) {
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = listOf(
                    ThreadV2Source(
                        id = "tieba",
                        name = "贴吧",
                        accent = ThreadSourceV2.Tieba,
                        capabilities = SourceCapabilities(
                            supportsTopicCreation = true,
                            supportsReplies = true,
                        ),
                    ),
                ),
                feedDependencies = EmptyComposeFeedDependencies,
                threadDependencies = FailingComposeThreadDependencies,
                channelDependencies = FakeChannelDependencies(),
                composeDependencies = composeDependencies,
                libraryDependencies = EmptyComposeLibraryDependencies,
                inboxDependencies = EmptyComposeInboxDependencies,
                initialNavState = initialNavState,
            )
        }
    }

    @Test
    fun theComposeRouteRendersTheRealPageInTheReadingPane() = runComposeUiTest {
        setContent { Host(width = 1280.dp, height = 800.dp, composeDependencies = FakeComposeDependencies()) }
        waitForIdle()

        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("v2-compose-page").assertExists()
        // The shell's 56dp header owns the page title; the page starts with form sections.
        onNodeWithText("来源").assertExists()
        onNodeWithText("正文").assertExists()
        onNodeWithText("发布").assertExists()
        // The shell does not show the pending placeholder any more.
        onNodeWithText("该路由仍在迁移到 Thread 2.0，暂未接入真实数据；当前只保留导航与返回。")
            .assertDoesNotExist()
    }

    @Test
    fun aSuccessfulSubmitWithATopicIdPushesTheThreadRouteAndPopsCompose() = runComposeUiTest {
        val dependencies = FakeComposeDependencies()
        setContent { Host(width = 1280.dp, height = 800.dp, composeDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(composeChannelTagV2("2")).performClick()
        onNodeWithTag("v2-compose-body-field").performTextInput("新主题的正文")
        waitForIdle()
        onNodeWithText("发布").performClick()
        waitUntil(timeoutMillis = 5_000) { dependencies.submitCalls.isNotEmpty() }
        waitForIdle()

        assertEquals("tieba", dependencies.submitCalls.single().sourceId)
        assertEquals("2", dependencies.submitCalls.single().channelId)
        assertEquals("新主题的正文", dependencies.submitCalls.single().body)
        onNodeWithTag("v2-compose-page").assertDoesNotExist()
        onNodeWithTag("v2-thread-page").assertExists()
    }

    @Test
    fun aSuccessfulSubmitWithoutATopicIdLandsOnChannels() = runComposeUiTest {
        val dependencies = FakeComposeDependencies(
            submitResult = Result.success(ComposeResultV2(topicId = null, sourceId = "tieba")),
        )
        setContent { Host(width = 1280.dp, height = 800.dp, composeDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(composeChannelTagV2("2")).performClick()
        onNodeWithTag("v2-compose-body-field").performTextInput("没有返回主题 id 的发布")
        waitForIdle()
        onNodeWithText("发布").performClick()
        waitUntil(timeoutMillis = 5_000) { dependencies.submitCalls.isNotEmpty() }
        waitForIdle()

        onNodeWithTag("v2-compose-page").assertDoesNotExist()
        onNodeWithTag("v2-channels-page").assertExists()
    }

    @Test
    fun aFailedSubmitKeepsTheTextOnScreen() = runComposeUiTest {
        val dependencies = FakeComposeDependencies(
            submitResult = Result.failure(IllegalStateException("服务器拒绝了这次发布")),
        )
        setContent { Host(width = 1280.dp, height = 800.dp, composeDependencies = dependencies) }
        waitForIdle()

        onNodeWithTag(composeChannelTagV2("2")).performClick()
        onNodeWithTag("v2-compose-body-field").performTextInput("失败的正文")
        waitForIdle()
        onNodeWithText("发布").performClick()
        waitUntil(timeoutMillis = 5_000) { dependencies.submitCalls.isNotEmpty() }
        waitForIdle()

        onNodeWithTag("v2-compose-page").assertExists()
        onNodeWithText("服务器拒绝了这次发布").assertExists()
        onNodeWithText("发布").assertExists()
    }

    @Test
    fun aDirtyBackRequestIsInterceptedByTheDiscardConfirm() = runComposeUiTest {
        setContent {
            Host(
                width = 390.dp,
                height = 844.dp,
                composeDependencies = FakeComposeDependencies(),
            )
        }
        waitForIdle()

        onNodeWithTag("v2-compose-body-field").performTextInput("还没发出去的草稿")
        waitForIdle()

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()

        // The shell back did not pop the route; the page asked first.
        onNodeWithTag("v2-compose-page").assertExists()
        onNodeWithText("放弃未发布的内容？").assertExists()

        onNodeWithText("继续编辑").performClick()
        waitForIdle()

        onNodeWithText("放弃未发布的内容？").assertDoesNotExist()
        onNodeWithTag("v2-compose-page").assertExists()
    }

    @Test
    fun aCleanBackLeavesWithoutAConfirm() = runComposeUiTest {
        setContent {
            Host(
                width = 390.dp,
                height = 844.dp,
                composeDependencies = FakeComposeDependencies(),
            )
        }
        waitForIdle()

        onNodeWithContentDescription("返回").performClick()
        waitForIdle()

        onNodeWithTag("v2-compose-page").assertDoesNotExist()
        onNodeWithTag("workbench-list-pane").assertExists()
    }
}

private fun composeNavState(): WorkbenchNavState = WorkbenchNavState(
    destination = WorkbenchDestination.Channels,
    stacks = WorkbenchNavState.defaultStacks() + (
        WorkbenchDestination.Channels to listOf(
            WorkbenchRoutes.root(WorkbenchDestination.Channels),
            WorkbenchRoutes.compose(),
        )
        ),
    sourceId = "tieba",
)

private object EmptyComposeFeedDependencies : FeedDependenciesV2 {
    override suspend fun sources(): List<FeedSourceV2> = emptyList()

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        Result.success(FeedPageDataV2(items = emptyList()))
}

private object FailingComposeThreadDependencies : ThreadDependenciesV2 {
    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
        Result.failure(UnsupportedOperationException("thread read is not part of this wiring test"))
}

private object EmptyComposeLibraryDependencies : LibraryDependenciesV2 {
    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> =
        Result.success(LibraryPageDataV2(items = emptyList(), nextOffset = null))

    override suspend fun remove(bookmarkId: String): Result<Unit> = Result.success(Unit)
}

private object EmptyComposeInboxDependencies : InboxDependenciesV2 {
    override fun observe(limit: Int): Flow<List<InboxItemV2>> = flowOf(emptyList())

    override suspend fun markRead(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun markAllRead(): Result<Unit> = Result.success(Unit)

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)
}
