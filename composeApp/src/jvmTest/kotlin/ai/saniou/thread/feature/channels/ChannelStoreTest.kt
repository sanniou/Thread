package ai.saniou.thread.feature.channels

import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelTopicSort
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** I/O coverage for the forum-detail effect; the reducer owns every decision. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChannelStoreTest {

    private val supportedSource = testChannelSource.copy(supportsForumDetail = true)

    @Test
    fun openingTheDetailSheetReadsAndStoresTheConnectorPayload() = runTest {
        val dependencies = FakeChannelDependencies(
            source = supportedSource,
            forumDetails = mapOf("2" to testForumDetail),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEvent.OpenChannelDetail("2"))
        advanceUntilIdle()

        assertEquals(listOf("nmb" to "2"), dependencies.detailRequests)
        assertEquals(ChannelDetailPhase.Ready, store.state.value.detailPhase)
        assertEquals("技术吧", store.state.value.detail?.title)
        assertEquals(2, store.state.value.detail?.members?.size)
        store.stop()
    }

    @Test
    fun aFailedReadBecomesAnErrorAndRetryReadsAgain() = runTest {
        val dependencies = FakeChannelDependencies(source = supportedSource)
        dependencies.forumDetailResult = Result.failure(IllegalStateException("吧资料读取失败"))
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEvent.OpenChannelDetail("2"))
        advanceUntilIdle()
        assertEquals(ChannelDetailPhase.Error, store.state.value.detailPhase)
        assertEquals("吧资料读取失败", store.state.value.detailError)

        dependencies.forumDetailResult = Result.success(testForumDetail)
        store.dispatch(ChannelEvent.RetryChannelDetail)
        advanceUntilIdle()

        assertEquals(2, dependencies.detailRequests.size)
        assertEquals(ChannelDetailPhase.Ready, store.state.value.detailPhase)
        assertEquals("技术吧", store.state.value.detail?.title)
        store.stop()
    }

    @Test
    fun closingTheSheetCancelsAnInFlightRead() = runTest {
        val inner = FakeChannelDependencies(source = supportedSource)
        val gated = GatedDetailDependencies(inner)
        val store = ChannelStore(gated, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEvent.OpenChannelDetail("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEvent.CloseChannelDetail)
        advanceUntilIdle()
        gated.gate("2").complete(Result.success(testForumDetail))
        advanceUntilIdle()

        assertNull(store.state.value.detailChannelId)
        assertNull(store.state.value.detail)
        assertEquals(ChannelDetailPhase.Idle, store.state.value.detailPhase)
        store.stop()
    }

    @Test
    fun aSlowResponseForThePreviousChannelCannotOverwriteTheNewOne() = runTest {
        val inner = FakeChannelDependencies(source = supportedSource)
        val gated = GatedDetailDependencies(inner)
        val store = ChannelStore(gated, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEvent.OpenChannelDetail("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("1"))
        advanceUntilIdle()
        store.dispatch(ChannelEvent.OpenChannelDetail("1"))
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
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()
        store.dispatch(ChannelEvent.OpenChannelDetail("2"))
        advanceUntilIdle()

        store.dispatch(ChannelEvent.OpenChannelDetailThread("hot1"))
        advanceUntilIdle()

        assertEquals(listOf("hot1"), dependencies.openedThreads.map { it.topicId })
        assertTrue(store.state.value.isDetailOpen)
        store.stop()
    }

    @Test
    fun savedPreferencesLoadBeforeTheFirstTopicsRequest() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSort = true),
        )
        dependencies.preferences = ChannelPreferences(
            pinnedChannelIds = setOf("1"),
            sorts = mapOf("2" to ChannelTopicSort.SendTime),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        assertEquals(setOf("1"), store.state.value.forums.pinnedChannelIds)

        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        assertEquals(ChannelTopicSort.SendTime, store.state.value.forums.sort)
        assertEquals(
            Triple("2", ChannelTopicSort.SendTime, null as String?),
            dependencies.topicFilterRequests.last(),
        )
        store.stop()
    }

    @Test
    fun changingTheSortPersistsItAndReloadsThroughTheBrowseAxis() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSort = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelForumEvent.SetSort(ChannelTopicSort.SendTime))
        advanceUntilIdle()

        assertEquals(
            listOf(Triple("nmb", "2", ChannelTopicSort.SendTime)),
            dependencies.sortSaves,
        )
        assertEquals(
            Triple("2", ChannelTopicSort.SendTime, null as String?),
            dependencies.topicFilterRequests.last(),
        )
        store.stop()
    }

    @Test
    fun aFailedPinWriteShowsTheReasonAndRereadsTheStoredSet() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSort = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        // The optimistic chip flips first; the write then fails.
        dependencies.saveResult = Result.failure(IllegalStateException("当前宿主没有设置存储，置顶未保存"))
        store.dispatch(ChannelForumEvent.TogglePin("2"))
        advanceUntilIdle()

        assertEquals("当前宿主没有设置存储，置顶未保存", store.state.value.preferencesError)
        assertFalse(store.state.value.forums.isPinned("2"), "the pin is rolled back to the stored set")
        assertTrue(dependencies.pinSaves.isNotEmpty())
        store.stop()
    }

    @Test
    fun aFailedSortWriteKeepsTheReasonAndTheStoredOrder() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSort = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        dependencies.saveResult = Result.failure(IllegalStateException("排序未保存：磁盘只读"))
        store.dispatch(ChannelForumEvent.SetSort(ChannelTopicSort.SendTime))
        advanceUntilIdle()

        assertEquals("排序未保存：磁盘只读", store.state.value.preferencesError)
        assertEquals(ChannelTopicSort.ReplyTime, store.state.value.forums.sort)
        store.stop()
    }

    @Test
    fun signingReadsTheAckBackIntoTheChipState() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSign = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelForumEvent.SignChannel)
        advanceUntilIdle()

        assertEquals(listOf(Triple("nmb", "2", "技术版")), dependencies.signRequests)
        assertEquals(true, store.state.value.forums.signedIn)
        assertEquals(6, store.state.value.forums.signStreakDays)
        assertEquals(ChannelSignPhase.Idle, store.state.value.forums.signPhase)
        assertTrue(store.state.value.bannerMessage.orEmpty().startsWith("技术版 签到成功"))
        store.stop()
    }

    @Test
    fun batchSignProgressAndFinalCountsLandInTheSheet() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelSign = true),
        )
        dependencies.batchProgress = listOf(
            ChannelSignProgress(done = 1, total = 3, channelName = "综合版", succeeded = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelForumEvent.OpenBatchSign)
        store.dispatch(ChannelForumEvent.StartBatchSign)
        advanceUntilIdle()

        assertEquals(listOf("nmb" to true), dependencies.batchRequests)
        assertEquals(ChannelBatchSignPhase.Done, store.state.value.forums.batchSign?.phase)
        assertEquals(1, store.state.value.forums.batchSign?.result?.failed)
        assertEquals(2, store.state.value.forums.batchSign?.result?.signed)
        store.stop()
    }

    @Test
    fun notifyLevelWriteIsConfirmedByASecondServerRead() = runTest {
        val dependencies = FakeChannelDependencies(
            source = testChannelSource.copy(supportsChannelNotifyLevel = true),
        )
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()
        store.dispatch(ChannelEvent.SelectChannel("2"))
        advanceUntilIdle()

        store.dispatch(ChannelForumEvent.OpenNotifyLevel)
        advanceUntilIdle()
        assertEquals(1, dependencies.notifyRequests.size)

        dependencies.notifyResult = Result.success(testNotifyLevel.copy(currentId = 3))
        store.dispatch(ChannelForumEvent.SelectNotifyLevel(3))
        advanceUntilIdle()

        assertEquals(listOf(Triple("nmb", "2", 3)), dependencies.notifySaves)
        assertEquals(2, dependencies.notifyRequests.size)
        assertEquals(3, store.state.value.forums.notify?.level?.currentId)
        assertNull(store.state.value.forums.notify?.pendingLevelId)
        store.stop()
    }

    @Test
    fun aLocalFavoriteWritesThroughTheStoreAndCanBeReordered() = runTest {
        val local = testChannelSource.copy(supportsLocalFavorite = true)
        val dependencies = FakeChannelDependencies(source = local)
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChannelEvent.ToggleChannelFollow("1"))
        advanceUntilIdle()

        assertEquals(listOf(Triple("nmb", "1", true)), dependencies.favoriteSaves)
        assertEquals(listOf("1"), store.state.value.forums.favoriteChannelIds)
        assertEquals(true, store.state.value.isChannelFollowed("1"))

        store.dispatch(ChannelEvent.ToggleChannelFollow("2"))
        advanceUntilIdle()
        assertEquals(listOf("1", "2"), store.state.value.forums.favoriteChannelIds)

        store.dispatch(ChannelEvent.MoveChannelFavorite("2", up = true))
        advanceUntilIdle()

        assertEquals(Triple("nmb", "2", true), dependencies.favoriteMoves.single())
        assertEquals(listOf("2", "1"), store.state.value.forums.favoriteChannelIds)
        store.stop()
    }

    @Test
    fun aFailedFavoriteWriteReportsAndRereadsPreferences() = runTest {
        val local = testChannelSource.copy(supportsLocalFavorite = true)
        val dependencies = FakeChannelDependencies(source = local)
        dependencies.saveResult = Result.failure(IllegalStateException("关注未保存"))
        val store = ChannelStore(dependencies, this)
        store.start()
        advanceUntilIdle()

        store.dispatch(ChannelEvent.ToggleChannelFollow("1"))
        advanceUntilIdle()

        assertEquals("关注未保存", store.state.value.followError)
        assertEquals(emptyList(), store.state.value.forums.favoriteChannelIds)
        assertEquals(false, store.state.value.isChannelFollowed("1"))
        store.stop()
    }

}

/** Wraps the fixture port so a test can hold a detail read open. */
private class GatedDetailDependencies(
    private val inner: FakeChannelDependencies,
) : ChannelDependencies by inner {
    private val gates = mutableMapOf<String, CompletableDeferred<Result<ChannelDetail?>>>()

    fun gate(channelId: String): CompletableDeferred<Result<ChannelDetail?>> =
        gates.getOrPut(channelId) { CompletableDeferred() }

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetail?> = gate(channelId).await()}
