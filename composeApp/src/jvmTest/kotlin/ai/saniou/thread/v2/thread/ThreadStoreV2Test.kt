package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import ai.saniou.thread.v2.preview.previewThreadState
import kotlinx.coroutines.CoroutineScope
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

/**
 * Reply-draft lifecycle of the thread store: restore on start, 800 ms debounce,
 * clear after a successful send, keep on failure, attachment pick/remove and the
 * attachment carried into the reply. Uses an in-memory port, no database.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThreadStoreV2Test {

    private class FakeThreadDependencies(
        var storedDraft: String? = null,
        var sendResult: Result<ThreadPostV2?> = Result.success(null),
        var pickerResult: PostAttachment? = null,
        var pickerFailure: Throwable? = null,
        var saveFailure: Throwable? = null,
        var editResult: Result<Unit> = Result.success(Unit),
    ) : ThreadDependenciesV2 {
        val savedDrafts = mutableListOf<Pair<String, String>>()
        val discarded = mutableListOf<String>()
        val sent = mutableListOf<ReplyDraftV2>()
        val draftLoads = mutableListOf<String>()
        val edits = mutableListOf<Triple<String, String, String>>()
        var pickCalls: Int = 0
        var loadCalls: Int = 0

        override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> {
            loadCalls += 1
            return Result.success(
                ThreadPageDataV2(
                    header = previewHeader(PreviewTiebaCapabilities),
                    capabilities = PreviewTiebaCapabilities,
                    posts = previewPosts(),
                ),
            )
        }

        override suspend fun loadDraft(topicId: String): String? {
            draftLoads += topicId
            return storedDraft
        }

        override suspend fun saveDraft(topicId: String, text: String) {
            saveFailure?.let { throw it }
            savedDrafts += topicId to text
        }

        override suspend fun discardDraft(topicId: String) {
            discarded += topicId
            storedDraft = null
        }

        override suspend fun sendReply(draft: ReplyDraftV2): Result<ThreadPostV2?> {
            sent += draft
            return sendResult
        }

        override suspend fun editPost(
            topicId: String,
            postId: String,
            text: String,
        ): Result<Unit> {
            edits += Triple(topicId, postId, text)
            return editResult
        }

        override suspend fun pickAttachment(): PostAttachment? {
            pickCalls += 1
            pickerFailure?.let { throw it }
            return pickerResult
        }
    }

    private fun createStore(
        dependencies: ThreadDependenciesV2,
        scope: CoroutineScope,
        initialState: ThreadStateV2 = previewThreadState().copy(
            phase = ThreadPhaseV2.Loading,
            posts = emptyList(),
            composer = ComposerStateV2(),
        ),
    ): ThreadStoreV2 = ThreadStoreV2(
        dependencies = dependencies,
        scope = scope,
        initialState = initialState,
    )

    @Test
    fun startLoadsTheStoredDraftAndTheFirstPage() = runTest {
        val dependencies = FakeThreadDependencies(storedDraft = "上次没发出去")
        val store = createStore(dependencies, this)

        store.start()
        advanceUntilIdle()

        assertEquals(listOf(previewThreadState().header!!.topicId), dependencies.draftLoads)
        assertEquals(1, dependencies.loadCalls)
        assertEquals("上次没发出去", store.state.value.composer.text)
        assertEquals(DraftStatusV2.Saved, store.state.value.composer.draftStatus)
        store.stop()
    }

    @Test
    fun aStoredDraftNeverOverwritesTextAlreadyInTheComposer() = runTest {
        val dependencies = FakeThreadDependencies(storedDraft = "旧草稿")
        val store = createStore(
            dependencies = dependencies,
            scope = this,
            initialState = previewThreadState().copy(
                phase = ThreadPhaseV2.Loading,
                posts = emptyList(),
                composer = ComposerStateV2(expanded = true, text = "我正在写"),
            ),
        )

        store.start()
        advanceUntilIdle()

        assertEquals("我正在写", store.state.value.composer.text)
        store.stop()
    }

    @Test
    fun typingIsSavedAfterTheDebounce() = runTest {
        val dependencies = FakeThreadDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.DraftChanged("你好"))
        advanceTimeBy(700)
        runCurrent()
        assertTrue(dependencies.savedDrafts.isEmpty())

        advanceTimeBy(100)
        runCurrent()
        assertEquals(
            listOf(previewThreadState().header!!.topicId to "你好"),
            dependencies.savedDrafts,
        )
        assertEquals(DraftStatusV2.Saved, store.state.value.composer.draftStatus)
        store.stop()
    }

    @Test
    fun aDraftSaveFailureIsShownInTheComposer() = runTest {
        val dependencies = FakeThreadDependencies(saveFailure = IllegalStateException("磁盘已满"))
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.DraftChanged("你好"))
        advanceTimeBy(800)
        runCurrent()

        assertEquals(DraftStatusV2.Failed, store.state.value.composer.draftStatus)
        assertEquals("你好", store.state.value.composer.text)
        store.stop()
    }

    @Test
    fun aSuccessfulSendClearsTheDraftAndCancelsThePendingSave() = runTest {
        val dependencies = FakeThreadDependencies()
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.DraftChanged("已发出"))
        store.dispatch(ThreadEventV2.SendReply)
        advanceUntilIdle()

        assertEquals("已发出", dependencies.sent.single().text)
        assertEquals("", store.state.value.composer.text)
        assertTrue(dependencies.discarded.contains(previewThreadState().header!!.topicId))
        // The pending debounced save was cancelled by the discard.
        advanceTimeBy(800)
        runCurrent()
        assertTrue(dependencies.savedDrafts.isEmpty())
        store.stop()
    }

    @Test
    fun aFailedSendKeepsTheTextAndTheDraft() = runTest {
        val dependencies = FakeThreadDependencies(
            sendResult = Result.failure(IllegalStateException("网络超时")),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.DraftChanged("发不出去"))
        store.dispatch(ThreadEventV2.SendReply)
        advanceUntilIdle()

        assertEquals("发不出去", store.state.value.composer.text)
        assertEquals("网络超时", store.state.value.composer.error)
        advanceTimeBy(800)
        runCurrent()
        assertEquals("发不出去", dependencies.savedDrafts.last().second)
        store.stop()
    }

    @Test
    fun anAttachmentPickedThroughThePortTravelsWithTheReply() = runTest {
        val attachment = PostAttachment("pic.png", byteArrayOf(1, 2), "image/png")
        val dependencies = FakeThreadDependencies(pickerResult = attachment)
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.OpenAttachments)
        advanceUntilIdle()
        assertEquals(attachment, store.state.value.composer.attachment)
        assertEquals(1, dependencies.pickCalls)
        assertNotNull(store.state.value.composer.attachmentLabel)

        store.dispatch(ThreadEventV2.SendReply)
        advanceUntilIdle()
        assertEquals(attachment, dependencies.sent.single().attachment)

        store.dispatch(ThreadEventV2.OpenAttachments)
        advanceUntilIdle()
        store.dispatch(ThreadEventV2.AttachmentRemoved(0))
        assertNull(store.state.value.composer.attachment)
        store.stop()
    }

    @Test
    fun aPickerFailureDoesNotAttachAnything() = runTest {
        val dependencies = FakeThreadDependencies(
            pickerFailure = IllegalStateException("文件过大"),
        )
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ThreadEventV2.OpenAttachments)
        advanceUntilIdle()

        assertNull(store.state.value.composer.attachment)
        assertFalse(store.state.value.composer.sending)
        store.stop()
    }

    @Test
    fun aSavedEditGoesThroughThePortAndReplacesTheRow() = runTest {
        val post = previewPosts()[1].copy(canEdit = true)
        val dependencies = FakeThreadDependencies()
        val store = createStore(
            dependencies = dependencies,
            scope = this,
            initialState = previewThreadState(PreviewDiscourseCapabilities).copy(
                phase = ThreadPhaseV2.Ready,
                posts = listOf(previewPosts()[0], post),
            ),
        )

        store.dispatch(ThreadEventV2.EditPost(post.id))
        store.dispatch(ThreadEventV2.DraftChanged("改过的正文"))
        store.dispatch(ThreadEventV2.SendReply)
        advanceUntilIdle()

        assertEquals(
            Triple(previewThreadState().header!!.topicId, post.id, "改过的正文"),
            dependencies.edits.single(),
        )
        assertEquals("改过的正文", store.state.value.post(post.id)!!.body)
        assertTrue(store.state.value.post(post.id)!!.edited)
        assertNull(store.state.value.composer.editingPostId)
        assertTrue(dependencies.savedDrafts.isEmpty(), "an edit is not a reply draft")
        store.stop()
    }

    @Test
    fun aRejectedEditKeepsTheDraftAndShowsTheServerMessage() = runTest {
        val post = previewPosts()[1].copy(canEdit = true)
        val dependencies = FakeThreadDependencies(
            editResult = Result.failure(IllegalStateException("您不能编辑该帖子的作者")),
        )
        val store = createStore(
            dependencies = dependencies,
            scope = this,
            initialState = previewThreadState(PreviewDiscourseCapabilities).copy(
                phase = ThreadPhaseV2.Ready,
                posts = listOf(previewPosts()[0], post),
            ),
        )

        store.dispatch(ThreadEventV2.EditPost(post.id))
        store.dispatch(ThreadEventV2.DraftChanged("改过的正文"))
        store.dispatch(ThreadEventV2.SendReply)
        advanceUntilIdle()

        assertEquals("您不能编辑该帖子的作者", store.state.value.composer.error)
        assertEquals("改过的正文", store.state.value.composer.text)
        assertEquals(post.id, store.state.value.composer.editingPostId)
        assertEquals(post.body, store.state.value.post(post.id)!!.body)
        store.stop()
    }
}
