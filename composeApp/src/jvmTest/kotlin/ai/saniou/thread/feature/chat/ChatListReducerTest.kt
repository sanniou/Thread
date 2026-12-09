package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatListReducerTest {

    private fun reduce(
        state: ChatListState,
        event: ChatListEvent,
    ): ChatListReduction = ChatListReducer.reduce(state, event)

    private fun loadedState(): ChatListState = reduce(
        ChatListState(sourceId = "discourse"),
        ChatListEvent.ChannelsLoaded(
            listOf(
                testChatChannel(unreadCount = 3, mentionCount = 1),
                testChatChannel(
                    id = "ops",
                    title = "运维频道",
                    description = "值班与告警",
                    starred = true,
                ),
                testChatChannel(
                    id = "dm-akari",
                    title = "akari",
                    direct = true,
                    unreadCount = 2,
                ),
            ),
        ),
    ).state

    @Test
    fun startLoadsChannels() {
        val reduction = reduce(ChatListState(sourceId = "discourse"), ChatListEvent.Start)

        assertEquals(ChatListPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ChatListEffect.LoadChannels,
                // The compose sheet needs the signed-in username to reject self-addressed PMs.
                ChatListEffect.LoadComposeIdentity,
            ),
            reduction.effects,
        )
    }

    @Test
    fun channelsLoadedSplitsChannelsAndDirectMessagesWithCounts() {
        val state = loadedState()

        assertEquals(ChatListPhase.Ready, state.phase)
        assertEquals(2, state.tabChannels.size)
        assertEquals(1, state.channels.count { it.direct })
        assertEquals(5, state.totalUnread)
        assertEquals(1, state.totalMentions)
        assertEquals(2, state.countFor(ChatListTab.Channels))
        assertEquals(1, state.countFor(ChatListTab.DirectMessages))
        assertEquals(1, state.channel("general")?.badgeCount)
        assertTrue(state.channel("ops")?.starred == true)
    }

    @Test
    fun channelSearchFiltersTheLoadedWindowLocally() {
        val filtered = reduce(
            loadedState(),
            ChatListEvent.QueryChanged("运"),
        ).state
        assertEquals(listOf("运维频道"), filtered.visibleChannels.map { it.title })

        val empty = reduce(filtered, ChatListEvent.QueryChanged("zzz")).state
        assertTrue(empty.visibleChannels.isEmpty())
        assertEquals(ThreadEmptyReason.FilteredEmpty, empty.emptyReason())

        val cleared = reduce(empty, ChatListEvent.ClearQuery).state
        assertEquals(2, cleared.visibleChannels.size)
        assertEquals("", cleared.query)
    }

    @Test
    fun searchInPlainListDoesNotHitTheServerButBrowseDoes() {
        val plain = reduce(
            loadedState(),
            ChatListEvent.QueryChanged("akari"),
        )
        val submitted = reduce(plain.state, ChatListEvent.SearchSubmitted)
        assertTrue(submitted.effects.isEmpty())

        val browsing = reduce(loadedState(), ChatListEvent.ToggleBrowse)
        assertTrue(browsing.state.browseOpen)
        assertTrue(browsing.state.browseLoading)
        assertEquals(listOf<ChatListEffect>(ChatListEffect.SearchChannels(null)), browsing.effects)

        val typed = reduce(browsing.state, ChatListEvent.QueryChanged("akari")).state
        val serverSearch = reduce(typed, ChatListEvent.SearchSubmitted)
        assertEquals(
            listOf<ChatListEffect>(ChatListEffect.SearchChannels("akari")),
            serverSearch.effects,
        )
    }

    @Test
    fun browseResultsAndJoinAddTheChannel() {
        val browsing = reduce(loadedState(), ChatListEvent.ToggleBrowse).state
        val results = reduce(
            browsing,
            ChatListEvent.BrowseLoaded(
                listOf(testChatChannel(id = "akari", title = "Akari 频道", unreadCount = 9)),
            ),
        ).state
        assertFalse(results.browseLoading)
        assertEquals(1, results.browseResults.size)

        val joining = reduce(results, ChatListEvent.JoinChannel("akari"))
        assertEquals(setOf("akari"), joining.state.joiningIds)
        assertEquals(
            listOf<ChatListEffect>(ChatListEffect.JoinChannel("akari")),
            joining.effects,
        )

        val joined = reduce(joining.state, ChatListEvent.Joined("akari")).state
        assertTrue("akari" in joined.joinedIds)
        assertTrue(joined.joiningIds.isEmpty())
        assertEquals(
            0,
            joined.channels.first { it.id == "akari" }.unreadCount,
        )
        assertEquals("已加入「Akari 频道」", joined.bannerMessage)

        val again = reduce(joined, ChatListEvent.JoinChannel("akari"))
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun joinFailureKeepsTheChannelOutOfTheList() {
        val browsing = reduce(loadedState(), ChatListEvent.ToggleBrowse).state
        val results = reduce(
            browsing,
            ChatListEvent.BrowseLoaded(listOf(testChatChannel(id = "akari", title = "Akari 频道"))),
        ).state
        val joining = reduce(results, ChatListEvent.JoinChannel("akari")).state
        val failed = reduce(
            joining,
            ChatListEvent.JoinFailed("akari", "403"),
        ).state

        assertTrue(failed.joiningIds.isEmpty())
        assertTrue(failed.channels.none { it.id == "akari" })
        assertTrue(failed.bannerIsError)
        assertTrue(failed.bannerMessage!!.contains("403"))
    }

    @Test
    fun leaveRequiresConfirmationAndRemovesOnSuccess() {
        val pending = reduce(loadedState(), ChatListEvent.LeaveChannel("general")).state
        assertEquals("general", pending.pendingLeaveId)
        assertNotNull(pending.pendingLeaveChannel)

        val confirmed = reduce(pending, ChatListEvent.ConfirmLeave)
        assertEquals(setOf("general"), confirmed.state.leavingIds)
        assertEquals(
            listOf<ChatListEffect>(ChatListEffect.LeaveChannel("general")),
            confirmed.effects,
        )

        val left = reduce(confirmed.state, ChatListEvent.Left("general")).state
        assertTrue(left.channels.none { it.id == "general" })
        assertTrue(left.leavingIds.isEmpty())
        assertNull(left.pendingLeaveId)
    }

    @Test
    fun selectingPrivateMessagesLoadsTheInboxAndFoldersPage() {
        val state = loadedState()
        val selected = reduce(state, ChatListEvent.SelectTab(ChatListTab.PrivateMessages))
        assertEquals(ChatListTab.PrivateMessages, selected.state.tab)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Inbox,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            selected.effects,
        )

        val loaded = reduce(
            selected.state,
            ChatListEvent.PrivateMessagesLoaded(
                folder = ChatPmFolder.Inbox,
                items = listOf(testPrivateMessage(), testPrivateMessage(topicId = "pm-2")),
                nextToken = PageToken("pm-page-1"),
                append = false,
            ),
        ).state
        assertEquals(ChatListPhase.Ready, loaded.pmPhase)
        assertEquals(2, loaded.pmItems.size)
        assertTrue(loaded.pmHasMore)

        val more = reduce(loaded, ChatListEvent.LoadMorePrivateMessages)
        assertTrue(more.state.pmLoadingMore)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Inbox,
                    PageAnchor.After(PageToken("pm-page-1")),
                    append = true,
                ),
            ),
            more.effects,
        )

        val folder = reduce(loaded, ChatListEvent.SelectPmFolder(ChatPmFolder.Sent))
        assertEquals(ChatPmFolder.Sent, folder.state.pmFolder)
        assertTrue(folder.state.pmItems.isEmpty())
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Sent,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            folder.effects,
        )

        // A stale page for the previous folder is ignored.
        val stale = reduce(
            folder.state,
            ChatListEvent.PrivateMessagesLoaded(
                folder = ChatPmFolder.Inbox,
                items = listOf(testPrivateMessage()),
                nextToken = null,
                append = false,
            ),
        ).state
        assertTrue(stale.pmItems.isEmpty())
    }

    @Test
    fun anAppendFailureKeepsThePmTokenAndAStaleOneRestartsOnce() {
        val loaded = reduce(
            loadedState().copy(tab = ChatListTab.PrivateMessages),
            ChatListEvent.PrivateMessagesLoaded(
                folder = ChatPmFolder.Inbox,
                items = listOf(testPrivateMessage()),
                nextToken = PageToken("pm-page-1"),
                append = false,
            ),
        ).state

        val transient = reduce(
            loaded,
            ChatListEvent.PrivateMessagesFailed(
                folder = ChatPmFolder.Inbox,
                message = "网络不可用",
                append = true,
            ),
        )
        assertEquals(1, transient.state.pmItems.size)
        assertEquals(PageToken("pm-page-1"), transient.state.pmNextToken)
        assertTrue(transient.state.pmHasMore)
        assertTrue(transient.effects.isEmpty())

        val stale = reduce(
            loaded.copy(pmLoadingMore = true),
            ChatListEvent.PrivateMessagesFailed(
                folder = ChatPmFolder.Inbox,
                message = "令牌过期",
                append = true,
                staleToken = true,
            ),
        )
        assertTrue(stale.state.pmItems.isEmpty())
        assertNull(stale.state.pmNextToken)
        assertFalse(stale.state.pmHasMore)
        assertEquals(ChatListPhase.Loading, stale.state.pmPhase)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Inbox,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            stale.effects,
        )
    }

    @Test
    fun privateMessageTabIsHiddenWhenTheSourceLacksTheCapability() {
        val state = loadedState().copy(privateMessagesSupported = false)
        val reduction = reduce(state, ChatListEvent.SelectTab(ChatListTab.PrivateMessages))

        assertEquals(ChatListTab.Channels, reduction.state.tab)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun composeValidatesThenSendsAndReopensTheInbox() {
        var state = reduce(
            loadedState(),
            ChatListEvent.SelectTab(ChatListTab.PrivateMessages),
        ).state
        state = reduce(state, ChatListEvent.ShowCompose).state
        assertNotNull(state.pmCompose)

        val empty = reduce(state, ChatListEvent.SubmitCompose)
        assertEquals("请填写至少一位收件人", empty.state.pmCompose?.error)
        assertTrue(empty.effects.isEmpty())

        state = reduce(
            empty.state,
            ChatListEvent.ComposeRecipientsChanged("alice, @bob"),
        ).state
        state = reduce(state, ChatListEvent.ComposeTitleChanged("  发布提醒  ")).state
        state = reduce(state, ChatListEvent.ComposeBodyChanged("  请看置顶  ")).state
        val submitting = reduce(state, ChatListEvent.SubmitCompose)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.ComposePrivateMessage(
                    recipients = listOf("alice", "bob"),
                    title = "发布提醒",
                    body = "请看置顶",
                    draftKey = "new_private_message_1",
                ),
            ),
            submitting.effects,
        )
        assertTrue(submitting.state.pmCompose?.saving == true)
        assertNull(submitting.state.pmCompose?.error)

        val failed = reduce(
            submitting.state,
            ChatListEvent.ComposeFailed("收件人不存在"),
        ).state
        assertEquals("收件人不存在", failed.pmCompose?.error)
        assertFalse(failed.pmCompose?.saving == true)

        val sent = reduce(
            failed,
            ChatListEvent.ComposeSettled("pm-new"),
        )
        assertNull(sent.state.pmCompose)
        assertEquals(ChatListTab.PrivateMessages, sent.state.tab)
        assertEquals(ChatPmFolder.Inbox, sent.state.pmFolder)
        assertTrue(sent.state.pmItems.isEmpty())
        assertEquals("私信已发送", sent.state.bannerMessage)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Inbox,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            sent.effects,
        )
    }

    @Test
    fun composeRejectsSelfAndDuplicateRecipientsBeforeAnyRequest() {
        var state = loadedState().copy(selfUsername = "alice", tab = ChatListTab.PrivateMessages)
        state = reduce(state, ChatListEvent.ShowCompose).state
        state = reduce(state, ChatListEvent.ComposeTitleChanged("提醒")).state
        state = reduce(state, ChatListEvent.ComposeBodyChanged("正文")).state

        val self = reduce(
            reduce(state, ChatListEvent.ComposeRecipientsChanged("alice, bob")).state,
            ChatListEvent.SubmitCompose,
        )
        assertEquals("不能给自己发私信：alice", self.state.pmCompose?.error)
        assertTrue(self.effects.isEmpty())
        assertFalse(self.state.pmCompose?.canSubmit == true)

        val duplicate = reduce(
            reduce(state, ChatListEvent.ComposeRecipientsChanged("bob, @BOB")).state,
            ChatListEvent.SubmitCompose,
        )
        assertEquals("收件人重复：bob", duplicate.state.pmCompose?.error)
        assertTrue(duplicate.effects.isEmpty())
    }

    @Test
    fun composeChipsRemoveOneRecipientWithoutLosingTheOthers() {
        var state = loadedState().copy(tab = ChatListTab.PrivateMessages)
        state = reduce(state, ChatListEvent.ShowCompose).state
        state = reduce(state, ChatListEvent.ComposeRecipientsChanged("alice, bob")).state

        assertEquals(listOf("alice", "bob"), state.pmCompose?.recipientList)
        val removed = reduce(state, ChatListEvent.ComposeRecipientRemoved("alice")).state
        assertEquals(listOf("bob"), removed.pmCompose?.recipientList)
        assertEquals("bob", removed.pmCompose?.recipients)
    }

    @Test
    fun archiveUsesTheCurrentFolderDirection() {
        val state = loadedState().copy(
            tab = ChatListTab.PrivateMessages,
            pmPhase = ChatListPhase.Ready,
            pmItems = listOf(testPrivateMessage(topicId = "pm-1")),
        )
        val pending = reduce(state, ChatListEvent.RequestArchive("pm-1")).state
        assertEquals("pm-1", pending.pendingArchiveId)

        val confirmed = reduce(pending, ChatListEvent.ConfirmArchive)
        assertTrue(confirmed.state.archiving)
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.ArchivePrivateMessage("pm-1", archive = true),
            ),
            confirmed.effects,
        )

        val archived = reduce(confirmed.state, ChatListEvent.Archived("pm-1")).state
        assertTrue(archived.pmItems.isEmpty())
        assertFalse(archived.archiving)
        assertEquals("已归档", archived.bannerMessage)

        val inArchive = archived.copy(
            pmFolder = ChatPmFolder.Archive,
            pmItems = listOf(testPrivateMessage(topicId = "pm-9")),
        )
        val unarchive = reduce(
            reduce(inArchive, ChatListEvent.RequestArchive("pm-9")).state,
            ChatListEvent.ConfirmArchive,
        )
        assertEquals(
            listOf<ChatListEffect>(
                ChatListEffect.ArchivePrivateMessage("pm-9", archive = false),
            ),
            unarchive.effects,
        )
    }

    @Test
    fun openingRowsEmitsNavigationEffects() {
        val state = loadedState().let {
            reduce(
                it,
                ChatListEvent.BrowseLoaded(listOf(testChatChannel(id = "akari", title = "Akari 频道"))),
            ).state
        }
        val channel = reduce(state, ChatListEvent.OpenChannel("akari"))
        assertTrue(
            channel.effects.single() is ChatListEffect.OpenChannel,
        )

        val pmState = state.copy(
            pmPhase = ChatListPhase.Ready,
            pmItems = listOf(testPrivateMessage(topicId = "pm-1")),
        )
        val pm = reduce(pmState, ChatListEvent.OpenPrivateMessage("pm-1"))
        assertTrue(pm.effects.single() is ChatListEffect.OpenPrivateMessage)
    }

    @Test
    fun refreshingThePrivateMessagesTabReloadsTheCurrentFolder() {
        val state = loadedState().copy(
            tab = ChatListTab.PrivateMessages,
            pmFolder = ChatPmFolder.Sent,
        )
        val reduction = reduce(state, ChatListEvent.Refresh)

        assertTrue(reduction.state.refreshing)
        assertEquals(
            listOf(
                ChatListEffect.LoadChannels,
                ChatListEffect.LoadPrivateMessages(
                    ChatPmFolder.Sent,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            reduction.effects,
        )
    }
}
