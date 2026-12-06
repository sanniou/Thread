package ai.saniou.thread.v2.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * New-conversation sheet: recipient validation and the group-DM create call. Split from
 * [ChatListReducerV2Test] so each file stays readable.
 */
class ChatNewChatReducerV2Test {

    private fun reduce(
        state: ChatListStateV2,
        event: ChatListEventV2,
    ): ChatListReductionV2 = ChatListReducerV2.reduce(state, event)

    private fun loadedState(): ChatListStateV2 = reduce(
        ChatListStateV2(sourceId = "discourse"),
        ChatListEventV2.ChannelsLoaded(
            listOf(
                testChatChannel(id = "general", title = "综合"),
                testChatChannel(id = "dm-akari", title = "akari", direct = true),
            ),
        ),
    ).state

    @Test
    fun newChatValidatesRecipientsBeforeAnyRequest() {
        val open = reduce(loadedState(), ChatListEventV2.ShowNewChat)
        assertEquals(ChatNewChatDialogV2(), open.state.newChat)

        val duplicate = reduce(
            open.state,
            ChatListEventV2.NewChatRecipientsChanged("akari, @Akari"),
        )
        val duplicateSubmit = reduce(duplicate.state, ChatListEventV2.SubmitNewChat)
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
            ChatListEventV2.ShowNewChat,
        ).state
        val typed = reduce(state, ChatListEventV2.NewChatRecipientsChanged("alice")).state
        val submit = reduce(typed, ChatListEventV2.SubmitNewChat)

        assertTrue(submit.effects.isEmpty())
        assertEquals("不能把自己加进新会话：@alice", submit.state.newChat?.error)
    }

    @Test
    fun newChatSendsTheParsedListAndTheOptionalGroupName() {
        val state = reduce(
            loadedState().copy(selfUsername = "alice"),
            ChatListEventV2.ShowNewChat,
        ).state
        val named = reduce(
            reduce(state, ChatListEventV2.NewChatRecipientsChanged("akari, bob，akari2")).state.let {
                reduce(it, ChatListEventV2.NewChatNameChanged("  周末计划  ")).state
            },
            ChatListEventV2.SubmitNewChat,
        )
        val typed = named

        assertTrue(typed.state.creatingChat)
        assertEquals(
            listOf(
                ChatListEffectV2.CreateDirectMessageChannel(
                    usernames = listOf("akari", "bob", "akari2"),
                    name = "周末计划",
                ),
            ),
            typed.effects,
        )
    }

    @Test
    fun aSingleRecipientOmitsTheGroupName() {
        val state = reduce(loadedState(), ChatListEventV2.ShowNewChat).state
        val typed = reduce(
            reduce(state, ChatListEventV2.NewChatRecipientsChanged("akari")).state,
            ChatListEventV2.SubmitNewChat,
        )

        assertEquals(
            listOf(
                ChatListEffectV2.CreateDirectMessageChannel(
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
            ChatListEventV2.NewChatCreated("901"),
        )

        assertNull(created.state.newChat)
        assertEquals("901", created.state.pendingOpenChannelId)
        assertEquals(ChatListTabV2.DirectMessages, created.state.tab)
        // The channel row comes from the server read, so opening waits for it.
        assertEquals(listOf(ChatListEffectV2.LoadChannels), created.effects)

        val refreshed = reduce(
            created.state,
            ChatListEventV2.ChannelsLoaded(
                created.state.channels + testChatChannel(id = "901", title = "周末计划", direct = true),
            ),
        )
        assertNull(refreshed.state.pendingOpenChannelId)
        assertEquals(
            listOf(ChatListEffectV2.OpenChannel(refreshed.state.channels.last())),
            refreshed.effects,
        )
    }

    @Test
    fun aCreateFailureStaysInTheSheetWithTheServerText() {
        val state = reduce(loadedState(), ChatListEventV2.ShowNewChat).state
        val failed = reduce(
            state,
            ChatListEventV2.NewChatFailed("抱歉，您不能向该用户发送私信"),
        )

        assertFalse(failed.state.creatingChat)
        assertEquals(
            "抱歉，您不能向该用户发送私信",
            failed.state.newChat?.error,
        )
        assertNull(failed.state.pendingOpenChannelId)
    }
}
