package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatListReducerV2Test {

    private fun reduce(
        state: ChatListStateV2,
        event: ChatListEventV2,
    ): ChatListReductionV2 = ChatListReducerV2.reduce(state, event)

    private fun loadedState(): ChatListStateV2 = reduce(
        ChatListStateV2(sourceId = "discourse"),
        ChatListEventV2.ChannelsLoaded(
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
        val reduction = reduce(ChatListStateV2(sourceId = "discourse"), ChatListEventV2.Start)

        assertEquals(ChatListPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ChatListEffectV2.LoadChannels,
                // The compose sheet needs the signed-in username to reject self-addressed PMs.
                ChatListEffectV2.LoadComposeIdentity,
            ),
            reduction.effects,
        )
    }

    @Test
    fun channelsLoadedSplitsChannelsAndDirectMessagesWithCounts() {
        val state = loadedState()

        assertEquals(ChatListPhaseV2.Ready, state.phase)
        assertEquals(2, state.tabChannels.size)
        assertEquals(1, state.channels.count { it.direct })
        assertEquals(5, state.totalUnread)
        assertEquals(1, state.totalMentions)
        assertEquals(2, state.countFor(ChatListTabV2.Channels))
        assertEquals(1, state.countFor(ChatListTabV2.DirectMessages))
        assertEquals(1, state.channel("general")?.badgeCount)
        assertTrue(state.channel("ops")?.starred == true)
    }

    @Test
    fun channelSearchFiltersTheLoadedWindowLocally() {
        val filtered = reduce(
            loadedState(),
            ChatListEventV2.QueryChanged("运"),
        ).state
        assertEquals(listOf("运维频道"), filtered.visibleChannels.map { it.title })

        val empty = reduce(filtered, ChatListEventV2.QueryChanged("zzz")).state
        assertTrue(empty.visibleChannels.isEmpty())
        assertEquals(ThreadEmptyReasonV2.FilteredEmpty, empty.emptyReason())

        val cleared = reduce(empty, ChatListEventV2.ClearQuery).state
        assertEquals(2, cleared.visibleChannels.size)
        assertEquals("", cleared.query)
    }

    @Test
    fun searchInPlainListDoesNotHitTheServerButBrowseDoes() {
        val plain = reduce(
            loadedState(),
            ChatListEventV2.QueryChanged("akari"),
        )
        val submitted = reduce(plain.state, ChatListEventV2.SearchSubmitted)
        assertTrue(submitted.effects.isEmpty())

        val browsing = reduce(loadedState(), ChatListEventV2.ToggleBrowse)
        assertTrue(browsing.state.browseOpen)
        assertTrue(browsing.state.browseLoading)
        assertEquals(listOf<ChatListEffectV2>(ChatListEffectV2.SearchChannels(null)), browsing.effects)

        val typed = reduce(browsing.state, ChatListEventV2.QueryChanged("akari")).state
        val serverSearch = reduce(typed, ChatListEventV2.SearchSubmitted)
        assertEquals(
            listOf<ChatListEffectV2>(ChatListEffectV2.SearchChannels("akari")),
            serverSearch.effects,
        )
    }

    @Test
    fun browseResultsAndJoinAddTheChannel() {
        val browsing = reduce(loadedState(), ChatListEventV2.ToggleBrowse).state
        val results = reduce(
            browsing,
            ChatListEventV2.BrowseLoaded(
                listOf(testChatChannel(id = "akari", title = "Akari 频道", unreadCount = 9)),
            ),
        ).state
        assertFalse(results.browseLoading)
        assertEquals(1, results.browseResults.size)

        val joining = reduce(results, ChatListEventV2.JoinChannel("akari"))
        assertEquals(setOf("akari"), joining.state.joiningIds)
        assertEquals(
            listOf<ChatListEffectV2>(ChatListEffectV2.JoinChannel("akari")),
            joining.effects,
        )

        val joined = reduce(joining.state, ChatListEventV2.Joined("akari")).state
        assertTrue("akari" in joined.joinedIds)
        assertTrue(joined.joiningIds.isEmpty())
        assertEquals(
            0,
            joined.channels.first { it.id == "akari" }.unreadCount,
        )
        assertEquals("已加入「Akari 频道」", joined.bannerMessage)

        val again = reduce(joined, ChatListEventV2.JoinChannel("akari"))
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun joinFailureKeepsTheChannelOutOfTheList() {
        val browsing = reduce(loadedState(), ChatListEventV2.ToggleBrowse).state
        val results = reduce(
            browsing,
            ChatListEventV2.BrowseLoaded(listOf(testChatChannel(id = "akari", title = "Akari 频道"))),
        ).state
        val joining = reduce(results, ChatListEventV2.JoinChannel("akari")).state
        val failed = reduce(
            joining,
            ChatListEventV2.JoinFailed("akari", "403"),
        ).state

        assertTrue(failed.joiningIds.isEmpty())
        assertTrue(failed.channels.none { it.id == "akari" })
        assertTrue(failed.bannerIsError)
        assertTrue(failed.bannerMessage!!.contains("403"))
    }

    @Test
    fun leaveRequiresConfirmationAndRemovesOnSuccess() {
        val pending = reduce(loadedState(), ChatListEventV2.LeaveChannel("general")).state
        assertEquals("general", pending.pendingLeaveId)
        assertNotNull(pending.pendingLeaveChannel)

        val confirmed = reduce(pending, ChatListEventV2.ConfirmLeave)
        assertEquals(setOf("general"), confirmed.state.leavingIds)
        assertEquals(
            listOf<ChatListEffectV2>(ChatListEffectV2.LeaveChannel("general")),
            confirmed.effects,
        )

        val left = reduce(confirmed.state, ChatListEventV2.Left("general")).state
        assertTrue(left.channels.none { it.id == "general" })
        assertTrue(left.leavingIds.isEmpty())
        assertNull(left.pendingLeaveId)
    }

    @Test
    fun selectingPrivateMessagesLoadsTheInboxAndFoldersPage() {
        val state = loadedState()
        val selected = reduce(state, ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))
        assertEquals(ChatListTabV2.PrivateMessages, selected.state.tab)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Inbox,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            selected.effects,
        )

        val loaded = reduce(
            selected.state,
            ChatListEventV2.PrivateMessagesLoaded(
                folder = ChatPmFolderV2.Inbox,
                items = listOf(testPrivateMessage(), testPrivateMessage(topicId = "pm-2")),
                nextToken = PageToken("pm-page-1"),
                append = false,
            ),
        ).state
        assertEquals(ChatListPhaseV2.Ready, loaded.pmPhase)
        assertEquals(2, loaded.pmItems.size)
        assertTrue(loaded.pmHasMore)

        val more = reduce(loaded, ChatListEventV2.LoadMorePrivateMessages)
        assertTrue(more.state.pmLoadingMore)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Inbox,
                    PageAnchor.After(PageToken("pm-page-1")),
                    append = true,
                ),
            ),
            more.effects,
        )

        val folder = reduce(loaded, ChatListEventV2.SelectPmFolder(ChatPmFolderV2.Sent))
        assertEquals(ChatPmFolderV2.Sent, folder.state.pmFolder)
        assertTrue(folder.state.pmItems.isEmpty())
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Sent,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            folder.effects,
        )

        // A stale page for the previous folder is ignored.
        val stale = reduce(
            folder.state,
            ChatListEventV2.PrivateMessagesLoaded(
                folder = ChatPmFolderV2.Inbox,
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
            loadedState().copy(tab = ChatListTabV2.PrivateMessages),
            ChatListEventV2.PrivateMessagesLoaded(
                folder = ChatPmFolderV2.Inbox,
                items = listOf(testPrivateMessage()),
                nextToken = PageToken("pm-page-1"),
                append = false,
            ),
        ).state

        val transient = reduce(
            loaded,
            ChatListEventV2.PrivateMessagesFailed(
                folder = ChatPmFolderV2.Inbox,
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
            ChatListEventV2.PrivateMessagesFailed(
                folder = ChatPmFolderV2.Inbox,
                message = "令牌过期",
                append = true,
                staleToken = true,
            ),
        )
        assertTrue(stale.state.pmItems.isEmpty())
        assertNull(stale.state.pmNextToken)
        assertFalse(stale.state.pmHasMore)
        assertEquals(ChatListPhaseV2.Loading, stale.state.pmPhase)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Inbox,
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
        val reduction = reduce(state, ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages))

        assertEquals(ChatListTabV2.Channels, reduction.state.tab)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun composeValidatesThenSendsAndReopensTheInbox() {
        var state = reduce(
            loadedState(),
            ChatListEventV2.SelectTab(ChatListTabV2.PrivateMessages),
        ).state
        state = reduce(state, ChatListEventV2.ShowCompose).state
        assertNotNull(state.pmCompose)

        val empty = reduce(state, ChatListEventV2.SubmitCompose)
        assertEquals("请填写至少一位收件人", empty.state.pmCompose?.error)
        assertTrue(empty.effects.isEmpty())

        state = reduce(
            empty.state,
            ChatListEventV2.ComposeRecipientsChanged("alice, @bob"),
        ).state
        state = reduce(state, ChatListEventV2.ComposeTitleChanged("  发布提醒  ")).state
        state = reduce(state, ChatListEventV2.ComposeBodyChanged("  请看置顶  ")).state
        val submitting = reduce(state, ChatListEventV2.SubmitCompose)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.ComposePrivateMessage(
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
            ChatListEventV2.ComposeFailed("收件人不存在"),
        ).state
        assertEquals("收件人不存在", failed.pmCompose?.error)
        assertFalse(failed.pmCompose?.saving == true)

        val sent = reduce(
            failed,
            ChatListEventV2.ComposeSettled("pm-new"),
        )
        assertNull(sent.state.pmCompose)
        assertEquals(ChatListTabV2.PrivateMessages, sent.state.tab)
        assertEquals(ChatPmFolderV2.Inbox, sent.state.pmFolder)
        assertTrue(sent.state.pmItems.isEmpty())
        assertEquals("私信已发送", sent.state.bannerMessage)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Inbox,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            sent.effects,
        )
    }

    @Test
    fun composeRejectsSelfAndDuplicateRecipientsBeforeAnyRequest() {
        var state = loadedState().copy(selfUsername = "alice", tab = ChatListTabV2.PrivateMessages)
        state = reduce(state, ChatListEventV2.ShowCompose).state
        state = reduce(state, ChatListEventV2.ComposeTitleChanged("提醒")).state
        state = reduce(state, ChatListEventV2.ComposeBodyChanged("正文")).state

        val self = reduce(
            reduce(state, ChatListEventV2.ComposeRecipientsChanged("alice, bob")).state,
            ChatListEventV2.SubmitCompose,
        )
        assertEquals("不能给自己发私信：alice", self.state.pmCompose?.error)
        assertTrue(self.effects.isEmpty())
        assertFalse(self.state.pmCompose?.canSubmit == true)

        val duplicate = reduce(
            reduce(state, ChatListEventV2.ComposeRecipientsChanged("bob, @BOB")).state,
            ChatListEventV2.SubmitCompose,
        )
        assertEquals("收件人重复：bob", duplicate.state.pmCompose?.error)
        assertTrue(duplicate.effects.isEmpty())
    }

    @Test
    fun composeChipsRemoveOneRecipientWithoutLosingTheOthers() {
        var state = loadedState().copy(tab = ChatListTabV2.PrivateMessages)
        state = reduce(state, ChatListEventV2.ShowCompose).state
        state = reduce(state, ChatListEventV2.ComposeRecipientsChanged("alice, bob")).state

        assertEquals(listOf("alice", "bob"), state.pmCompose?.recipientList)
        val removed = reduce(state, ChatListEventV2.ComposeRecipientRemoved("alice")).state
        assertEquals(listOf("bob"), removed.pmCompose?.recipientList)
        assertEquals("bob", removed.pmCompose?.recipients)
    }

    @Test
    fun archiveUsesTheCurrentFolderDirection() {
        val state = loadedState().copy(
            tab = ChatListTabV2.PrivateMessages,
            pmPhase = ChatListPhaseV2.Ready,
            pmItems = listOf(testPrivateMessage(topicId = "pm-1")),
        )
        val pending = reduce(state, ChatListEventV2.RequestArchive("pm-1")).state
        assertEquals("pm-1", pending.pendingArchiveId)

        val confirmed = reduce(pending, ChatListEventV2.ConfirmArchive)
        assertTrue(confirmed.state.archiving)
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.ArchivePrivateMessage("pm-1", archive = true),
            ),
            confirmed.effects,
        )

        val archived = reduce(confirmed.state, ChatListEventV2.Archived("pm-1")).state
        assertTrue(archived.pmItems.isEmpty())
        assertFalse(archived.archiving)
        assertEquals("已归档", archived.bannerMessage)

        val inArchive = archived.copy(
            pmFolder = ChatPmFolderV2.Archive,
            pmItems = listOf(testPrivateMessage(topicId = "pm-9")),
        )
        val unarchive = reduce(
            reduce(inArchive, ChatListEventV2.RequestArchive("pm-9")).state,
            ChatListEventV2.ConfirmArchive,
        )
        assertEquals(
            listOf<ChatListEffectV2>(
                ChatListEffectV2.ArchivePrivateMessage("pm-9", archive = false),
            ),
            unarchive.effects,
        )
    }

    @Test
    fun openingRowsEmitsNavigationEffects() {
        val state = loadedState().let {
            reduce(
                it,
                ChatListEventV2.BrowseLoaded(listOf(testChatChannel(id = "akari", title = "Akari 频道"))),
            ).state
        }
        val channel = reduce(state, ChatListEventV2.OpenChannel("akari"))
        assertTrue(
            channel.effects.single() is ChatListEffectV2.OpenChannel,
        )

        val pmState = state.copy(
            pmPhase = ChatListPhaseV2.Ready,
            pmItems = listOf(testPrivateMessage(topicId = "pm-1")),
        )
        val pm = reduce(pmState, ChatListEventV2.OpenPrivateMessage("pm-1"))
        assertTrue(pm.effects.single() is ChatListEffectV2.OpenPrivateMessage)
    }

    @Test
    fun refreshingThePrivateMessagesTabReloadsTheCurrentFolder() {
        val state = loadedState().copy(
            tab = ChatListTabV2.PrivateMessages,
            pmFolder = ChatPmFolderV2.Sent,
        )
        val reduction = reduce(state, ChatListEventV2.Refresh)

        assertTrue(reduction.state.refreshing)
        assertEquals(
            listOf(
                ChatListEffectV2.LoadChannels,
                ChatListEffectV2.LoadPrivateMessages(
                    ChatPmFolderV2.Sent,
                    PageAnchor.Start,
                    append = false,
                ),
            ),
            reduction.effects,
        )
    }
}
