package ai.saniou.thread.v2.chat

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatConversationStoreV2Test {

    private fun createStore(
        dependencies: FakeChatConversationDependencies,
        scope: kotlinx.coroutines.CoroutineScope,
        draftDebounceMs: Long = 800L,
    ): ChatConversationStoreV2 = ChatConversationStoreV2(
        dependencies = dependencies,
        scope = scope,
        initialState = ChatConversationStateV2(
            sourceId = "discourse",
            channelId = "general",
            sourceName = "Discourse",
            attachmentsSupported = dependencies.supportsAttachments,
            typingPresenceSupported = dependencies.supportsTypingPresence,
        ),
        draftDebounceMs = draftDebounceMs,
    )

    @Test
    fun startLoadsChannelInitialWindowAndDraftOnce() = runTest {
        val dependencies = FakeChatConversationDependencies()
        val store = createStore(dependencies, this)

        store.start()
        store.start()
        advanceUntilIdle()

        assertEquals(listOf("general"), dependencies.channelCalls)
        assertEquals(1, dependencies.windowCalls.size)
        assertNull(dependencies.lastWindow()?.direction)
        assertNull(dependencies.lastWindow()?.targetMessageId)
        assertFalse(dependencies.lastWindow()?.fetchFromLastRead == true)
        assertEquals(1, store.state.value.messages.size)
        assertEquals(ChatConversationPhaseV2.Ready, store.state.value.phase)
        store.stop()
    }

    @Test
    fun sendSuccessReplacesThePendingRow() = runTest {
        val dependencies = FakeChatConversationDependencies(sendResult = Result.success("m-99"))
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ComposerChanged("你好"))
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertEquals(
            listOf(SendCall("general", "你好", null, emptyList())),
            dependencies.sent,
        )
        val last = store.state.value.messages.last()
        assertEquals("m-99", last.id)
        assertFalse(last.pending)
        assertEquals("", store.state.value.composer.text)
        store.stop()
    }

    @Test
    fun sendFailureShowsRetryAndKeepsTheText() = runTest {
        val dependencies = FakeChatConversationDependencies(
            sendResult = Result.failure(IllegalStateException("timeout")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ComposerChanged("发不出去"))
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertEquals("发不出去", store.state.value.composer.failed?.text)
        assertTrue(store.state.value.messages.none { it.pending })
        store.stop()
    }

    @Test
    fun draftSaveIsDebouncedAndUsesTheLatestText() = runTest {
        val dependencies = FakeChatConversationDependencies()
        val store = createStore(dependencies, this, draftDebounceMs = 800L)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ComposerChanged("a"))
        advanceTimeBy(300)
        runCurrent()
        assertTrue(dependencies.savedDrafts.isEmpty())

        store.dispatch(ChatConversationEventV2.ComposerChanged("ab"))
        advanceTimeBy(300)
        runCurrent()
        assertTrue(dependencies.savedDrafts.isEmpty())

        advanceTimeBy(600)
        runCurrent()
        assertEquals(1, dependencies.savedDrafts.size)
        assertEquals("ab", dependencies.savedDrafts.single().message)
        store.stop()
    }

    @Test
    fun editSuccessUpdatesTheMessageAndClearsEditMode() = runTest {
        val dependencies = FakeChatConversationDependencies(
            window = Result.success(
                ChatMessageWindowV2(messages = listOf(testChatMessage(id = "m3", own = true))),
            ),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.StartEdit("m3"))
        store.dispatch(ChatConversationEventV2.ComposerChanged("改好了"))
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertEquals(listOf(EditCall("general", "m3", "改好了", emptyList())), dependencies.edits)
        assertEquals("改好了", store.state.value.message("m3")?.body)
        assertTrue(store.state.value.message("m3")?.edited == true)
        assertNull(store.state.value.composer.editingId)
        store.stop()
    }

    @Test
    fun deleteFailureKeepsTheMessageAndReportsTheError() = runTest {
        val dependencies = FakeChatConversationDependencies(
            window = Result.success(
                ChatMessageWindowV2(messages = listOf(testChatMessage(id = "m3", own = true))),
            ),
            deleteResult = Result.failure(IllegalStateException("403")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.RequestDelete("m3"))
        store.dispatch(ChatConversationEventV2.ConfirmDelete)
        advanceUntilIdle()

        assertEquals(listOf("m3"), dependencies.deletes)
        assertFalse(store.state.value.message("m3")?.deleted == true)
        assertFalse(store.state.value.deleting)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun draftRestoreUsesTheServerDraftOnStart() = runTest {
        val dependencies = FakeChatConversationDependencies(
            draftResult = Result.success(
                ChatDraftSnapshotV2(message = "服务器草稿", threadId = "t1"),
            ),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        assertEquals("服务器草稿", store.state.value.composer.text)
        assertEquals("t1", store.state.value.composer.threadId)
        assertTrue(store.state.value.draftRestored)
        store.stop()
    }

    @Test
    fun sendingInAThreadClearsTheThreadDraftThatWasJustSent() = runTest {
        val dependencies = FakeChatConversationDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ReplyInThread("t1", "发布清单"))
        advanceUntilIdle()
        store.dispatch(ChatConversationEventV2.ComposerChanged("线程回复"))
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertEquals(
            ChatDraftSnapshotV2(message = "", threadId = "t1"),
            dependencies.savedDrafts.first(),
        )
        assertEquals("t1", dependencies.sent.single().threadId)
        store.stop()
    }

    @Test
    fun threadDraftIsRestoredWhenOpeningAThread() = runTest {
        val dependencies = FakeChatConversationDependencies()
        dependencies.threadDraftResult = Result.success(
            ChatDraftSnapshotV2(message = "线程草稿", threadId = "t1"),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ReplyInThread("t1", "发布清单"))
        advanceUntilIdle()

        assertEquals("t1", store.state.value.composer.threadId)
        assertEquals("线程草稿", store.state.value.composer.text)
        assertTrue(dependencies.draftCalls.contains("general" to "t1"))
        store.stop()
    }

    @Test
    fun notificationFailureRestoresThePreviousLevel() = runTest {
        val dependencies = FakeChatConversationDependencies(
            levelResult = Result.failure(IllegalStateException("无权限")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(
            ChatConversationEventV2.SetNotificationLevel(ChatNotificationLevelV2.Muted),
        )
        advanceUntilIdle()

        assertEquals(listOf(ChatNotificationLevelV2.Muted), dependencies.levels)
        assertEquals(ChatNotificationLevelV2.Normal, store.state.value.notificationLevel)
        assertNotNull(store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun pickedAttachmentUploadsAndSendsItsServerId() = runTest {
        val dependencies = FakeChatConversationDependencies(supportsAttachments = true)
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.PickAttachment)
        advanceUntilIdle()

        assertEquals(listOf("diagram.png"), dependencies.uploads)
        assertEquals(listOf(Unit), dependencies.picked)
        val attachment = store.state.value.composer.attachments.single()
        assertEquals("77", attachment.uploadId)
        assertFalse(attachment.uploading)

        store.dispatch(ChatConversationEventV2.ComposerChanged("看图"))
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertEquals(listOf("77"), dependencies.sent.single().uploadIds)
        store.stop()
    }

    @Test
    fun failedUploadNeverSendsAMessage() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAttachments = true,
            uploadResult = Result.failure(IllegalStateException("服务器拒绝该文件")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.PickAttachment)
        advanceUntilIdle()
        store.dispatch(ChatConversationEventV2.Send)
        advanceUntilIdle()

        assertTrue(dependencies.sent.isEmpty(), "no message may be sent after a failed upload")
        assertTrue(store.state.value.messages.none { it.pending })
        assertEquals("服务器拒绝该文件", store.state.value.composer.attachments.single().failed)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun typingPresenceUsesTheServerAndIsClearedOnStop() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsTypingPresence = true,
            typingResult = Result.success(listOf("alice")),
        )
        val store = createStore(dependencies, this)
        store.start()
        runCurrent()

        advanceTimeBy(TypingPollMsV2 + 1)
        runCurrent()

        assertTrue(dependencies.typingPolls.isNotEmpty())
        assertEquals(listOf("alice"), store.state.value.typingUsers)

        store.dispatch(ChatConversationEventV2.ComposerChanged("你好"))
        runCurrent()
        assertEquals(true, dependencies.typingSends.last().third)

        store.stop()
        runCurrent()
        assertEquals(false, dependencies.typingSends.last().third)
    }
    @Test
    fun openingAThreadCallsTheThreadReadAndMessageEndpoints() = runTest {
        val dependencies = FakeChatConversationDependencies(
            threadMessageResult = Result.success(
                ChatMessageWindowV2(messages = listOf(testChatMessage(id = "m-thread"))),
            ),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.OpenThread("t1"))
        advanceUntilIdle()

        assertEquals(listOf("general" to "t1"), dependencies.threadMessageCalls)
        assertEquals(listOf("general" to "t1"), dependencies.threadReads)
        assertEquals(listOf("m-thread"), store.state.value.threadDetail.messages.map { it.id })
        assertTrue(store.state.value.threadDetail.isRead("t1"))
        store.stop()
    }

    @Test
    fun aThreadReadFailureSurfacesInsteadOfShowingRead() = runTest {
        val dependencies = FakeChatConversationDependencies(
            threadReadResult = Result.failure(
                IllegalStateException("HTTP 403: 无权标记该线程已读"),
            ),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.OpenThread("t1"))
        advanceUntilIdle()

        assertFalse(store.state.value.threadDetail.isRead("t1"))
        assertEquals("HTTP 403: 无权标记该线程已读", store.state.value.threadDetail.readError)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun bookmarkUsesTheServerIdAndAFailureKeepsTheOldState() = runTest {
        val dependencies = FakeChatConversationDependencies(bookmarkResult = Result.success("b9"))
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.ToggleBookmark("m1"))
        advanceUntilIdle()

        assertEquals(listOf("m1"), dependencies.bookmarkCalls)
        val saved = store.state.value.messages.first { it.id == "m1" }
        assertTrue(saved.bookmarked)
        assertEquals("b9", saved.bookmarkId)

        dependencies.unbookmarkResult = Result.failure(
            IllegalStateException("HTTP 403: 不允许取消收藏"),
        )
        store.dispatch(ChatConversationEventV2.ToggleBookmark("m1"))
        advanceUntilIdle()

        val stillSaved = store.state.value.messages.first { it.id == "m1" }
        assertTrue(stillSaved.bookmarked, "a failed unbookmark must not flip the saved state")
        assertTrue(store.state.value.bannerIsError)
        assertTrue(store.state.value.bannerMessage.orEmpty().contains("HTTP 403"))
        store.stop()
    }

    @Test
    fun flaggingSubmitsTheSelectedServerReason() = runTest {
        val dependencies = FakeChatConversationDependencies(
            window = Result.success(
                ChatMessageWindowV2(
                    messages = listOf(
                        testChatMessage(id = "m1", availableFlagKeys = listOf("spam")),
                    ),
                ),
            ),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.OpenFlag("m1"))
        advanceUntilIdle()
        store.dispatch(ChatConversationEventV2.FlagReasonSelected(4))
        store.dispatch(ChatConversationEventV2.FlagNoteChanged("广告"))
        store.dispatch(ChatConversationEventV2.SubmitFlag)
        advanceUntilIdle()

        assertEquals(
            listOf<Triple<String, Int, String?>>(Triple("m1", 4, "广告")),
            dependencies.flags,
        )
        assertTrue(store.state.value.messages.first { it.id == "m1" }.flagged)
        assertNull(store.state.value.flagDialog.messageId)
        store.stop()
    }

    /**
     * The banner is the verdict of the clipboard, not of the click: 「已复制消息」 only
     * after the port accepted the text, and the platform's own message otherwise.
     */
    @Test
    fun copyingAMessageIsClaimedOnlyAfterTheClipboardTookIt() = runTest {
        val dependencies = FakeChatConversationDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.CopyMessage("m1"))
        advanceUntilIdle()

        assertEquals(listOf("早上好"), dependencies.copied)
        assertEquals("已复制消息", store.state.value.bannerMessage)
        assertFalse(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun aFailedCopyReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val dependencies = FakeChatConversationDependencies(
            copyResult = Result.failure(IllegalStateException("剪贴板被占用")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.CopyMessage("m1"))
        advanceUntilIdle()

        assertEquals("复制失败：剪贴板被占用", store.state.value.bannerMessage)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }

    @Test
    fun copyingTheSummaryUsesItsOwnVerdictBanner() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAiSummary = true,
            summaryResult = Result.success("总结正文"),
        )
        val store = ChatConversationStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = ChatConversationStateV2(
                sourceId = "discourse",
                channelId = "general",
                sourceName = "Discourse",
                aiSummarySupported = true,
            ),
        )
        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.CopySummary)
        advanceUntilIdle()

        assertEquals(listOf("总结正文"), dependencies.copied)
        assertEquals("已复制总结", store.state.value.bannerMessage)
        store.stop()
    }

    @Test
    fun aFailedSummaryCopyNeverClaimsItWasCopied() = runTest {
        val dependencies = FakeChatConversationDependencies(
            supportsAiSummary = true,
            summaryResult = Result.success("总结正文"),
            copyResult = Result.failure(IllegalStateException("剪贴板被占用")),
        )
        val store = ChatConversationStoreV2(
            dependencies = dependencies,
            scope = this,
            initialState = ChatConversationStateV2(
                sourceId = "discourse",
                channelId = "general",
                sourceName = "Discourse",
                aiSummarySupported = true,
            ),
        )
        store.dispatch(ChatConversationEventV2.GenerateSummary)
        advanceUntilIdle()

        store.dispatch(ChatConversationEventV2.CopySummary)
        advanceUntilIdle()

        assertEquals("复制失败：剪贴板被占用", store.state.value.bannerMessage)
        assertTrue(store.state.value.bannerIsError)
        store.stop()
    }
}
