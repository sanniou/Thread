package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.v2.inboxItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The local row keeps its optimistic read when only the source server failed, and
 * the retry hits the server half again. The notice banner is fed by the same store.
 */
class InboxStoreV2ReadTest {

    @Test
    fun serverReadFailureKeepsTheReadAndCanBeRetried() = runTest {
        val failure = InboxServerReadFailureV2(
            sourceId = "nmb",
            sourceName = "A岛",
            message = "服务器超时",
            notificationId = "9001",
        )
        val dependencies = FakeReadDependencies(
            markReadFailure = InboxServerReadException(listOf(failure)),
        )
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.ItemClicked("n1"))
        runCurrent()

        // Local row stays read and the server failure is visible inline.
        assertTrue(store.state.value.item("n1")!!.read)
        assertEquals(listOf(failure), store.state.value.serverReadFailures)
        assertEquals(listOf("n1" to "nmb"), dependencies.markReadCalls)

        dependencies.markReadFailure = null
        store.dispatch(InboxEventV2.RetryServerRead(failure))
        runCurrent()

        assertTrue(store.state.value.serverReadFailures.isEmpty())
        assertTrue(store.state.value.retryingServerReadSourceIds.isEmpty())
        assertEquals(listOf(failure), dependencies.retriedFailures)

        store.stop()
    }

    @Test
    fun aPlainLocalWriteFailureStillRollsTheRowBack() = runTest {
        val dependencies = FakeReadDependencies(
            markReadFailure = IllegalStateException("磁盘只读"),
        )
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.MarkRead("n1"))
        runCurrent()

        assertTrue(!store.state.value.item("n1")!!.read)
        assertTrue(store.state.value.serverReadFailures.isEmpty())
        store.stop()
    }

    /**
     * D6: the rollback used to be silent.
     *
     * The reducer has always emitted [InboxEffectV2.Notify] with the reason and rolled the row
     * back, but the store dropped the effect, so the reader saw a checkbox jump back with no
     * explanation. The toast host is the shell's own queue, so this asserts the exact text the
     * user reads.
     */
    @Test
    fun aFailedReadRollbackTellsTheReaderWhy() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeReadDependencies(
            markReadFailure = IllegalStateException("磁盘只读"),
        )
        val store = InboxStoreV2(dependencies, backgroundScope, toastHost = toast)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.MarkRead("n1"))
        runCurrent()

        assertTrue(!store.state.value.item("n1")!!.read, "the row is still rolled back")
        val message = toast.toasts.singleOrNull()?.message
        assertNotNull(message, "the rollback must reach the reader")
        assertTrue(message.contains("磁盘只读"), message)
        store.stop()
    }

    /** A host without a toast queue (tests, previews) must stay a no-op, never a crash. */
    @Test
    fun aMissingToastHostIsANoOp() = runTest {
        val dependencies = FakeReadDependencies(
            markReadFailure = IllegalStateException("磁盘只读"),
        )
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.MarkRead("n1"))
        runCurrent()

        assertTrue(!store.state.value.item("n1")!!.read)
        store.stop()
    }

    /** The bulk read failure notice takes the same path as the single-row one. */
    @Test
    fun aFailedMarkAllReadTellsTheReaderWhy() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeReadDependencies(
            markAllReadFailure = IllegalStateException("服务器拒绝了全部已读"),
        )
        val store = InboxStoreV2(dependencies, backgroundScope, toastHost = toast)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.MarkAllRead)
        runCurrent()

        val message = toast.toasts.singleOrNull()?.message
        assertNotNull(message)
        assertTrue(message.contains("服务器拒绝了全部已读"), message)
        store.stop()
    }

    @Test
    fun theNoticeFlowLandsInStateAndDismissWritesThrough() = runTest {
        val notice = InboxNoticeV2(
            id = "notice-1",
            content = "公告内容",
            timeLabel = "1 小时前",
            enabled = true,
            read = false,
        )
        val dependencies = FakeReadDependencies(notice = notice)
        val store = InboxStoreV2(dependencies, backgroundScope)

        store.start()
        runCurrent()
        assertEquals(notice, store.state.value.visibleNotice)

        store.dispatch(InboxEventV2.DismissNotice)
        runCurrent()
        assertEquals(listOf("notice-1"), dependencies.noticeReadIds)
        assertNull(store.state.value.visibleNotice)
        store.stop()
    }

    /**
     * 「已复制链接」 is the clipboard's verdict, not the click's.
     *
     * The reducer used to emit CopyLink and the success notice together, so the toast
     * appeared even when the platform clipboard refused the text. The store now owns
     * that message and reports the platform's own failure instead.
     */
    @Test
    fun aLandedCopyTellsTheReaderTheLinkIsCopied() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeReadDependencies()
        val store = InboxStoreV2(dependencies, backgroundScope, toastHost = toast)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.ItemClicked("n1"))
        store.dispatch(InboxEventV2.CopyLink)
        runCurrent()

        assertEquals(listOf("https://nmb.example/t/42"), dependencies.copiedLinks)
        assertEquals("已复制链接", toast.toasts.singleOrNull()?.message)
        store.stop()
    }

    @Test
    fun aFailedCopyReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeReadDependencies(
            copyResult = Result.failure(IllegalStateException("剪贴板被占用")),
        )
        val store = InboxStoreV2(dependencies, backgroundScope, toastHost = toast)

        store.start()
        runCurrent()
        store.dispatch(InboxEventV2.ItemClicked("n1"))
        store.dispatch(InboxEventV2.CopyLink)
        runCurrent()

        assertTrue(toast.toasts.none { it.message == "已复制链接" })
        val message = toast.toasts.singleOrNull()?.message
        assertNotNull(message, "the failure must reach the reader")
        assertTrue(message.contains("剪贴板被占用"), message)
        store.stop()
    }
}

