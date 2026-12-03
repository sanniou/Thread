package ai.saniou.thread.v2.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatConversationReducerV2Test {

    private fun reduce(
        state: ChatConversationStateV2,
        event: ChatConversationEventV2,
    ): ChatConversationReductionV2 = ChatConversationReducerV2.reduce(state, event)

    private fun readyState(): ChatConversationStateV2 = ChatConversationStateV2(
        sourceId = "discourse",
        channelId = "general",
        phase = ChatConversationPhaseV2.Ready,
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
            ChatConversationStateV2(sourceId = "discourse", channelId = "general"),
            ChatConversationEventV2.Start,
        )

        assertEquals(ChatConversationPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ChatConversationEffectV2.LoadChannel,
                ChatConversationEffectV2.LoadWindow(
                    direction = null,
                    targetMessageId = null,
                    fetchFromLastRead = false,
                    mode = ChatWindowModeV2.Initial,
                ),
                ChatConversationEffectV2.LoadDraft,
            ),
            reduction.effects,
        )
    }

    @Test
    fun initialWindowSetsPagingFlagsAndLastReadMarker() {
        val window = ChatMessageWindowV2(
            messages = listOf(
                testChatMessage(id = "m1"),
                testChatMessage(id = "m2"),
            ),
            canLoadPast = true,
            canLoadFuture = false,
            lastReadMessageId = "m2",
        )
        val state = reduce(
            ChatConversationStateV2(channelId = "general"),
            ChatConversationEventV2.MessagesLoaded(window, ChatWindowModeV2.Initial),
        ).state

        assertEquals(ChatConversationPhaseV2.Ready, state.phase)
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
        val requesting = reduce(state, ChatConversationEventV2.LoadPast)
        assertEquals(ChatWindowModeV2.Past, requesting.state.loadingWindow)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.LoadWindow(
                    direction = ChatMessageDirectionV2.Past,
                    targetMessageId = "m1",
                    fetchFromLastRead = false,
                    mode = ChatWindowModeV2.Past,
                ),
            ),
            requesting.effects,
        )

        val loaded = reduce(
            requesting.state,
            ChatConversationEventV2.MessagesLoaded(
                ChatMessageWindowV2(
                    messages = listOf(
                        testChatMessage(id = "m0", body = "更早"),
                        testChatMessage(id = "m1", body = "早上好"),
                    ),
                    canLoadPast = false,
                ),
                ChatWindowModeV2.Past,
            ),
        ).state
        assertEquals(listOf("m0", "m1", "m2", "m3"), loaded.messages.map { it.id })
        assertFalse(loaded.canLoadPast)
        assertNull(loaded.loadingWindow)
    }

    @Test
    fun loadFutureAppendsAndKeepsOrder() {
        val state = readyState().copy(canLoadFuture = true)
        val requesting = reduce(state, ChatConversationEventV2.LoadFuture)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.LoadWindow(
                    direction = ChatMessageDirectionV2.Future,
                    targetMessageId = "m3",
                    fetchFromLastRead = false,
                    mode = ChatWindowModeV2.Future,
                ),
            ),
            requesting.effects,
        )

        val loaded = reduce(
            requesting.state,
            ChatConversationEventV2.MessagesLoaded(
                ChatMessageWindowV2(
                    messages = listOf(testChatMessage(id = "m4", body = "新消息")),
                    canLoadFuture = false,
                ),
                ChatWindowModeV2.Future,
            ),
        ).state
        assertEquals(listOf("m1", "m2", "m3", "m4"), loaded.messages.map { it.id })
    }

    @Test
    fun jumpToLastReadFocusesWhenPresentAndLoadsWhenMissing() {
        val present = reduce(
            readyState(),
            ChatConversationEventV2.JumpToLastRead,
        )
        assertEquals("m2", present.state.focusMessageId)
        assertTrue(present.effects.isEmpty())

        val missing = reduce(
            readyState().copy(lastReadMessageId = "m-old"),
            ChatConversationEventV2.JumpToLastRead,
        )
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.LoadWindow(
                    direction = null,
                    targetMessageId = "m-old",
                    fetchFromLastRead = true,
                    mode = ChatWindowModeV2.Jump,
                ),
            ),
            missing.effects,
        )
        assertEquals("m-old", missing.state.focusMessageId)
    }

    @Test
    fun sendCreatesAPendingRowThenConfirmsIt() {
        val state = readyState().copy(composer = ChatComposerV2(text = "你好"))
        val sent = reduce(state, ChatConversationEventV2.Send)

        assertEquals(4, sent.state.messages.size)
        val pending = sent.state.messages.last()
        assertEquals("local:1", pending.id)
        assertTrue(pending.pending)
        assertEquals("你好", pending.body)
        assertEquals("", sent.state.composer.text)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.Send(pendingId = "local:1", text = "你好", threadId = null),
                ChatConversationEffectV2.ScheduleDraftSave,
            ),
            sent.effects,
        )

        val confirmed = reduce(
            sent.state,
            ChatConversationEventV2.SendSucceeded("local:1", "m-sent"),
        ).state
        assertEquals("m-sent", confirmed.messages.last().id)
        assertFalse(confirmed.messages.last().pending)
        assertFalse(confirmed.composer.sending)
    }

    @Test
    fun failedSendKeepsTheTextForRetry() {
        val state = readyState().copy(composer = ChatComposerV2(text = "发不出去"))
        val sent = reduce(state, ChatConversationEventV2.Send).state
        val failed = reduce(
            sent,
            ChatConversationEventV2.SendFailed("local:1", "网络错误"),
        ).state

        assertTrue(failed.messages.none { it.id == "local:1" })
        assertEquals("发不出去", failed.composer.failed?.text)
        assertFalse(failed.composer.sending)

        val retry = reduce(failed, ChatConversationEventV2.RetryFailedSend)
        assertEquals("local:2", retry.state.messages.last().id)
        assertNull(retry.state.composer.failed)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.Send(
                    pendingId = "local:2",
                    text = "发不出去",
                    threadId = null,
                ),
            ),
            retry.effects,
        )

        val discarded = reduce(retry.state, ChatConversationEventV2.DiscardFailedSend).state
        assertNull(discarded.composer.failed)
    }

    @Test
    fun editOnlyAppliesToOwnMessagesAndUpdatesTheBody() {
        val foreign = reduce(
            readyState(),
            ChatConversationEventV2.StartEdit("m1"),
        ).state
        assertNull(foreign.composer.editingId)

        val editing = reduce(
            readyState().copy(composer = ChatComposerV2(text = "未发送草稿")),
            ChatConversationEventV2.StartEdit("m3"),
        ).state
        assertEquals("m3", editing.composer.editingId)
        assertEquals("收到", editing.composer.text)
        assertEquals("未发送草稿", editing.composer.editBackup)

        val changed = reduce(
            editing,
            ChatConversationEventV2.ComposerChanged("收到，稍后处理"),
        ).state
        val saved = reduce(changed, ChatConversationEventV2.Send)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Edit("m3", "收到，稍后处理")),
            saved.effects,
        )
        assertTrue(saved.state.composer.sending)

        val done = reduce(
            saved.state,
            ChatConversationEventV2.EditSucceeded("m3"),
        ).state
        assertEquals("收到，稍后处理", done.message("m3")?.body)
        assertTrue(done.message("m3")?.edited == true)
        assertNull(done.composer.editingId)
        assertEquals("", done.composer.text)
    }

    @Test
    fun cancelEditRestoresThePreviousComposerText() {
        val state = readyState().copy(composer = ChatComposerV2(text = "还没发的草稿"))
        val editing = reduce(state, ChatConversationEventV2.StartEdit("m3")).state
        val cancelled = reduce(editing, ChatConversationEventV2.CancelEdit).state

        assertNull(cancelled.composer.editingId)
        assertEquals("还没发的草稿", cancelled.composer.text)
    }

    @Test
    fun deleteConfirmAndRestoreRoundTrip() {
        val requested = reduce(
            readyState(),
            ChatConversationEventV2.RequestDelete("m3"),
        ).state
        assertEquals("m3", requested.confirmDeleteId)

        val confirmed = reduce(requested, ChatConversationEventV2.ConfirmDelete)
        assertTrue(confirmed.state.deleting)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Delete("m3")),
            confirmed.effects,
        )

        val deleted = reduce(
            confirmed.state,
            ChatConversationEventV2.Deleted("m3"),
        ).state
        assertTrue(deleted.message("m3")?.deleted == true)
        assertFalse(deleted.deleting)
        assertNull(deleted.confirmDeleteId)

        val restore = reduce(deleted, ChatConversationEventV2.RestoreMessage("m3"))
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Restore("m3")),
            restore.effects,
        )
        val restored = reduce(
            restore.state,
            ChatConversationEventV2.Restored("m3"),
        ).state
        assertFalse(restored.message("m3")?.deleted == true)

        // Someone else's message cannot be deleted.
        val foreign = reduce(
            readyState(),
            ChatConversationEventV2.RequestDelete("m1"),
        ).state
        assertNull(foreign.confirmDeleteId)
    }

    @Test
    fun reactionTogglesOptimisticallyAndRollsBackOnFailure() {
        val state = readyState()
        val added = reduce(
            state,
            ChatConversationEventV2.ToggleReaction("m2", "👍"),
        )
        assertEquals(
            ChatReactionV2("👍", count = 1, reacted = true),
            added.state.message("m2")?.reactions?.single(),
        )
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.React("m2", "👍", ChatReactionActionV2.Add),
            ),
            added.effects,
        )

        val removed = reduce(
            added.state,
            ChatConversationEventV2.ToggleReaction("m2", "👍"),
        )
        assertTrue(removed.state.message("m2")?.reactions?.isEmpty() == true)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.React("m2", "👍", ChatReactionActionV2.Remove),
            ),
            removed.effects,
        )

        val rollback = reduce(
            added.state,
            ChatConversationEventV2.ReactionFailed("m2", "👍", wasReacted = false, "失败"),
        ).state
        assertTrue(rollback.message("m2")?.reactions?.isEmpty() == true)
        assertTrue(rollback.bannerIsError)
    }

    @Test
    fun threadPanelLoadsAndThreadReplyCarriesTheThreadId() {
        val opened = reduce(readyState(), ChatConversationEventV2.ToggleThreadPanel)
        assertTrue(opened.state.threadPanelOpen)
        assertTrue(opened.state.threadsLoading)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadThreads),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEventV2.ThreadsLoaded(listOf(testChatThread())),
        ).state
        assertFalse(loaded.threadsLoading)
        assertEquals(1, loaded.threads.size)

        val reply = reduce(
            loaded,
            ChatConversationEventV2.ReplyInThread("t1", "发布清单"),
        ).state
        assertEquals("t1", reply.composer.threadId)
        assertEquals("发布清单", reply.composer.threadTitle)

        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadThreadDraft("t1")),
            reduce(loaded, ChatConversationEventV2.ReplyInThread("t1", "发布清单")).effects,
        )

        val sending = reduce(
            reply.copy(composer = reply.composer.copy(text = "线程回复")),
            ChatConversationEventV2.Send,
        )
        assertEquals(
            listOf(
                ChatConversationEffectV2.Send(
                    pendingId = "local:1",
                    text = "线程回复",
                    threadId = "t1",
                ),
                ChatConversationEffectV2.ClearThreadDraft("t1"),
                ChatConversationEffectV2.ScheduleDraftSave,
            ),
            sending.effects,
        )
    }

    @Test
    fun pinsSheetLoadsMarksReadAndPinsOptimistically() {
        val opened = reduce(readyState(), ChatConversationEventV2.TogglePins)
        assertTrue(opened.state.pinsOpen)
        assertEquals(
            listOf(
                ChatConversationEffectV2.LoadPins,
                ChatConversationEffectV2.MarkPinsRead,
            ),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEventV2.PinsLoaded(
                listOf(ChatPinV2(message = testChatMessage(id = "m1"), pinnedBy = "bob")),
            ),
        ).state
        assertEquals(1, loaded.pins.size)

        val pinning = reduce(loaded, ChatConversationEventV2.TogglePin("m2"))
        assertTrue(pinning.state.message("m2")?.pinned == true)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Pin("m2")),
            pinning.effects,
        )

        val settled = reduce(
            pinning.state,
            ChatConversationEventV2.PinSettled("m2", pinned = true),
        ).state
        assertTrue(settled.message("m2")?.pinned == true)
        assertEquals("已置顶消息", settled.bannerMessage)

        val failing = reduce(
            readyState(),
            ChatConversationEventV2.TogglePin("m1"),
        ).state
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Pin("m1")),
            reduce(readyState(), ChatConversationEventV2.TogglePin("m1")).effects,
        )
        val rolledBack = reduce(
            failing,
            ChatConversationEventV2.PinFailed("m1", previous = false, "无权限"),
        ).state
        assertFalse(rolledBack.message("m1")?.pinned == true)
        assertTrue(rolledBack.bannerIsError)
    }

    @Test
    fun membersSheetLoadsAndFiltersByUsername() {
        val opened = reduce(readyState(), ChatConversationEventV2.ToggleMembers)
        assertTrue(opened.state.membersOpen)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadMembers(null)),
            opened.effects,
        )

        val loaded = reduce(
            opened.state,
            ChatConversationEventV2.MembersLoaded(
                listOf(ChatMemberV2(username = "alice", following = true)),
            ),
        ).state
        assertEquals(1, loaded.members.size)
        assertTrue(loaded.membersSearched)

        val querying = reduce(
            loaded,
            ChatConversationEventV2.MembersQueryChanged("ali"),
        ).state
        val search = reduce(querying, ChatConversationEventV2.SubmitMembersQuery)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.LoadMembers("ali")),
            search.effects,
        )
    }

    @Test
    fun channelSearchRunsOnSubmitAndResultsJumpToMessages() {
        val opened = reduce(readyState(), ChatConversationEventV2.ToggleSearch).state
        assertTrue(opened.searchOpen)

        val blank = reduce(
            opened,
            ChatConversationEventV2.SearchQueryChanged("   "),
        ).state
        val noQuery = reduce(blank, ChatConversationEventV2.SubmitSearch)
        assertTrue(noQuery.effects.isEmpty())
        assertFalse(noQuery.state.searchLoading)

        val querying = reduce(
            opened,
            ChatConversationEventV2.SearchQueryChanged("清单"),
        ).state
        val search = reduce(querying, ChatConversationEventV2.SubmitSearch)
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.Search("清单")),
            search.effects,
        )

        val results = reduce(
            search.state,
            ChatConversationEventV2.SearchLoaded(
                listOf(testChatMessage(id = "m9", body = "清单旧消息")),
            ),
        ).state
        assertEquals(1, results.searchResults.size)
        assertTrue(results.searchRan)

        val jumpExisting = reduce(
            results,
            ChatConversationEventV2.OpenSearchResult("m1"),
        ).state
        assertFalse(jumpExisting.searchOpen)
        assertEquals("m1", jumpExisting.focusMessageId)

        val jumpMissing = reduce(
            results,
            ChatConversationEventV2.OpenSearchResult("m9"),
        )
        assertEquals("m9", jumpMissing.state.focusMessageId)
        assertTrue(jumpMissing.effects.single() is ChatConversationEffectV2.LoadWindow)
    }

    @Test
    fun draftRestoreFillsTheComposerButIgnoresTheUnsupportedReplyTarget() {
        val restored = reduce(
            ChatConversationStateV2(channelId = "general", phase = ChatConversationPhaseV2.Ready),
            ChatConversationEventV2.DraftLoaded(
                ChatDraftSnapshotV2(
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
            ChatConversationEventV2.DraftLoaded(ChatDraftSnapshotV2(message = "旧草稿")),
        ).state
        assertEquals("继续输入", late.composer.text)
    }

    @Test
    fun mutedChannelStartsAtTheMutedLevelAndLevelChangesRollBack() {
        val muted = reduce(
            ChatConversationStateV2(channelId = "general"),
            ChatConversationEventV2.ChannelLoaded(testChatChannelHeader(muted = true)),
        ).state
        assertEquals(ChatNotificationLevelV2.Muted, muted.notificationLevel)
        assertTrue(muted.isMuted)

        val changed = reduce(
            muted,
            ChatConversationEventV2.SetNotificationLevel(ChatNotificationLevelV2.Always),
        )
        assertEquals(ChatNotificationLevelV2.Always, changed.state.notificationLevel)
        assertEquals(
            listOf<ChatConversationEffectV2>(
                ChatConversationEffectV2.SetNotificationLevel(
                    level = ChatNotificationLevelV2.Always,
                    previous = ChatNotificationLevelV2.Muted,
                ),
            ),
            changed.effects,
        )

        val failed = reduce(
            changed.state,
            ChatConversationEventV2.NotificationLevelFailed(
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
            ChatConversationEventV2.ReplyInThread("t1", "发布清单"),
        ).state
        val cleared = reduce(reply, ChatConversationEventV2.ClearThreadTarget)

        assertNull(cleared.state.composer.threadId)
        assertEquals(
            listOf(
                ChatConversationEffectV2.ClearThreadDraft("t1"),
                ChatConversationEffectV2.ScheduleDraftSave,
            ),
            cleared.effects,
        )
    }

    @Test
    fun threadDraftRestoresOnlyForTheActiveEmptyThreadComposer() {
        val reply = reduce(
            readyState(),
            ChatConversationEventV2.ReplyInThread("t1", "发布清单"),
        ).state
        val restored = reduce(
            reply,
            ChatConversationEventV2.ThreadDraftLoaded(
                threadId = "t1",
                snapshot = ChatDraftSnapshotV2(message = "上次线程草稿", threadId = "t1"),
            ),
        ).state
        assertEquals("上次线程草稿", restored.composer.text)

        val typed = reduce(
            restored,
            ChatConversationEventV2.ComposerChanged("正在输入"),
        ).state
        val late = reduce(
            typed,
            ChatConversationEventV2.ThreadDraftLoaded(
                threadId = "t1",
                snapshot = ChatDraftSnapshotV2(message = "旧草稿"),
            ),
        ).state
        assertEquals("正在输入", late.composer.text)

        val otherThread = reduce(
            reply,
            ChatConversationEventV2.ThreadDraftLoaded(
                threadId = "t2",
                snapshot = ChatDraftSnapshotV2(message = "别的线程"),
            ),
        ).state
        assertEquals("", otherThread.composer.text)
    }

    @Test
    fun blankMessageIdFromTheConnectorBecomesAFailedSend() {
        val sent = reduce(
            readyState().copy(composer = ChatComposerV2(text = "你好")),
            ChatConversationEventV2.Send,
        ).state
        val failed = reduce(
            sent,
            ChatConversationEventV2.SendSucceeded(pendingId = "local:1", messageId = " "),
        ).state

        assertTrue(failed.messages.none { it.pending })
        assertEquals("你好", failed.composer.failed?.text)
        assertFalse(failed.composer.sending)
    }

    @Test
    fun copyMessageEmitsTheBodyAndConfirms() {
        val copy = reduce(readyState(), ChatConversationEventV2.CopyMessage("m1"))
        assertEquals(
            listOf<ChatConversationEffectV2>(ChatConversationEffectV2.CopyText("早上好")),
            copy.effects,
        )
        val copied = reduce(copy.state, ChatConversationEventV2.Copied).state
        assertEquals("已复制消息", copied.bannerMessage)
    }

    @Test
    fun messagesFailureIsFatalOnlyForAnEmptyInitialWindow() {
        val fatal = reduce(
            ChatConversationStateV2(channelId = "general"),
            ChatConversationEventV2.MessagesFailed("boom", ChatWindowModeV2.Initial),
        ).state
        assertEquals(ChatConversationPhaseV2.Error, fatal.phase)
        assertEquals("boom", fatal.errorMessage)

        val nonFatal = reduce(
            readyState(),
            ChatConversationEventV2.MessagesFailed("分页失败", ChatWindowModeV2.Past),
        ).state
        assertEquals(ChatConversationPhaseV2.Ready, nonFatal.phase)
        assertNull(nonFatal.errorMessage)
        assertEquals("分页失败", nonFatal.bannerMessage)
    }

    @Test
    fun editFailureKeepsTheEditingDraft() {
        val editing = reduce(
            readyState().copy(composer = ChatComposerV2(text = "草稿")),
            ChatConversationEventV2.StartEdit("m3"),
        ).state
        val changed = reduce(
            editing,
            ChatConversationEventV2.ComposerChanged("新内容"),
        ).state
        val sending = reduce(changed, ChatConversationEventV2.Send).state
        val failed = reduce(
            sending,
            ChatConversationEventV2.EditFailed("403"),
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

        val pick = reduce(state, ChatConversationEventV2.PickAttachment)
        assertEquals(listOf(ChatConversationEffectV2.PickAttachment), pick.effects)

        val chosen = reduce(
            pick.state,
            ChatConversationEventV2.AttachmentChosen("a1", "diagram.png", 8),
        ).state
        val uploading = chosen.composer.attachments.single()
        assertTrue(uploading.uploading)
        assertFalse(chosen.composer.canSend, "an upload in flight must not be sendable")

        val progress = reduce(
            chosen,
            ChatConversationEventV2.AttachmentUploadProgress("a1", 0.5f),
        ).state
        assertEquals(0.5f, progress.composer.attachments.single().progressFraction)

        val uploaded = reduce(
            progress,
            ChatConversationEventV2.AttachmentUploaded(
                "a1",
                ChatUploadV2("77", "/uploads/diagram.png", "diagram.png"),
            ),
        ).state
        assertTrue(uploaded.composer.attachments.single().ready)
        assertTrue(uploaded.composer.canSend, "an attachment-only message is sendable")

        val sent = reduce(uploaded, ChatConversationEventV2.Send)
        assertEquals(
            ChatConversationEffectV2.Send(
                pendingId = "local:1",
                text = "",
                threadId = null,
                uploadIds = listOf("77"),
            ),
            sent.effects.filterIsInstance<ChatConversationEffectV2.Send>().single(),
        )
        assertEquals(listOf("77"), sent.state.messages.last().uploadIds)
    }

    @Test
    fun failedUploadKeepsTheChipAndBlocksSending() {
        val state = readyState()
            .copy(attachmentsSupported = true)
            .withAttachment(ChatPendingAttachmentV2(localId = "a1", fileName = "a.png"))

        val failed = reduce(
            state,
            ChatConversationEventV2.AttachmentUploadFailed("a1", "413 太大"),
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
            ChatPendingAttachmentV2(localId = "pending", fileName = "draft.png"),
        )

        val editing = reduce(state, ChatConversationEventV2.StartEdit("m3")).state
        assertEquals("91", editing.composer.attachments.single().uploadId)
        assertTrue(editing.composer.attachments.single().existing)

        val cancelled = reduce(editing, ChatConversationEventV2.CancelEdit).state
        assertEquals("pending", cancelled.composer.attachments.single().localId)

        val sending = reduce(editing, ChatConversationEventV2.Send)
        assertEquals(
            ChatConversationEffectV2.Edit("m3", "看图", listOf("91")),
            sending.effects.first(),
        )
        assertTrue(sending.state.composer.sending)

        val saved = reduce(sending.state, ChatConversationEventV2.EditSucceeded("m3")).state
        assertEquals(listOf("91"), saved.message("m3")?.uploadIds)
        assertTrue(saved.composer.attachments.isEmpty())
    }

    @Test
    fun pickIsIgnoredWhenTheSourceHasNoUploadCapability() {
        val reduction = reduce(readyState(), ChatConversationEventV2.PickAttachment)

        assertTrue(reduction.effects.isEmpty())
        assertTrue(reduction.state.composer.attachments.isEmpty())
    }

    @Test
    fun typingLabelComesFromServerUsernamesOnly() {
        val state = readyState().copy(typingPresenceSupported = true)
        assertNull(state.typingLabel)

        val loaded = reduce(
            state,
            ChatConversationEventV2.TypingUsersLoaded(listOf("alice", "bob", "alice")),
        ).state

        assertEquals(listOf("alice", "bob"), loaded.typingUsers)
        assertTrue(loaded.typingLabel.orEmpty().contains("alice"))
    }

    private fun ChatConversationStateV2.withAttachment(
        attachment: ChatPendingAttachmentV2,
    ): ChatConversationStateV2 = copy(
        composer = composer.copy(attachments = listOf(attachment)),
    )
}
