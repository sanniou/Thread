package ai.saniou.thread.feature.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatConversationReducerTest {

    private fun reduce(
        state: ChatConversationState,
        event: ChatConversationEvent,
    ): ChatConversationReduction = ChatConversationReducer.reduce(state, event)

    private fun readyState(): ChatConversationState = ChatConversationState(
        sourceId = "discourse",
        channelId = "general",
        phase = ChatConversationPhase.Ready,
        channel = testChatChannelHeader(),
        messages = listOf(
            testChatMessage(id = "m1", authorName = "alice", body = "早上好"),
            testChatMessage(id = "m2", authorName = "bob", body = "清单已更新"),
            testChatMessage(id = "m3", authorName = "我", body = "收到", own = true),
        ),
        canLoadPast = true,
        lastReadMessageId = "m2",
        lastReadMarkerVisible = true,
        draftLoaded = true,
    )

    @Test
    fun startLoadsChannelWindowAndDraft() {
        val reduction = reduce(
            ChatConversationState(sourceId = "discourse", channelId = "general"),
            ChatConversationEvent.Start,
        )

        assertEquals(ChatConversationPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ChatConversationEffect.LoadChannel,
                ChatConversationEffect.LoadWindow(
                    direction = null,
                    targetMessageId = null,
                    fetchFromLastRead = false,
                    mode = ChatWindowMode.Initial,
                ),
                ChatConversationEffect.LoadDraft,
            ),
            reduction.effects,
        )
    }

    @Test
    fun initialWindowSetsPagingFlagsAndLastReadMarker() {
        val window = ChatMessageWindow(
            messages = listOf(
                testChatMessage(id = "m1"),
                testChatMessage(id = "m2"),
            ),
            canLoadPast = true,
            canLoadFuture = false,
            lastReadMessageId = "m2",
        )
        val state = reduce(
            ChatConversationState(channelId = "general"),
            ChatConversationEvent.MessagesLoaded(window, ChatWindowMode.Initial),
        ).state

        assertEquals(ChatConversationPhase.Ready, state.phase)
        assertEquals(2, state.messages.size)
        assertTrue(state.canLoadPast)
        assertFalse(state.canLoadFuture)
        assertEquals("m2", state.lastReadMessageId)
        assertTrue(state.lastReadMarkerVisible)
        assertEquals(1, state.lastReadIndex)
        assertTrue(state.showsLastReadMarker)
    }

    @Test
    fun loadPastUsesTheOldestIdAndPrependsWithoutDuplicates() {
        val state = readyState()
        val requesting = reduce(state, ChatConversationEvent.LoadPast)
        assertEquals(ChatWindowMode.Past, requesting.state.loadingWindow)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.LoadWindow(
                    direction = ChatMessageDirectionV2.Past,
                    targetMessageId = "m1",
                    fetchFromLastRead = false,
                    mode = ChatWindowMode.Past,
                ),
            ),
            requesting.effects,
        )

        val loaded = reduce(
            requesting.state,
            ChatConversationEvent.MessagesLoaded(
                ChatMessageWindow(
                    messages = listOf(
                        testChatMessage(id = "m0", body = "更早"),
                        testChatMessage(id = "m1", body = "早上好"),
                    ),
                    canLoadPast = false,
                ),
                ChatWindowMode.Past,
            ),
        ).state
        assertEquals(listOf("m0", "m1", "m2", "m3"), loaded.messages.map { it.id })
        assertFalse(loaded.canLoadPast)
        assertNull(loaded.loadingWindow)
    }

    @Test
    fun loadFutureAppendsAndKeepsOrder() {
        val state = readyState().copy(canLoadFuture = true)
        val requesting = reduce(state, ChatConversationEvent.LoadFuture)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.LoadWindow(
                    direction = ChatMessageDirectionV2.Future,
                    targetMessageId = "m3",
                    fetchFromLastRead = false,
                    mode = ChatWindowMode.Future,
                ),
            ),
            requesting.effects,
        )

        val loaded = reduce(
            requesting.state,
            ChatConversationEvent.MessagesLoaded(
                ChatMessageWindow(
                    messages = listOf(testChatMessage(id = "m4", body = "新消息")),
                    canLoadFuture = false,
                ),
                ChatWindowMode.Future,
            ),
        ).state
        assertEquals(listOf("m1", "m2", "m3", "m4"), loaded.messages.map { it.id })
    }

    @Test
    fun jumpToLastReadFocusesWhenPresentAndLoadsWhenMissing() {
        val present = reduce(
            readyState(),
            ChatConversationEvent.JumpToLastRead,
        )
        assertEquals("m2", present.state.focusMessageId)
        assertTrue(present.effects.isEmpty())

        val missing = reduce(
            readyState().copy(lastReadMessageId = "m-old"),
            ChatConversationEvent.JumpToLastRead,
        )
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.LoadWindow(
                    direction = null,
                    targetMessageId = "m-old",
                    fetchFromLastRead = true,
                    mode = ChatWindowMode.Jump,
                ),
            ),
            missing.effects,
        )
        assertEquals("m-old", missing.state.focusMessageId)
    }

    @Test
    fun sendCreatesAPendingRowThenConfirmsIt() {
        val state = readyState().copy(composer = ChatComposer(text = "你好"))
        val sent = reduce(state, ChatConversationEvent.Send)

        assertEquals(4, sent.state.messages.size)
        val pending = sent.state.messages.last()
        assertEquals("local:1", pending.id)
        assertTrue(pending.pending)
        assertEquals("你好", pending.body)
        assertEquals("", sent.state.composer.text)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.Send(pendingId = "local:1", text = "你好", threadId = null),
                ChatConversationEffect.ScheduleDraftSave,
            ),
            sent.effects,
        )

        val confirmed = reduce(
            sent.state,
            ChatConversationEvent.SendSucceeded("local:1", "m-sent"),
        ).state
        assertEquals("m-sent", confirmed.messages.last().id)
        assertFalse(confirmed.messages.last().pending)
        assertFalse(confirmed.composer.sending)
    }

    @Test
    fun failedSendKeepsTheTextForRetry() {
        val state = readyState().copy(composer = ChatComposer(text = "发不出去"))
        val sent = reduce(state, ChatConversationEvent.Send).state
        val failed = reduce(
            sent,
            ChatConversationEvent.SendFailed("local:1", "网络错误"),
        ).state

        assertTrue(failed.messages.none { it.id == "local:1" })
        assertEquals("发不出去", failed.composer.failed?.text)
        assertFalse(failed.composer.sending)

        val retry = reduce(failed, ChatConversationEvent.RetryFailedSend)
        assertEquals("local:2", retry.state.messages.last().id)
        assertNull(retry.state.composer.failed)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.Send(
                    pendingId = "local:2",
                    text = "发不出去",
                    threadId = null,
                ),
            ),
            retry.effects,
        )

        val discarded = reduce(retry.state, ChatConversationEvent.DiscardFailedSend).state
        assertNull(discarded.composer.failed)
    }

    @Test
    fun editOnlyAppliesToOwnMessagesAndUpdatesTheBody() {
        val foreign = reduce(
            readyState(),
            ChatConversationEvent.StartEdit("m1"),
        ).state
        assertNull(foreign.composer.editingId)

        val editing = reduce(
            readyState().copy(composer = ChatComposer(text = "未发送草稿")),
            ChatConversationEvent.StartEdit("m3"),
        ).state
        assertEquals("m3", editing.composer.editingId)
        assertEquals("收到", editing.composer.text)
        assertEquals("未发送草稿", editing.composer.editBackup)

        val changed = reduce(
            editing,
            ChatConversationEvent.ComposerChanged("收到，稍后处理"),
        ).state
        val saved = reduce(changed, ChatConversationEvent.Send)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Edit("m3", "收到，稍后处理")),
            saved.effects,
        )
        assertTrue(saved.state.composer.sending)

        val done = reduce(
            saved.state,
            ChatConversationEvent.EditSucceeded("m3"),
        ).state
        assertEquals("收到，稍后处理", done.message("m3")?.body)
        assertTrue(done.message("m3")?.edited == true)
        assertNull(done.composer.editingId)
        assertEquals("", done.composer.text)
    }

    @Test
    fun cancelEditRestoresThePreviousComposerText() {
        val state = readyState().copy(composer = ChatComposer(text = "还没发的草稿"))
        val editing = reduce(state, ChatConversationEvent.StartEdit("m3")).state
        val cancelled = reduce(editing, ChatConversationEvent.CancelEdit).state

        assertNull(cancelled.composer.editingId)
        assertEquals("还没发的草稿", cancelled.composer.text)
    }

    @Test
    fun deleteConfirmAndRestoreRoundTrip() {
        val requested = reduce(
            readyState(),
            ChatConversationEvent.RequestDelete("m3"),
        ).state
        assertEquals("m3", requested.confirmDeleteId)

        val confirmed = reduce(requested, ChatConversationEvent.ConfirmDelete)
        assertTrue(confirmed.state.deleting)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Delete("m3")),
            confirmed.effects,
        )

        val deleted = reduce(
            confirmed.state,
            ChatConversationEvent.Deleted("m3"),
        ).state
        assertTrue(deleted.message("m3")?.deleted == true)
        assertFalse(deleted.deleting)
        assertNull(deleted.confirmDeleteId)

        val restore = reduce(deleted, ChatConversationEvent.RestoreMessage("m3"))
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Restore("m3")),
            restore.effects,
        )
        val restored = reduce(
            restore.state,
            ChatConversationEvent.Restored("m3"),
        ).state
        assertFalse(restored.message("m3")?.deleted == true)

        // Someone else's message cannot be deleted.
        val foreign = reduce(
            readyState(),
            ChatConversationEvent.RequestDelete("m1"),
        ).state
        assertNull(foreign.confirmDeleteId)
    }

    @Test
    fun reactionTogglesOptimisticallyAndRollsBackOnFailure() {
        val state = readyState()
        val added = reduce(
            state,
            ChatConversationEvent.ToggleReaction("m2", "👍"),
        )
        assertEquals(
            ChatReaction("👍", count = 1, reacted = true),
            added.state.message("m2")?.reactions?.single(),
        )
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.React("m2", "👍", ChatReactionActionV2.Add),
            ),
            added.effects,
        )

        val removed = reduce(
            added.state,
            ChatConversationEvent.ToggleReaction("m2", "👍"),
        )
        assertTrue(removed.state.message("m2")?.reactions?.isEmpty() == true)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.React("m2", "👍", ChatReactionActionV2.Remove),
            ),
            removed.effects,
        )

        val rollback = reduce(
            added.state,
            ChatConversationEvent.ReactionFailed("m2", "👍", wasReacted = false, "失败"),
        ).state
        assertTrue(rollback.message("m2")?.reactions?.isEmpty() == true)
        assertTrue(rollback.bannerIsError)
    }

    @Test
    fun threadPanelLoadsAndThreadReplyCarriesTheThreadId() {
        val opened = reduce(readyState(), ChatConversationEvent.ToggleThreadPanel)
        assertTrue(opened.state.threadPanelOpen)
        assertTrue(opened.state.threadsLoading)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.LoadThreads),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEvent.ThreadsLoaded(listOf(testChatThread())),
        ).state
        assertFalse(loaded.threadsLoading)
        assertEquals(1, loaded.threads.size)

        val reply = reduce(
            loaded,
            ChatConversationEvent.ReplyInThread("t1", "发布清单"),
        ).state
        assertEquals("t1", reply.composer.threadId)
        assertEquals("发布清单", reply.composer.threadTitle)

        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.LoadThreadDraft("t1")),
            reduce(loaded, ChatConversationEvent.ReplyInThread("t1", "发布清单")).effects,
        )

        val sending = reduce(
            reply.copy(composer = reply.composer.copy(text = "线程回复")),
            ChatConversationEvent.Send,
        )
        assertEquals(
            listOf(
                ChatConversationEffect.Send(
                    pendingId = "local:1",
                    text = "线程回复",
                    threadId = "t1",
                ),
                ChatConversationEffect.ClearThreadDraft("t1"),
                ChatConversationEffect.ScheduleDraftSave,
            ),
            sending.effects,
        )
    }

    @Test
    fun pinsSheetLoadsMarksReadAndPinsOptimistically() {
        val opened = reduce(readyState(), ChatConversationEvent.TogglePins)
        assertTrue(opened.state.pinsOpen)
        assertEquals(
            listOf(
                ChatConversationEffect.LoadPins,
                ChatConversationEffect.MarkPinsRead,
            ),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEvent.PinsLoaded(
                listOf(ChatPinV2(message = testChatMessage(id = "m1"), pinnedBy = "bob")),
            ),
        ).state
        assertEquals(1, loaded.pins.size)

        val pinning = reduce(loaded, ChatConversationEvent.TogglePin("m2"))
        assertTrue(pinning.state.message("m2")?.pinned == true)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Pin("m2")),
            pinning.effects,
        )

        val settled = reduce(
            pinning.state,
            ChatConversationEvent.PinSettled("m2", pinned = true),
        ).state
        assertTrue(settled.message("m2")?.pinned == true)
        assertEquals("已置顶消息", settled.bannerMessage)

        val failing = reduce(
            readyState(),
            ChatConversationEvent.TogglePin("m1"),
        ).state
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Pin("m1")),
            reduce(readyState(), ChatConversationEvent.TogglePin("m1")).effects,
        )
        val rolledBack = reduce(
            failing,
            ChatConversationEvent.PinFailed("m1", previous = false, "无权限"),
        ).state
        assertFalse(rolledBack.message("m1")?.pinned == true)
        assertTrue(rolledBack.bannerIsError)
    }

    @Test
    fun membersSheetLoadsAndFiltersByUsername() {
        val opened = reduce(readyState(), ChatConversationEvent.ToggleMembers)
        assertTrue(opened.state.membersOpen)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.LoadMembers(null)),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEvent.MembersLoaded(
                listOf(ChatMemberV2(username = "alice", following = true)),
            ),
        ).state
        assertEquals(1, loaded.members.size)
        assertTrue(loaded.membersSearched)

        val querying = reduce(
            loaded,
            ChatConversationEvent.MembersQueryChanged("ali"),
        ).state
        val search = reduce(querying, ChatConversationEvent.SubmitMembersQuery)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.LoadMembers("ali")),
            search.effects,
        )
    }

    @Test
    fun channelSearchRunsOnSubmitAndResultsJumpToMessages() {
        val opened = reduce(readyState(), ChatConversationEvent.ToggleSearch).state
        assertTrue(opened.searchOpen)

        val blank = reduce(
            opened,
            ChatConversationEvent.SearchQueryChanged("   "),
        ).state
        val noQuery = reduce(blank, ChatConversationEvent.SubmitSearch)
        assertTrue(noQuery.effects.isEmpty())
        assertFalse(noQuery.state.searchLoading)

        val querying = reduce(
            opened,
            ChatConversationEvent.SearchQueryChanged("清单"),
        ).state
        val search = reduce(querying, ChatConversationEvent.SubmitSearch)
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.Search("清单")),
            search.effects,
        )

        val results = reduce(
            search.state,
            ChatConversationEvent.SearchLoaded(
                listOf(testChatMessage(id = "m9", body = "清单旧消息")),
            ),
        ).state
        assertEquals(1, results.searchResults.size)
        assertTrue(results.searchRan)

        val jumpExisting = reduce(
            results,
            ChatConversationEvent.OpenSearchResult("m1"),
        ).state
        assertFalse(jumpExisting.searchOpen)
        assertEquals("m1", jumpExisting.focusMessageId)

        val jumpMissing = reduce(
            results,
            ChatConversationEvent.OpenSearchResult("m9"),
        )
        assertEquals("m9", jumpMissing.state.focusMessageId)
        assertTrue(jumpMissing.effects.single() is ChatConversationEffect.LoadWindow)
    }

    @Test
    fun draftRestoreFillsTheComposerButIgnoresTheUnsupportedReplyTarget() {
        val restored = reduce(
            ChatConversationState(channelId = "general", phase = ChatConversationPhase.Ready),
            ChatConversationEvent.DraftLoaded(
                ChatDraftSnapshot(
                    message = "恢复的草稿",
                    replyToMessageId = "m1",
                    threadId = "t1",
                ),
            ),
        ).state

        assertTrue(restored.draftLoaded)
        assertTrue(restored.draftRestored)
        assertEquals("恢复的草稿", restored.composer.text)
        assertEquals("t1", restored.composer.threadId)

        // An existing draft is never overwritten by a late server read.
        val typed = restored.copy(composer = restored.composer.copy(text = "继续输入"))
        val late = reduce(
            typed.copy(draftLoaded = false),
            ChatConversationEvent.DraftLoaded(ChatDraftSnapshot(message = "旧草稿")),
        ).state
        assertEquals("继续输入", late.composer.text)
    }

    @Test
    fun mutedChannelStartsAtTheMutedLevelAndLevelChangesRollBack() {
        val muted = reduce(
            ChatConversationState(channelId = "general"),
            ChatConversationEvent.ChannelLoaded(testChatChannelHeader(muted = true)),
        ).state
        assertEquals(ChatNotificationLevelV2.Muted, muted.notificationLevel)
        assertTrue(muted.isMuted)

        val changed = reduce(
            muted,
            ChatConversationEvent.SetNotificationLevel(ChatNotificationLevelV2.Always),
        )
        assertEquals(ChatNotificationLevelV2.Always, changed.state.notificationLevel)
        assertEquals(
            listOf<ChatConversationEffect>(
                ChatConversationEffect.SetNotificationLevel(
                    level = ChatNotificationLevelV2.Always,
                    previous = ChatNotificationLevelV2.Muted,
                ),
            ),
            changed.effects,
        )

        val failed = reduce(
            changed.state,
            ChatConversationEvent.NotificationLevelFailed(
                previous = ChatNotificationLevelV2.Muted,
                message = "无权限",
            ),
        ).state
        assertEquals(ChatNotificationLevelV2.Muted, failed.notificationLevel)
        assertTrue(failed.bannerIsError)
    }

    @Test
    fun clearingTheThreadTargetClearsTheServerThreadDraft() {
        val reply = reduce(
            readyState(),
            ChatConversationEvent.ReplyInThread("t1", "发布清单"),
        ).state
        val cleared = reduce(reply, ChatConversationEvent.ClearThreadTarget)

        assertNull(cleared.state.composer.threadId)
        assertEquals(
            listOf(
                ChatConversationEffect.ClearThreadDraft("t1"),
                ChatConversationEffect.ScheduleDraftSave,
            ),
            cleared.effects,
        )
    }

    @Test
    fun threadDraftRestoresOnlyForTheActiveEmptyThreadComposer() {
        val reply = reduce(
            readyState(),
            ChatConversationEvent.ReplyInThread("t1", "发布清单"),
        ).state
        val restored = reduce(
            reply,
            ChatConversationEvent.ThreadDraftLoaded(
                threadId = "t1",
                snapshot = ChatDraftSnapshot(message = "上次线程草稿", threadId = "t1"),
            ),
        ).state
        assertEquals("上次线程草稿", restored.composer.text)

        val typed = reduce(
            restored,
            ChatConversationEvent.ComposerChanged("正在输入"),
        ).state
        val late = reduce(
            typed,
            ChatConversationEvent.ThreadDraftLoaded(
                threadId = "t1",
                snapshot = ChatDraftSnapshot(message = "旧草稿"),
            ),
        ).state
        assertEquals("正在输入", late.composer.text)

        val otherThread = reduce(
            reply,
            ChatConversationEvent.ThreadDraftLoaded(
                threadId = "t2",
                snapshot = ChatDraftSnapshot(message = "别的线程"),
            ),
        ).state
        assertEquals("", otherThread.composer.text)
    }

    @Test
    fun blankMessageIdFromTheConnectorBecomesAFailedSend() {
        val sent = reduce(
            readyState().copy(composer = ChatComposer(text = "你好")),
            ChatConversationEvent.Send,
        ).state
        val failed = reduce(
            sent,
            ChatConversationEvent.SendSucceeded(pendingId = "local:1", messageId = " "),
        ).state

        assertTrue(failed.messages.none { it.pending })
        assertEquals("你好", failed.composer.failed?.text)
        assertFalse(failed.composer.sending)
    }

    @Test
    fun copyMessageEmitsTheBodyAndConfirms() {
        val copy = reduce(readyState(), ChatConversationEvent.CopyMessage("m1"))
        assertEquals(
            listOf<ChatConversationEffect>(ChatConversationEffect.CopyText("早上好")),
            copy.effects,
        )
        val copied = reduce(copy.state, ChatConversationEvent.Copied).state
        assertEquals("已复制消息", copied.bannerMessage)
    }

    @Test
    fun messagesFailureIsFatalOnlyForAnEmptyInitialWindow() {
        val fatal = reduce(
            ChatConversationState(channelId = "general"),
            ChatConversationEvent.MessagesFailed("boom", ChatWindowMode.Initial),
        ).state
        assertEquals(ChatConversationPhase.Error, fatal.phase)
        assertEquals("boom", fatal.errorMessage)

        val nonFatal = reduce(
            readyState(),
            ChatConversationEvent.MessagesFailed("分页失败", ChatWindowMode.Past),
        ).state
        assertEquals(ChatConversationPhase.Ready, nonFatal.phase)
        assertNull(nonFatal.errorMessage)
        assertEquals("分页失败", nonFatal.bannerMessage)
    }

    @Test
    fun editFailureKeepsTheEditingDraft() {
        val editing = reduce(
            readyState().copy(composer = ChatComposer(text = "草稿")),
            ChatConversationEvent.StartEdit("m3"),
        ).state
        val changed = reduce(
            editing,
            ChatConversationEvent.ComposerChanged("新内容"),
        ).state
        val sending = reduce(changed, ChatConversationEvent.Send).state
        val failed = reduce(
            sending,
            ChatConversationEvent.EditFailed("403"),
        ).state

        assertEquals("m3", failed.composer.editingId)
        assertEquals("新内容", failed.composer.text)
        assertFalse(failed.composer.sending)
        assertTrue(failed.bannerIsError)
        assertNotNull(failed.composer.editingId)
    }

    @Test
    fun attachmentLifecycleGatesSendingUntilTheServerReturnsAnId() {
        val state = readyState().copy(attachmentsSupported = true)

        val pick = reduce(state, ChatConversationEvent.PickAttachment)
        assertEquals(listOf(ChatConversationEffect.PickAttachment), pick.effects)

        val chosen = reduce(
            pick.state,
            ChatConversationEvent.AttachmentChosen("a1", "diagram.png", 8),
        ).state
        val uploading = chosen.composer.attachments.single()
        assertTrue(uploading.uploading)
        assertFalse(chosen.composer.canSend, "an upload in flight must not be sendable")

        val progress = reduce(
            chosen,
            ChatConversationEvent.AttachmentUploadProgress("a1", 0.5f),
        ).state
        assertEquals(0.5f, progress.composer.attachments.single().progressFraction)

        val uploaded = reduce(
            progress,
            ChatConversationEvent.AttachmentUploaded(
                "a1",
                ChatUpload("77", "/uploads/diagram.png", "diagram.png"),
            ),
        ).state
        assertTrue(uploaded.composer.attachments.single().ready)
        assertTrue(uploaded.composer.canSend, "an attachment-only message is sendable")

        val sent = reduce(uploaded, ChatConversationEvent.Send)
        assertEquals(
            ChatConversationEffect.Send(
                pendingId = "local:1",
                text = "",
                threadId = null,
                uploadIds = listOf("77"),
            ),
            sent.effects.filterIsInstance<ChatConversationEffect.Send>().single(),
        )
        assertEquals(listOf("77"), sent.state.messages.last().uploadIds)
    }

    @Test
    fun failedUploadKeepsTheChipAndBlocksSending() {
        val state = readyState()
            .copy(attachmentsSupported = true)
            .withAttachment(ChatPendingAttachment(localId = "a1", fileName = "a.png"))

        val failed = reduce(
            state,
            ChatConversationEvent.AttachmentUploadFailed("a1", "413 太大"),
        ).state

        assertEquals("413 太大", failed.composer.attachments.single().failed)
        assertFalse(failed.composer.canSend)
        assertTrue(failed.bannerIsError)
        assertTrue(failed.bannerMessage.orEmpty().contains("413"))
        assertTrue(failed.messages.none { it.pending }, "nothing may be sent on upload failure")
    }

    @Test
    fun startingAnEditCarriesTheExistingUploadsAndCancelRestoresThem() {
        val state = readyState().copy(
            messages = listOf(
                testChatMessage(
                    id = "m3",
                    authorName = "我",
                    body = "看图",
                    own = true,
                    uploadIds = listOf("91"),
                ),
            ),
        ).withAttachment(
            ChatPendingAttachment(localId = "pending", fileName = "draft.png"),
        )

        val editing = reduce(state, ChatConversationEvent.StartEdit("m3")).state
        assertEquals("91", editing.composer.attachments.single().uploadId)
        assertTrue(editing.composer.attachments.single().existing)

        val cancelled = reduce(editing, ChatConversationEvent.CancelEdit).state
        assertEquals("pending", cancelled.composer.attachments.single().localId)

        val sending = reduce(editing, ChatConversationEvent.Send)
        assertEquals(
            ChatConversationEffect.Edit("m3", "看图", listOf("91")),
            sending.effects.first(),
        )
        assertTrue(sending.state.composer.sending)

        val saved = reduce(sending.state, ChatConversationEvent.EditSucceeded("m3")).state
        assertEquals(listOf("91"), saved.message("m3")?.uploadIds)
        assertTrue(saved.composer.attachments.isEmpty())
    }

    @Test
    fun pickIsIgnoredWhenTheSourceHasNoUploadCapability() {
        val reduction = reduce(readyState(), ChatConversationEvent.PickAttachment)

        assertTrue(reduction.effects.isEmpty())
        assertTrue(reduction.state.composer.attachments.isEmpty())
    }

    @Test
    fun typingLabelComesFromServerUsernamesOnly() {
        val state = readyState().copy(typingPresenceSupported = true)
        assertNull(state.typingLabel)

        val loaded = reduce(
            state,
            ChatConversationEvent.TypingUsersLoaded(listOf("alice", "bob", "alice")),
        ).state

        assertEquals(listOf("alice", "bob"), loaded.typingUsers)
        assertTrue(loaded.typingLabel.orEmpty().contains("alice"))
    }

    private fun ChatConversationState.withAttachment(
        attachment: ChatPendingAttachment,
    ): ChatConversationState = copy(
        composer = composer.copy(attachments = listOf(attachment)),
    )
}
