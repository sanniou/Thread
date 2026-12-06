package ai.saniou.thread.v2.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Thread read/detail, member mutation, flagging and bookmarking are data transitions. These tests
 * pin the effects (what reaches the port) and the honest failure paths.
 */
class ChatConversationInteractionReducerV2Test {

    private fun reduce(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2,
    ): ChatConversationReductionV2 = ChatConversationReducerV2.reduce(state, event)

    @Test
    fun openingAThreadLoadsRepliesAndMarksItRead() {
        val state = testChatConversationState()
        val opened = reduce(state, ChatConversationEventV2.OpenThread("t1"))

        assertEquals("t1", opened.state.threadDetail.openThreadId)
        assertTrue(opened.state.threadDetail.loading)
        assertEquals(
            listOf(
                ChatConversationEffectV2.LoadThreadMessages("t1"),
                ChatConversationEffectV2.MarkThreadRead("t1"),
            ),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEventV2.ThreadMessagesLoaded(
                threadId = "t1",
                window = ChatMessageWindowV2(messages = listOf(testChatMessage(id = "m-t"))),
            ),
        ).state
        assertEquals(listOf("m-t"), loaded.threadDetail.messages.map { it.id })
        assertFalse(loaded.threadDetail.loading)

        val read = reduce(loaded, ChatConversationEventV2.ThreadReadSettled("t1")).state
        assertTrue(read.threadDetail.isRead("t1"))
        assertNull(read.threadDetail.readPendingId)
        assertEquals("已标记该线程为已读", read.bannerMessage)
    }

    @Test
    fun aThreadReadFailureIsShownAndDoesNotClaimReadState() {
        val opened = reduce(
            testChatConversationState(),
            ChatConversationEventV2.OpenThread("t1"),
        ).state
        val failed = reduce(
            opened,
            ChatConversationEventV2.ThreadReadFailed("t1", "HTTP 403: 无权标记已读"),
        ).state

        assertFalse(failed.threadDetail.isRead("t1"))
        assertNull(failed.threadDetail.readPendingId)
        assertEquals("HTTP 403: 无权标记已读", failed.threadDetail.readError)
        assertTrue(failed.bannerIsError)
        assertTrue(failed.bannerMessage.orEmpty().contains("HTTP 403"))
    }

