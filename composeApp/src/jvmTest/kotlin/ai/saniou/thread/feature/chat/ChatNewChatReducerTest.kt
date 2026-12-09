package ai.saniou.thread.feature.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * New-conversation sheet: recipient validation and the group-DM create call. Split from
 * [ChatListReducerTest] so each file stays readable.
 */
class ChatNewChatReducerTest {

    private fun reduce(
        state: ChatListState,
        event: ChatListEvent,
    ): ChatListReduction = ChatListReducer.reduce(state, event)

    private fun loadedState(): ChatListState = reduce(
        ChatListState(sourceId = "discourse"),
        ChatListEvent.ChannelsLoaded(
            listOf(
                testChatChannel(id = "general", title = "综合"),
                testChatChannel(id = "dm-akari", title = "akari", direct = true),
            ),
        ),
    ).state

    @Test
    fun newChatValidatesRecipientsBeforeAnyRequest() {
        val open = reduce(loadedState(), ChatListEvent.ShowNewChat)
        assertEquals(ChatNewChatDialog(), open.state.newChat)

        val duplicate = reduce(
            open.state,
            ChatListEvent.NewChatRecipientsChanged("akari, @Akari"),
        )
        val duplicateSubmit = reduce(duplicate.state, ChatListEvent.SubmitNewChat)
        assertTrue(duplicateSubmit.effects.isEmpty())
        assertEquals(
            "收件人重复：akari",
            duplicateSubmit.state.newChat?.error,
        )
        assertFalse(duplicateSubmit.state.creatingChat)
    }

    @Test
    fun newChatRejectsTheSignedInUserAsARecipient() {
        val state = reduce(
            loadedState().copy(selfUsername = "alice"),
            ChatListEvent.ShowNewChat,
        ).state
        val typed = reduce(state, ChatListEvent.NewChatRecipientsChanged("alice")).state
        val submit = reduce(typed, ChatListEvent.SubmitNewChat)

        assertTrue(submit.effects.isEmpty())
        assertEquals("不能把自己加进新会话：@alice", submit.state.newChat?.error)
    }

    @Test
    fun newChatSendsTheParsedListAndTheOptionalGroupName() {
        val state = reduce(
            loadedState().copy(selfUsername = "alice"),
            ChatListEvent.ShowNewChat,
        ).state
        val named = reduce(
            reduce(state, ChatListEvent.NewChatRecipientsChanged("akari, bob，akari2")).state.let {
                reduce(it, ChatListEvent.NewChatNameChanged("  周末计划  ")).state
            },
            ChatListEvent.SubmitNewChat,
        )
        val typed = named

        assertTrue(typed.state.creatingChat)
        assertEquals(
            listOf(
                ChatListEffect.CreateDirectMessageChannel(
                    usernames = listOf("akari", "bob", "akari2"),
                    name = "周末计划",
                ),
            ),
            typed.effects,
        )
    }

    @Test
    fun aSingleRecipientOmitsTheGroupName() {
        val state = reduce(loadedState(), ChatListEvent.ShowNewChat).state
        val typed = reduce(
            reduce(state, ChatListEvent.NewChatRecipientsChanged("akari")).state,
            ChatListEvent.SubmitNewChat,
        )

        assertEquals(
            listOf(
                ChatListEffect.CreateDirectMessageChannel(
                    usernames = listOf("akari"),
                    name = null,
                ),
            ),
            typed.effects,
        )
        assertFalse(typed.state.newChat?.isGroup ?: true)
    }

    @Test
    fun aCreatedConversationIsOpenedFromTheRefreshedListNotFromTheForm() {
        val created = reduce(
            loadedState(),
            ChatListEvent.NewChatCreated("901"),
        )

        assertNull(created.state.newChat)
        assertEquals("901", created.state.pendingOpenChannelId)
        assertEquals(ChatListTab.DirectMessages, created.state.tab)
        // The channel row comes from the server read, so opening waits for it.
        assertEquals(listOf(ChatListEffect.LoadChannels), created.effects)

        val refreshed = reduce(
            created.state,
            ChatListEvent.ChannelsLoaded(
                created.state.channels + testChatChannel(id = "901", title = "周末计划", direct = true),
            ),
        )
        assertNull(refreshed.state.pendingOpenChannelId)
        assertEquals(
            listOf(ChatListEffect.OpenChannel(refreshed.state.channels.last())),
            refreshed.effects,
        )
    }

    @Test
    fun aCreateFailureStaysInTheSheetWithTheServerText() {
        val state = reduce(loadedState(), ChatListEvent.ShowNewChat).state
        val failed = reduce(
            state,
            ChatListEvent.NewChatFailed("抱歉，您不能向该用户发送私信"),
        )

        assertFalse(failed.state.creatingChat)
        assertEquals(
            "抱歉，您不能向该用户发送私信",
            failed.state.newChat?.error,
        )
        assertNull(failed.state.pendingOpenChannelId)
    }
}
