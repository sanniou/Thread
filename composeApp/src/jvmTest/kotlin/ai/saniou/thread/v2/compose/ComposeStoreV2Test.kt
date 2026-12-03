package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Draft lifecycle of the Compose store against an in-memory `PostDraftRepository` stand-in:
 * restore-only-when-blank, debounced autosave, discard-after-submit, keep-on-failure,
 * attachment pick/remove and the flush before the route leaves.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposeStoreV2Test {

    private fun createStore(
        dependencies: FakeComposeDependencies,
        scope: CoroutineScope,
    ): ComposeStoreV2 = ComposeStoreV2(
        dependencies = dependencies,
        scope = scope,
        initialState = ComposeStateV2(selectedSourceId = "tieba"),
        initialChannelId = "1",
    )

    @Test
    fun startRestoresTheStoredDraftForTheSelectedChannel() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraftV2(body = "上次写了一半", title = "")
        }
        val store = createStore(dependencies, this)

        store.start()
        advanceUntilIdle()

        assertEquals("上次写了一半", store.state.value.body)
        assertEquals(ComposeDraftStatusV2.Saved, store.state.value.draftStatus)
        assertEquals(listOf("tieba" to "1"), dependencies.draftLoads)
        store.stop()
    }

    @Test
    fun aStoredDraftNeverClobbersTextTheReaderAlreadyTyped() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraftV2(body = "旧草稿")
        }
        val store = createStore(dependencies, this)

        store.dispatch(ComposeEventV2.BodyChanged("我正在写"))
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

        store.dispatch(ComposeEventV2.BodyChanged("正文"))
        advanceTimeBy(700)
        runCurrent()
        assertTrue(dependencies.draftSaves.isEmpty(), "the save must wait for the 800 ms debounce")

        advanceTimeBy(100)
        runCurrent()
        assertEquals("正文", dependencies.drafts["tieba:1"]?.body)
        assertEquals(ComposeDraftStatusV2.Saved, store.state.value.draftStatus)

        store.dispatch(ComposeEventV2.BodyChanged(""))
        advanceTimeBy(800)
        runCurrent()
        assertNull(dependencies.drafts["tieba:1"])
        assertEquals(ComposeDraftStatusV2.Untouched, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun backFlushesThePendingDraftBeforeTheRoutePops() = runTest {
        val dependencies = FakeComposeDependencies()
        val store = createStore(dependencies, this)
        val effects = mutableListOf<ComposeEffectV2>()
        val collector = launch { store.effects.collect { effects += it } }
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEventV2.BodyChanged("尾巴"))
        store.dispatch(ComposeEventV2.CancelRequested)
        store.dispatch(ComposeEventV2.DiscardConfirmed)
        advanceUntilIdle()

        assertEquals("尾巴", dependencies.drafts["tieba:1"]?.body)
        assertTrue(effects.any { it == ComposeEffectV2.Cancelled })
        collector.cancel()
        store.stop()
    }

    @Test
    fun aSuccessfulSubmitDiscardsTheStoredDraft() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:1"] = ComposeDraftV2(body = "旧草稿")
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEventV2.BodyChanged("要发布的正文"))
        store.dispatch(ComposeEventV2.Submit)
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

        store.dispatch(ComposeEventV2.BodyChanged("不能丢的正文"))
        advanceTimeBy(800)
        runCurrent()
        store.dispatch(ComposeEventV2.Submit)
        advanceUntilIdle()

        assertEquals("不能丢的正文", store.state.value.body)
        assertEquals("网络超时", store.state.value.error)
        assertEquals("不能丢的正文", dependencies.drafts["tieba:1"]?.body)
        assertEquals(ComposeDraftStatusV2.Unsaved, store.state.value.draftStatus)
        store.stop()
    }

    @Test
    fun aPickedAttachmentIsSavedAndCanBeRemoved() = runTest {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2, 3), "image/png")
        val dependencies = FakeComposeDependencies(pickerResult = attachment)
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEventV2.PickAttachment)
        advanceUntilIdle()
        assertEquals(attachment, store.state.value.attachment)
        assertEquals("photo.png", store.state.value.attachment?.fileName)
        assertEquals(1, dependencies.pickCalls)

        advanceTimeBy(800)
        runCurrent()
        assertEquals(attachment, dependencies.drafts["tieba:1"]?.attachment)

        store.dispatch(ComposeEventV2.AttachmentRemoved)
        advanceTimeBy(800)
        runCurrent()
        assertNull(store.state.value.attachment)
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

        store.dispatch(ComposeEventV2.PickAttachment)
        advanceUntilIdle()

        assertNull(store.state.value.attachment)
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

        store.dispatch(ComposeEventV2.BodyChanged("正文"))
        advanceTimeBy(800)
        runCurrent()

        assertEquals(ComposeDraftStatusV2.Error, store.state.value.draftStatus)
        assertEquals("磁盘已满", store.state.value.draftError)
        assertEquals("正文", store.state.value.body)
        store.stop()
    }

    @Test
    fun switchingChannelLoadsThatChannelsDraft() = runTest {
        val dependencies = FakeComposeDependencies().apply {
            drafts["tieba:2"] = ComposeDraftV2(body = "技术版的草稿")
        }
        val store = createStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ComposeEventV2.SelectChannel("2"))
        advanceUntilIdle()

        assertEquals("技术版的草稿", store.state.value.body)
        assertEquals(ComposeDraftStatusV2.Saved, store.state.value.draftStatus)
        store.stop()
    }
}