    @Test
    fun openingAThreadThatWasReadDoesNotSendTheReadPutAgain() {
        val state = testChatConversationState().copy(
            threadDetail = ChatThreadDetailStateV2(readIds = setOf("t1")),
        )
        val opened = reduce(state, ChatConversationEventV2.OpenThread("t1"))

        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.LoadThreadMessages("t1"),
            ),
            opened.effects,
        )

        val again = reduce(opened.state, ChatConversationEventV2.MarkThreadRead("t1"))
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.MarkThreadRead("t1")),
            again.effects,
        )
    }

    @Test
    fun addingMembersValidatesThenRefreshesTheList() {
        val state = testChatConversationState().copy(membersOpen = true)
        val opened = reduce(state, ChatConversationEventV2.ToggleAddMembers).state
        assertTrue(opened.memberActions.addOpen)

        val empty = reduce(opened, ChatConversationEventV2.SubmitAddMembers)
        assertEquals("请填写要添加的用户名", empty.state.memberActions.error)
        assertTrue(empty.effects.isEmpty())

        val typed = reduce(
            opened,
            ChatConversationEventV2.AddMembersTextChanged(" bob, @akari bob "),
        ).state
        assertEquals(listOf("bob", "akari"), typed.memberActions.addUsernames)

        val submitting = reduce(typed, ChatConversationEventV2.SubmitAddMembers)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.AddMembers(listOf("bob", "akari")),
            ),
            submitting.effects,
        )
        assertTrue(submitting.state.memberActions.adding)

        val added = reduce(
            submitting.state,
            ChatConversationEventV2.MembersAdded(listOf("bob", "akari")),
        )
        assertFalse(added.state.memberActions.addOpen)
        assertEquals("已添加 2 位成员", added.state.bannerMessage)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadMembers(null)),
            added.effects,
        )
    }

    @Test
    fun aServerMemberErrorStaysInTheForm() {
        val state = testChatConversationState().copy(
            memberActions = ChatMemberActionsStateV2(addOpen = true, adding = true),
        )
        val failed = reduce(
            state,
            ChatConversationEventV2.MembersAddFailed("对方已关闭私信接收"),
        ).state

        assertFalse(failed.memberActions.adding)
        assertEquals("对方已关闭私信接收", failed.memberActions.error)
    }

    @Test
    fun removingAMemberNeedsConfirmationAndRemovesTheRow() {
        val state = testChatConversationState().copy(
            membersOpen = true,
            members = listOf(
                ChatMemberV2(userId = "u2", username = "bob"),
                ChatMemberV2(userId = "u3", username = "akari"),
            ),
        )
        val requested = reduce(
            state,
            ChatConversationEventV2.RequestRemoveMember("u2"),
        ).state
        assertEquals("u2", requested.memberActions.pendingRemoveId)
        assertTrue(
            reduce(requested, ChatConversationEventV2.RequestRemoveMember("u2")).effects.isEmpty(),
        )

        val confirmed = reduce(requested, ChatConversationEventV2.ConfirmRemoveMember)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.RemoveMember("u2")),
            confirmed.effects,
        )
        assertEquals("u2", confirmed.state.memberActions.removingId)

        val removed = reduce(confirmed.state, ChatConversationEventV2.MemberRemoved("u2")).state
        assertEquals(listOf("u3"), removed.members.map { it.userId })
        assertNull(removed.memberActions.removingId)
        assertEquals("已移除成员", removed.bannerMessage)
    }

    @Test
    fun renamingAGroupDmRequiresAChangeAndAdoptsTheServerName() {
        val state = testChatConversationState().copy(
            channel = testChatChannelHeader(title = "旧名字", isGroupDm = true),
        )

        val opened = reduce(state, ChatConversationEventV2.ToggleRename).state
        assertEquals(true, opened.memberActions.renameOpen)
        assertEquals("旧名字", opened.memberActions.renameText)

        val unchanged = reduce(opened, ChatConversationEventV2.SubmitRename)
        assertTrue(unchanged.effects.isEmpty())
        assertEquals("频道名称没有变化", unchanged.state.memberActions.error)

        val blank = reduce(
            opened.copy(memberActions = opened.memberActions.copy(renameText = "   ")),
            ChatConversationEventV2.SubmitRename,
        )
        assertTrue(blank.effects.isEmpty())
        assertEquals("频道名称不能为空", blank.state.memberActions.error)

        val typed = reduce(
            opened,
            ChatConversationEventV2.RenameTextChanged("  新名字 "),
        ).state
        val submitted = reduce(typed, ChatConversationEventV2.SubmitRename)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.RenameChannel("新名字")),
            submitted.effects,
        )
        assertEquals(true, submitted.state.memberActions.renaming)

        val settled = reduce(
            submitted.state,
            ChatConversationEventV2.RenameSettled("新名字"),
        ).state
        assertEquals("新名字", settled.channel?.title)
        assertEquals(false, settled.memberActions.renameOpen)
        assertEquals("频道已重命名为「新名字」", settled.bannerMessage)
    }

    @Test
    fun aRenameFailureKeepsTheFormOpenWithTheServerText() {
        val state = testChatConversationState().copy(
            channel = testChatChannelHeader(title = "旧名字", isGroupDm = true),
        ).let { reduce(it, ChatConversationEventV2.ToggleRename).state }
            .let { reduce(it, ChatConversationEventV2.RenameTextChanged("新名字")).state }
            .let { reduce(it, ChatConversationEventV2.SubmitRename).state }

        val failed = reduce(
            state,
            ChatConversationEventV2.RenameFailed("HTTP 403: 你没有权限修改这个频道"),
        ).state

        assertEquals("旧名字", failed.channel?.title)
        assertEquals(false, failed.memberActions.renaming)
        assertEquals(true, failed.memberActions.renameOpen)
        assertEquals("HTTP 403: 你没有权限修改这个频道", failed.memberActions.error)
        assertEquals(true, failed.bannerIsError)
    }

    @Test
    fun flagSheetLoadsReasonsAndNeverSubmitsWithoutAChoice() {
        val state = testChatConversationState(
            messages = listOf(
                testChatMessage(
                    id = "m1",
                    availableFlagKeys = listOf("inappropriate"),
                ),
            ),
        )
        val opened = reduce(state, ChatConversationEventV2.OpenFlag("m1"))
        assertEquals("m1", opened.state.flagDialog.messageId)
        assertTrue(opened.state.flagDialog.loading)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadFlagReasons),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEventV2.FlagReasonsLoaded(
                listOf(
                    ChatFlagReasonV2(3, "off_topic", "偏离主题"),
                    ChatFlagReasonV2(
                        id = 4,
                        nameKey = "inappropriate",
                        label = "不当内容",
                        requireMessage = true,
                    ),
                ),
            ),
        ).state
        val noChoice = reduce(loaded, ChatConversationEventV2.SubmitFlag)
        assertEquals("请选择举报理由", noChoice.state.flagDialog.error)
        assertTrue(noChoice.effects.isEmpty())

        val selected = reduce(
            noChoice.state,
            ChatConversationEventV2.FlagReasonSelected(4),
        ).state
        val missingNote = reduce(selected, ChatConversationEventV2.SubmitFlag)
        assertEquals("该举报理由需要补充说明", missingNote.state.flagDialog.error)

        val noted = reduce(
            missingNote.state,
            ChatConversationEventV2.FlagNoteChanged("广告"),
        ).state
        val submitted = reduce(noted, ChatConversationEventV2.SubmitFlag)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.Flag("m1", 4, "广告"),
            ),
            submitted.effects,
        )
        assertTrue(submitted.state.flagDialog.submitting)
    }

    @Test
    fun aFlagFailureKeepsTheSheetWithTheServerText() {
        val state = testChatConversationState(
            messages = listOf(testChatMessage(id = "m1", availableFlagKeys = listOf("spam"))),
        ).copy(
            flagDialog = ChatFlagDialogStateV2(
                messageId = "m1",
                selectedReasonId = 5,
                submitting = true,
            ),
        )
        val failed = reduce(
            state,
            ChatConversationEventV2.FlagFailed("m1", "HTTP 429: 您执行此操作的次数过多"),
        ).state

        assertFalse(failed.flagDialog.submitting)
        assertEquals("HTTP 429: 您执行此操作的次数过多", failed.flagDialog.error)
        assertEquals("m1", failed.flagDialog.messageId)
    }

    @Test
    fun aSettledFlagHidesTheActionAndClosesTheSheet() {
        val state = testChatConversationState(
            messages = listOf(testChatMessage(id = "m1", availableFlagKeys = listOf("spam"))),
        ).copy(flagDialog = ChatFlagDialogStateV2(messageId = "m1", submitting = true))
        val settled = reduce(state, ChatConversationEventV2.FlagSettled("m1")).state

        assertNull(settled.flagDialog.messageId)
        assertTrue(settled.messages.single().flagged)
        assertFalse(settled.messages.single().canFlag)
        assertEquals("已提交举报", settled.bannerMessage)
    }

    @Test
    fun bookmarkTogglesOnlyOnTheServerAnswer() {
        val state = testChatConversationState()
        val toggled = reduce(state, ChatConversationEventV2.ToggleBookmark("m1"))
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Bookmark("m1")),
            toggled.effects,
        )
        assertTrue("m1" in toggled.state.bookmarkPendingIds)
        assertFalse(toggled.state.messages.first { it.id == "m1" }.bookmarked)

        val saved = reduce(
            toggled.state,
            ChatConversationEventV2.BookmarkSettled("m1", "501"),
        ).state
        val message = saved.messages.first { it.id == "m1" }
        assertTrue(message.bookmarked)
        assertEquals("501", message.bookmarkId)
        assertTrue(saved.bookmarkPendingIds.isEmpty())

        val removing = reduce(saved, ChatConversationEventV2.ToggleBookmark("m1"))
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Unbookmark("m1", "501")),
            removing.effects,
        )
        val removed = reduce(
            removing.state,
            ChatConversationEventV2.BookmarkSettled("m1", null),
        ).state
        assertFalse(removed.messages.first { it.id == "m1" }.bookmarked)
        assertNull(removed.messages.first { it.id == "m1" }.bookmarkId)
    }

    @Test
    fun aBookmarkFailureKeepsTheOldStateAndShowsTheError() {
        val state = testChatConversationState().copy(
            bookmarkPendingIds = setOf("m1"),
        )
        val failed = reduce(
            state,
            ChatConversationEventV2.BookmarkFailed("m1", "HTTP 403: 不允许收藏"),
        ).state

        assertFalse(failed.messages.first { it.id == "m1" }.bookmarked)
        assertTrue(failed.bookmarkPendingIds.isEmpty())
        assertTrue(failed.bannerIsError)
        assertTrue(failed.bannerMessage.orEmpty().contains("HTTP 403"))
    }
}
