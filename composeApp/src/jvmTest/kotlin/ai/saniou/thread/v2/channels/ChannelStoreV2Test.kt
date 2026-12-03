package ai.saniou.thread.v2.channels

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** I/O coverage for the forum-detail effect; the reducer owns every decision. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChannelStoreV2Test {

    private val supportedSource = testChannelSource.copy(supportsForumDetail = true)

    @Test
    fun openingTheDetailSheetReadsAndStoresTheConnectorPayload() = runTest {
        val dependencies = FakeChannelDependencies(
            source = supportedSource,
            forumDetails = mapOf("2" to testForumDetail),
        )
        val store = ChannelStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChannelEventV2.SelectChannel("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.OpenChannelDetail("2"))
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "2"), dependencies.detailRequests)
        assertEquals(ChannelDetailPhaseV2.Ready, store.state.value.detailPhase)
        assertEquals("技术吧", store.state.value.detail?.title)
        assertEquals(2, store.state.value.detail?.members?.size)
        store.stop()
    }

    @Test
    fun aFailedReadBecomesAnErrorAndRetryReadsAgain() = runTest {
        val dependencies = FakeChannelDependencies(source = supportedSource)
        dependencies.forumDetailResult = Result.failure(IllegalStateException("吧资料读取失败"))
        val store = ChannelStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEventV2.OpenChannelDetail("2"))
        advanceUntilIdle()
        assertEquals(ChannelDetailPhaseV2.Error, store.state.value.detailPhase)
        assertEquals("吧资料读取失败", store.state.value.detailError)

        dependencies.forumDetailResult = Result.success(testForumDetail)
        store.dispatch(ChannelEventV2.RetryChannelDetail)
        advanceUntilIdle()

        assertEquals(2, dependencies.detailRequests.size)
        assertEquals(ChannelDetailPhaseV2.Ready, store.state.value.detailPhase)
        assertEquals("技术吧", store.state.value.detail?.title)
        store.stop()
    }

    @Test
    fun closingTheSheetCancelsAnInFlightRead() = runTest {
        val inner = FakeChannelDependencies(source = supportedSource)
        val gated = GatedDetailDependencies(inner)
        val store = ChannelStoreV2(gated, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEventV2.OpenChannelDetail("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.CloseChannelDetail)
        advanceUntilIdle()
        gated.gate("2").complete(Result.success(testForumDetail))
        advanceUntilIdle()

        assertNull(store.state.value.detailChannelId)
        assertNull(store.state.value.detail)
        assertEquals(ChannelDetailPhaseV2.Idle, store.state.value.detailPhase)
        store.stop()
    }

    @Test
    fun aSlowResponseForThePreviousChannelCannotOverwriteTheNewOne() = runTest {
        val inner = FakeChannelDependencies(source = supportedSource)
        val gated = GatedDetailDependencies(inner)
        val store = ChannelStoreV2(gated, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEventV2.OpenChannelDetail("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.SelectChannel("1"))
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.OpenChannelDetail("1"))
        advanceUntilIdle()

        gated.gate("2").complete(
            Result.success(testForumDetail.copy(channelId = "2", displayName = "旧板块")),
        )
        advanceUntilIdle()
        assertEquals("1", store.state.value.detailChannelId)
        assertNull(store.state.value.detail)

        gated.gate("1").complete(
            Result.success(testForumDetail.copy(channelId = "1", displayName = "综合吧")),
        )
        advanceUntilIdle()
        assertEquals("综合吧", store.state.value.detail?.title)
        store.stop()
    }

    @Test
    fun aHotThreadOpensThroughTheExistingThreadPort() = runTest {
        val dependencies = FakeChannelDependencies(
            source = supportedSource,
            forumDetails = mapOf("2" to testForumDetail),
        )
        val store = ChannelStoreV2(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.SelectChannel("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEventV2.OpenChannelDetail("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEventV2.OpenChannelDetailThread("hot1"))
        advanceUntilIdle()

        assertEquals(listOf("hot1"), dependencies.openedThreads.map { it.topicId })
        assertTrue(store.state.value.isDetailOpen)
        store.stop()
    }
}

/** Wraps the fixture port so a test can hold a detail read open. */
private class GatedDetailDependencies(
    private val inner: FakeChannelDependencies,
) : ChannelDependenciesV2 by inner {
    private val gates = mutableMapOf<String, CompletableDeferred<Result<ChannelDetailV2?>>>()

    fun gate(channelId: String): CompletableDeferred<Result<ChannelDetailV2?>> =
        gates.getOrPut(channelId) { CompletableDeferred() }

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetailV2?> = gate(channelId).await()
}