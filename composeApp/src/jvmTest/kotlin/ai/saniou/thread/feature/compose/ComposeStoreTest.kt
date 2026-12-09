package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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

/**
 * Draft lifecycle of the Compose store against an in-memory `PostDraftRepository` stand-in:
 * restore-only-when-blank, debounced autosave, discard-after-submit, keep-on-failure,
 * attachment pick/remove and the flush before the route leaves.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposeStoreTest {

    private fun createStore(
        dependencies: FakeComposeDependencies,
        scope: CoroutineScope,
    ): ComposeStore = ComposeStore(
        dependencies = dependencies,
        scope = scope,
        initialState = ComposeState(selectedSourceId = "tieba"),
        initialChannelId = "1",
    )

    @Test
    fun startRestoresTheStoredDraftForTheSelectedChannel() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraft(body = "上次写了一半", title = "")
        }
        val store = createStore(dependencies, this)

        store.start()
        advanceUntilIdle()

        // The stored draft is offered, not applied: the form stays blank until restore.
        assertEquals("", store.state.value.body)
        assertEquals(ComposeDraftDecision.Pending, store.state.value.draftDecision)
        assertEquals(listOf("tieba" to "1"), dependencies.draftLoads)

        store.dispatch(ComposeEvent.DraftRestoreAccepted)
        advanceUntilIdle()
        assertEquals("上次写了一半", store.state.value.body)
        assertEquals(ComposeDraftStatus.Saved, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun aStoredDraftNeverClobbersTextTheReaderAlreadyTyped() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraft(body = "旧草稿")
        }
        val store = createStore(dependencies, this)

        store.dispatch(ComposeEvent.BodyChanged("我正在写"))
        store.start()
        advanceUntilIdle()

        assertEquals("我正在写", store.state.value.body)
        store.stop()
    }

    @Test
    fun editsAutosaveAfterTheDebounceAndAnEmptiedFormDiscards() = runTest {
        val dependencies = FakeComposeDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("正文"))
        advanceTimeBy(700)
        runCurrent()
        assertTrue(dependencies.draftSaves.isEmpty(), "the save must wait for the 800 ms debounce")

        advanceTimeBy(100)
        runCurrent()
        assertEquals("正文", dependencies.drafts["tieba:1"]?.body)
        assertEquals(ComposeDraftStatus.Saved, store.state.value.draftStatus)

        store.dispatch(ComposeEvent.BodyChanged(""))
        advanceTimeBy(800)
        runCurrent()
        assertNull(dependencies.drafts["tieba:1"])
        assertEquals(ComposeDraftStatus.Untouched, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun backFlushesThePendingDraftBeforeTheRoutePops() = runTest {
        val dependencies = FakeComposeDependencies()
        val store = createStore(dependencies, this)
        val effects = mutableListOf<ComposeEffect>()
        val collector = launch { store.effects.collect { effects += it } }
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("尾巴"))
        store.dispatch(ComposeEvent.CancelRequested)
        store.dispatch(ComposeEvent.DiscardConfirmed)
        advanceUntilIdle()

        assertEquals("尾巴", dependencies.drafts["tieba:1"]?.body)
        assertTrue(effects.any { it == ComposeEffect.Cancelled })
        collector.cancel()
        store.stop()
    }

    @Test
    fun aSuccessfulSubmitDiscardsTheStoredDraft() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraft(body = "旧草稿")
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("要发布的正文"))
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        assertNotNull(store.state.value.success)
        assertNull(dependencies.drafts["tieba:1"])
        assertTrue(dependencies.draftDiscards.contains("tieba" to "1"))
        store.stop()
    }

    @Test
    fun aFailedSubmitKeepsTheDraftAndEveryCharacter() = runTest {
        val dependencies = FakeComposeDependencies(
            submitResult = Result.failure(IllegalStateException("网络超时")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("不能丢的正文"))
        advanceTimeBy(800)
        runCurrent()
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        assertEquals("不能丢的正文", store.state.value.body)
        assertEquals("网络超时", store.state.value.error)
        assertEquals("不能丢的正文", dependencies.drafts["tieba:1"]?.body)
        assertEquals(ComposeDraftStatus.Unsaved, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun aPickedAttachmentIsSavedAndCanBeRemoved() = runTest {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2, 3), "image/png")
        val dependencies = FakeComposeDependencies(pickerResult = attachment)
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.PickAttachment)
        advanceUntilIdle()
        assertEquals(listOf(attachment), store.state.value.attachments.map { it.attachment })
        assertEquals("photo.png", store.state.value.attachments.single().attachment.fileName)
        assertEquals(1, dependencies.pickCalls)

        advanceTimeBy(800)
        runCurrent()
        assertEquals(
            listOf(attachment),
            dependencies.drafts["tieba:1"]?.attachments,
        )

        store.dispatch(ComposeEvent.AttachmentRemoved(0))
        advanceTimeBy(800)
        runCurrent()
        assertTrue(store.state.value.attachments.isEmpty())
        assertNull(dependencies.drafts["tieba:1"])
        store.stop()
    }

    @Test
    fun aPickerFailureIsReportedWithoutAnAttachment() = runTest {
        val dependencies = FakeComposeDependencies(
            pickerFailure = IllegalStateException("文件过大"),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.PickAttachment)
        advanceUntilIdle()

        assertTrue(store.state.value.attachments.isEmpty())
        assertEquals("文件过大", store.state.value.error)
        store.stop()
    }

    @Test
    fun aDraftSaveFailureIsSurfacedAsAnErrorStatus() = runTest {
        val dependencies = FakeComposeDependencies(
            saveDraftFailure = IllegalStateException("磁盘已满"),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("正文"))
        advanceTimeBy(800)
        runCurrent()

        assertEquals(ComposeDraftStatus.Error, store.state.value.draftStatus)
        assertEquals("磁盘已满", store.state.value.draftError)
        assertEquals("正文", store.state.value.body)
        store.stop()
    }

    @Test
    fun switchingChannelLoadsThatChannelsDraft() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:2"] = ComposeDraft(body = "技术版的草稿")
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.SelectChannel("2"))
        advanceUntilIdle()

        // A stored draft is offered, never applied silently; the user restores it.
        assertEquals("", store.state.value.body)
        assertEquals(ComposeDraftDecision.Pending, store.state.value.draftDecision)
        store.dispatch(ComposeEvent.DraftRestoreAccepted)
        advanceUntilIdle()

        assertEquals("技术版的草稿", store.state.value.body)
        assertEquals(ComposeDraftStatus.Saved, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun realUploadProgressReachesTheComposerAndSubmitWaitsForIt() = runTest {
        val gate = CompletableDeferred<Unit>()
        val attachment = PostAttachment("photo.png", ByteArray(100) { 1 }, "image/png")
        val dependencies = FakeComposeDependencies().apply {
            submitGate = gate
            uploadProgress = listOf(
                UploadProgress(uploadedBytes = 0, totalBytes = 100),
                UploadProgress(uploadedBytes = 50, totalBytes = 100),
            )
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.AttachmentPicked(attachment))
        store.dispatch(ComposeEvent.BodyChanged("正文"))
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        val uploading = store.state.value
        assertTrue(uploading.uploading)
        assertEquals(0.5f, uploading.uploadFraction)
        assertEquals("上传中 50%", uploading.uploadLabel)
        assertFalse(uploading.canSubmit, "submit must stay disabled while the upload runs")
        assertEquals(1, dependencies.submitCalls.size)

        gate.complete(Unit)
        advanceUntilIdle()

        val done = store.state.value
        assertFalse(done.uploading)
        assertNull(done.uploadFraction)
        assertNotNull(done.success)
        store.stop()
    }

    @Test
    fun aTransportWithoutProgressKeepsAnIndeterminateUploadUntilSubmitSettles() = runTest {
        val gate = CompletableDeferred<Unit>()
        val attachment = PostAttachment("photo.png", ByteArray(10) { 1 }, "image/png")
        val dependencies = FakeComposeDependencies().apply { submitGate = gate }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.AttachmentPicked(attachment))
        store.dispatch(ComposeEvent.BodyChanged("正文"))
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        assertTrue(store.state.value.uploading)
        assertNull(store.state.value.uploadFraction)
        assertEquals("上传中…", store.state.value.uploadLabel)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(store.state.value.uploading)
        store.stop()
    }

    @Test
    fun thePollTravelsIntoTheSubmitAndTheDraft() = runTest {
        val dependencies = FakeComposeDependencies()
        val store = ComposeStore(
            dependencies = dependencies,
            scope = this,
            initialState = ComposeState(selectedSourceId = "discourse"),
            initialChannelId = "1",
        )
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.TitleChanged("标题"))
        store.dispatch(ComposeEvent.BodyChanged("正文"))
        store.dispatch(ComposeEvent.TogglePoll)
        store.dispatch(ComposeEvent.PollQuestionChanged("先做哪个？"))
        store.dispatch(ComposeEvent.PollOptionChanged(0, "A"))
        store.dispatch(ComposeEvent.PollOptionChanged(1, "B"))
        store.dispatch(ComposeEvent.PollMultipleChoiceChanged(true))
        store.dispatch(ComposeEvent.PollDurationChanged(7))
        advanceTimeBy(800)
        runCurrent()

        assertEquals(
            ai.saniou.thread.domain.model.forum.PostPollDraft(
                "先做哪个？",
                listOf("A", "B"),
                multiple = true,
                durationDays = 7,
            ),
            dependencies.drafts["discourse:1"]?.poll,
        )

        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        val call = dependencies.submitCalls.single()
        assertEquals(listOf("A", "B"), call.poll?.options)
        assertNotNull(call.poll)
        assertEquals(true, call.poll?.multiple)
        assertEquals(7, call.poll?.durationDays)
        store.stop()
    }

    @Test
    fun anUnknownMentionBlocksTheSubmitBeforeAnythingIsSent() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            mentionValidation = Result.success(
                MentionValidation(supported = true, invalid = listOf("nobody")),
            )
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("你好 @sam 和 @nobody"))
        advanceTimeBy(800)
        runCurrent()
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        // Nothing reached the transport: the draft is still here and no post was created.
        assertEquals(1, dependencies.mentionCalls.size)
        assertEquals("你好 @sam 和 @nobody", dependencies.mentionCalls.single().second)
        assertTrue(dependencies.submitCalls.isEmpty(), "a rejected mention must not post")
        assertEquals("以下 @用户 不存在：nobody", store.state.value.error)
        assertFalse(store.state.value.submitting)
        assertEquals("你好 @sam 和 @nobody", store.state.value.body)
        assertEquals("你好 @sam 和 @nobody", dependencies.drafts["tieba:1"]?.body)
        store.stop()
    }

    @Test
    fun aSourceWithoutMentionValidationPostsWithoutAGate() = runTest {
        // The default fake answers `supported = false`, i.e. the source has no endpoint.
        val dependencies = FakeComposeDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("正文 @someone"))
        advanceTimeBy(800)
        runCurrent()
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        assertEquals(1, dependencies.submitCalls.size)
        assertNotNull(store.state.value.success)
        store.stop()
    }

    @Test
    fun aFailedMentionCheckReportsTheFailureInsteadOfPostingUnvalidated() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            mentionValidation = Result.failure(IllegalStateException("网络超时"))
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEvent.BodyChanged("正文 @sam"))
        advanceTimeBy(800)
        runCurrent()
        store.dispatch(ComposeEvent.Submit)
        advanceUntilIdle()

        assertTrue(dependencies.submitCalls.isEmpty(), "an unchecked draft must not post")
        assertEquals("@提及校验失败：网络超时", store.state.value.error)
        assertFalse(store.state.value.submitting)
        store.stop()
    }
}
