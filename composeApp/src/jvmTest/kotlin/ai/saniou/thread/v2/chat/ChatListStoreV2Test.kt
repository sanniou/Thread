package ai.saniou.thread.v2.chat

import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatListStoreV2Test {

    @Test
    fun startLoadsChannelsOnceAndReportsFailures() = runTest {
        val dependencies = FakeChatListDependencies()
        val store = ChatListStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = ChatListStateV2(sourceId = "discourse"),
        )

        store.start()
        store.start()
        advanceUntilIdle()

        assertEquals(1, dependencies.loadChannelsCalls.size)
        assertEquals(1, store.state.value.channels.size)

        // A failed refresh with rows already on screen keeps the rows and reports
        // through the banner instead of blanking the list.
        dependencies.channels = Result.failure(IllegalStateException("401"))
        store.dispatch(ChatListEventV2.Retry)
        advanceUntilIdle()
        assertEquals(ChatListPhaseV2.Ready, store.state.value.phase)
        assertTrue(store.state.value.bannerMessage!!.contains("401"))
        assertEquals(1, store.state.value.channels.size)

        // A first read that fails has no rows to keep, so it becomes an error state.
        val emptyStore = ChatListStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = ChatListStateV2(sourceId = "discourse"),
        )
        emptyStore.start()
        advanceUntilIdle()
        assertEquals(ChatListPhaseV2.Error, emptyStore.state.value.phase)
        assertEquals("401", emptyStore.state.value.errorMessage)
        emptyStore.stop()
        store.stop()
    }

    @Test
    fun joinFailureSurfacesAndClearsTheJoiningFlag() = runTest {
        val dependencies = FakeChatListDependencies(
            browse = Result.success(listOf(testChatChannel(id = "akari", title = "Akari 频道"))),
            joinResult = Result.failure(IllegalStateException("403")),
        )
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatListEventV2.ToggleBrowse)
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.JoinChannel("akari"))
        advanceUntilIdle()

        assertEquals(listOf("akari"), dependencies.joined)
        assertTrue(store.state.value.joiningIds.isEmpty())
        assertTrue(store.state.value.bannerIsError)
        assertTrue(store.state.value.bannerMessage!!.contains("403"))
        store.stop()
    }

    @Test
    fun switchingFoldersLoadsOnlyTheSelectedMailbox() = runTest {
        val dependencies = FakeChatListDependencies()
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.SelectPmFolder(ChatPmFolderV2.Sent))
        advanceUntilIdle()

        assertEquals(
            listOf(ChatPmFolderV2.Inbox, ChatPmFolderV2.Sent),
            dependencies.pmCalls.map { it.first },
        )
        assertEquals(ChatPmFolderV2.Sent, store.state.value.pmFolder)
        assertEquals(1, store.state.value.pmItems.size)
        store.stop()
    }

    @Test
    fun aStaleMailboxAnchorRestartsOnceFromStart() = runTest {
        val dependencies = FakeChatListDependencies(
            privateMessages = Result.success(
                ChatPrivateMessagePageV2(
                    items = listOf(testPrivateMessage()),
                    nextToken = PageToken("pm-page-1"),
                ),
            ),
        )
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))
        advanceUntilIdle()

        dependencies.privateMessages = Result.failure(StalePageToken("过期令牌"))
        store.dispatch(ChatListEventV2.LoadMorePrivateMessages)
        advanceUntilIdle()

        // The append failure is reported as stale, so the store restarts with a
        // non-append Start request; a second stale answer is a normal failure and
        // cannot loop.
        assertEquals(
            listOf(
                ChatPmFolderV2.Inbox to PageAnchor.Start,
                ChatPmFolderV2.Inbox to PageAnchor.After(PageToken("pm-page-1")),
                ChatPmFolderV2.Inbox to PageAnchor.Start,
            ),
            dependencies.pmCalls,
        )
        assertNull(store.state.value.pmNextToken)
        store.stop()
    }

    @Test
    fun composedPrivateMessageReopensTheInbox() = runTest {
        val dependencies = FakeChatListDependencies(composeResult = Result.success("pm-42"))
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatListEventV2.ShowCompose)
        store.dispatch(ChatListEventV2.ComposeRecipientsChanged("alice"))
        store.dispatch(ChatListEventV2.ComposeTitleChanged("提醒"))
        store.dispatch(ChatListEventV2.ComposeBodyChanged("请看置顶"))
        store.dispatch(ChatListEventV2.SubmitCompose)
        advanceUntilIdle()

        assertEquals(
            listOf(Triple(listOf("alice"), "提醒", "请看置顶")),
            dependencies.composed,
        )
        assertNull(store.state.value.pmCompose)
        assertEquals(ChatListTabV2.PrivateMessages, store.state.value.tab)
        assertTrue(dependencies.pmCalls.isNotEmpty())
        assertEquals("私信已发送", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun archiveFailureKeepsTheRowAndReportsTheError() = runTest {
        val dependencies = FakeChatListDependencies(
            archiveResult = Result.failure(IllegalStateException("归档不可用")),
        )
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))
        advanceUntilIdle()

        store.dispatch(ChatListEventV2.RequestArchive("pm-1"))
        store.dispatch(ChatListEventV2.ConfirmArchive)
        advanceUntilIdle()

        assertEquals(listOf("pm-1" to true), dependencies.archived)
        assertEquals(1, store.state.value.pmItems.size)
        assertFalse(store.state.value.archiving)
        assertTrue(store.state.value.bannerMessage!!.contains("归档不可用"))
        store.stop()
    }

    @Test
    fun creatingAConversationCallsTheEndpointThenOpensTheRefreshedRow() = runTest {
        val dependencies = FakeChatListDependencies()
        dependencies.createChannelResult = Result.success("901")
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.ComposeIdentityLoaded("alice"))
        store.dispatch(ChatListEventV2.ShowNewChat)
        store.dispatch(ChatListEventV2.NewChatRecipientsChanged("akari, bob"))
        store.dispatch(ChatListEventV2.NewChatNameChanged("周末计划"))
        store.dispatch(ChatListEventV2.SubmitNewChat)
        advanceUntilIdle()

        assertEquals(
            listOf<Pair<List<String>, String?>>(listOf("akari", "bob") to "周末计划"),
            dependencies.createChannelCalls,
        )
        assertNull(store.state.value.newChat)
        // The id was not in the refreshed list, so the pending open is kept rather than
        // opening a channel object that the server never returned.
        assertEquals("901", store.state.value.pendingOpenChannelId)
        store.stop()
    }

    @Test
    fun aCreateFailureKeepsTheSheetOpenWithTheServerText() = runTest {
        val dependencies = FakeChatListDependencies()
        dependencies.createChannelResult = Result.failure(
            IllegalStateException("抱歉，您不能向该用户发送私信"),
        )
        val store = ChatListStoreV2(dependencies, this, ChatListStateV2(sourceId = "discourse"))
        store.start()
        advanceUntilIdle()
        store.dispatch(ChatListEventV2.ShowNewChat)
        store.dispatch(ChatListEventV2.NewChatRecipientsChanged("akari"))
        store.dispatch(ChatListEventV2.SubmitNewChat)
        advanceUntilIdle()

        assertFalse(store.state.value.creatingChat)
        assertEquals(
            "抱歉，您不能向该用户发送私信",
            store.state.value.newChat?.error,
        )
        assertNull(store.state.value.pendingOpenChannelId)
        store.stop()
    }
}