private class FakeReadDependencies(
    var markReadFailure: Throwable? = null,
    var markAllReadFailure: Throwable? = null,
    var copyResult: Result<Unit> = Result.success(Unit),
    notice: InboxNoticeV2? = null,
) : InboxDependenciesV2 {
    val markReadCalls = mutableListOf<Pair<String, String>>()
    val retriedFailures = mutableListOf<InboxServerReadFailureV2>()
    val noticeReadIds = mutableListOf<String>()
    val copiedLinks = mutableListOf<String>()
    private val noticeState = MutableStateFlow(notice)

    override val notice: InboxNoticePortV2? = object : InboxNoticePortV2 {
        override fun observe(): Flow<InboxNoticeV2?> = noticeState.asStateFlow()

        override suspend fun markRead(id: String): Result<Unit> {
            noticeReadIds += id
            noticeState.value = null
            return Result.success(Unit)
        }
    }

    override suspend fun loadPage(
        filter: InboxFilterKindV2,
        anchor: PageAnchor,
        limit: Int,
    ): Result<InboxPageDataV2> = Result.success(
        InboxPageDataV2(
            items = listOf(
                inboxItem(
                    id = "n1",
                    kind = InboxKind.REPLY,
                    title = "回复",
                    timeLabel = "刚刚",
                    reference = ContentReference(
                        kind = ContentReferenceKind.TOPIC,
                        id = "42",
                        sourceId = "nmb",
                        canonicalUrl = "https://nmb.example/t/42",
                    ),
                    dayBucket = InboxDayBucketV2.Today,
                ),
            ),
            totalCount = 1,
            counts = InboxFilterCounts(all = 1, unread = 1),
        ),
    )

    override suspend fun counts(): Result<InboxFilterCounts> =
        Result.success(InboxFilterCounts(all = 1, unread = 1))

    override suspend fun markRead(id: String, sourceId: String): Result<Unit> {
        markReadCalls += id to sourceId
        return markReadFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> =
        markAllReadFailure?.let { Result.failure(it) } ?: Result.success(Unit)

    override suspend fun retryServerRead(
        failure: InboxServerReadFailureV2,
    ): Result<Unit> {
        retriedFailures += failure
        return Result.success(Unit)
    }

    override suspend fun delete(id: String): Result<Unit> = Result.success(Unit)

    override suspend fun restore(event: InboxEvent): Result<Unit> = Result.success(Unit)

    override suspend fun muteSources(): Result<List<InboxMuteSourceV2>> =
        Result.success(emptyList())

    override fun copyText(text: String): Result<Unit> {
        copiedLinks += text
        return copyResult
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
