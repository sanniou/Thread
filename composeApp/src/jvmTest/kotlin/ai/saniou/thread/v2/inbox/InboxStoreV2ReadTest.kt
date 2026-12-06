package ai.saniou.thread.v2.inbox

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
}

private class FakeReadDependencies(
    var markReadFailure: Throwable? = null,
    notice: InboxNoticeV2? = null,
) : InboxDependenciesV2 {
    val markReadCalls = mutableListOf<Pair<String, String>>()
    val retriedFailures = mutableListOf<InboxServerReadFailureV2>()
    val noticeReadIds = mutableListOf<String>()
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

    override suspend fun markAllRead(filter: InboxFilterKindV2): Result<Unit> = Result.success(Unit)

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

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean): Result<Unit> =
        Result.success(Unit)
}
