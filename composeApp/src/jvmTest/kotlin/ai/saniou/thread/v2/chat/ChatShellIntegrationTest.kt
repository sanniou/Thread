package ai.saniou.thread.v2.chat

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
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ChatShellIntegrationTest {

    private val chatCapabilities = SourceCapabilities(
        supportsChat = true,
        supportsPrivateMessages = true,
    )
    private val sources = listOf(
        ThreadV2Source(
            id = "discourse",
            name = "Discourse",
            accent = ThreadSourceV2.Discourse,
            capabilities = chatCapabilities,
        ),
        ThreadV2Source(
            id = "tieba",
            name = "贴吧",
            accent = ThreadSourceV2.Tieba,
        ),
    )

    @Composable
    private fun Host(
        initialNavState: WorkbenchNavState,
        listDependencies: ChatListDependenciesV2 = FakeChatListDependencies(),
        conversationDependencies: ChatConversationDependenciesV2 =
            FakeChatConversationDependencies(),
        width: Int = 1280,
        height: Int = 800,
    ) {
        val ports = remember(listDependencies, conversationDependencies) {
            { sourceId: String ->
                if (sourceId == "discourse") {
                    ChatPortsV2(listDependencies, conversationDependencies)
                } else {
                    ChatPortsV2()
                }
            }
        }
        V2TestTheme(width = width.dp, height = height.dp) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = sources,
                feedDependencies = EmptyFeedDependencies,
                threadDependencies = FailingThreadDependencies,
                libraryDependencies = EmptyLibraryDependencies,
                inboxDependencies = EmptyInboxDependencies,
                chatPortsFor = ports,
                initialNavState = initialNavState,
            )
        }
    }

    @Test
    fun chatDestinationIsVisibleWhenTheSelectedSourceSupportsChat() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Home,
                        sourceId = "discourse",
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag("rail-item-chat").assertExists()
        }

    @Test
    fun chatDestinationIsHiddenWithoutTheCapability() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Home,
                        sourceId = "tieba",
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag("rail-item-chat").assertDoesNotExist()
        }

    @Test
    fun phoneBottomBarShowsChatWithTheCapability() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Home,
                        sourceId = "discourse",
                    ),
                    width = 390,
                    height = 844,
                )
            }
            waitForIdle()
            onNodeWithTag("bottom-item-chat").assertExists()
        }

    @Test
    fun phoneBottomBarHidesChatWithoutTheCapability() =
        runDesktopComposeUiTest(width = 390, height = 844) {
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Home,
                        sourceId = "tieba",
                    ),
                    width = 390,
                    height = 844,
                )
            }
            waitForIdle()
            onNodeWithTag("bottom-item-chat").assertDoesNotExist()
        }

    @Test
    fun selectingAChannelPushesTheConversationAndBackReturnsToList() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val list = FakeChatListDependencies()
            val conversation = FakeChatConversationDependencies()
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Chat,
                        sourceId = "discourse",
                    ),
                    listDependencies = list,
                    conversationDependencies = conversation,
                )
            }
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("综合频道").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).assertExists()

            onNodeWithText("综合频道").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("早上好").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).assertExists()
            // The shell rail stays visible while the reading pane shows the chat.
            onNodeWithTag("rail-item-chat").assertExists()
            assertEquals(listOf("general"), conversation.channelCalls)
            assertEquals(1, conversation.windowCalls.size)

            onNodeWithContentDescription("返回").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag(CHAT_CONVERSATION_PAGE_TAG).fetchSemanticsNodes().isEmpty()
            }
            onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).assertExists()
        }

    @Test
    fun openingChatOnACapabilityLessSourceRedirectsHome() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Chat,
                        sourceId = "tieba",
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag("workbench-home").assertExists()
            onNodeWithTag("rail-item-chat").assertDoesNotExist()
            onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).assertDoesNotExist()
        }

    @Test
    fun privateMessageRowOpensTheThreadRoute() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val list = FakeChatListDependencies()
            setContent {
                Host(
                    initialNavState = WorkbenchNavState(
                        destination = WorkbenchDestination.Chat,
                        sourceId = "discourse",
                    ),
                    listDependencies = list,
                )
            }
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("站内信").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("站内信").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("关于置顶消息").fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithText("关于置顶消息").performClick()
            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithTag("v2-thread-page").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("v2-thread-page").assertExists()
            assertTrue(list.pmCalls.isNotEmpty())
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
