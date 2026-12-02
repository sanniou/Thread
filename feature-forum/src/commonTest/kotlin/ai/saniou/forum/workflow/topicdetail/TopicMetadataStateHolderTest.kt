package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.post.PrepareReportUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicMetadataUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastAccessTimeUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private const val TOPIC_METADATA_NOW = 1_700_000_555_666L

@OptIn(ExperimentalCoroutinesApi::class)
class TopicMetadataStateHolderTest {

    @Test
    fun initialLoadPublishesMetadataPagesForumNameAndHistory() = runTest {
        val repository = FakeTopicRepository().apply {
            metadataHandler = { flowOf(testTopicMetadata(totalPages = 5)) }
        }
        val history = FakeHistoryRepository()
        val holder = createHolder(repository, history = history)
        runCurrent()

        val state = holder.state.value
        assertEquals(
            testTopicMetadata(totalPages = 5),
            (state.topicWrapper as UiStateWrapper.Success).value,
        )
        assertEquals(5, state.totalPages)
        assertEquals("测试吧", state.forumName)
        assertEquals(
            listOf(MetadataCall(TEST_SOURCE_ID, TEST_TOPIC_ID, forceRefresh = false)),
            repository.metadataCalls,
        )
        assertEquals(1, history.added.size)
        assertEquals(
            Instant.fromEpochMilliseconds(TOPIC_METADATA_NOW),
            history.added.single().accessTime,
        )
    }

    @Test
    fun metadataFailureExposesRetryThatForcesRefresh() = runTest {
        val repository = FakeTopicRepository().apply {
            metadataHandler = { flow { throw IllegalStateException("boom") } }
        }
        val holder = createHolder(repository)
        runCurrent()

        val error = (holder.state.value.topicWrapper as UiStateWrapper.Error).error
        assertNotNull(error.onRetry)

        repository.metadataHandler = { flowOf(testTopicMetadata(totalPages = 2)) }
        error.onRetry!!.invoke()
        runCurrent()

        assertTrue(holder.state.value.topicWrapper is UiStateWrapper.Success)
        assertEquals(
            listOf(
                MetadataCall(TEST_SOURCE_ID, TEST_TOPIC_ID, forceRefresh = false),
                MetadataCall(TEST_SOURCE_ID, TEST_TOPIC_ID, forceRefresh = true),
            ),
            repository.metadataCalls,
        )
    }

    @Test
    fun retryTopicLoadForcesRefresh() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        runCurrent()

        holder.onEvent(Event.RetryTopicLoad)
        runCurrent()

        assertEquals(
            listOf(false, true),
            repository.metadataCalls.map { it.forceRefresh },
        )
    }

    @Test
    fun refreshSignalsForcedMetadataReload() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        runCurrent()

        holder.refresh()
        runCurrent()

        assertEquals(
            listOf(false, true),
            repository.metadataCalls.map { it.forceRefresh },
        )
    }

    @Test
    fun staleMetadataResponseDoesNotOverwriteNewerLoad() = runTest {
        val first = CompletableDeferred<TopicMetadata>()
        val second = CompletableDeferred<TopicMetadata>()
        var callCount = 0
        val repository = FakeTopicRepository().apply {
            metadataHandler = {
                if (callCount++ == 0) {
                    flow { emit(first.await()) }
                } else {
                    flow { emit(second.await()) }
                }
            }
        }
        val holder = createHolder(repository)
        runCurrent()
        holder.refresh()
        runCurrent()
        assertEquals(2, repository.metadataCalls.size)

        second.complete(testTopicMetadata(title = "new"))
        runCurrent()
        assertEquals(
            "new",
            (holder.state.value.topicWrapper as UiStateWrapper.Success).value.title,
        )

        first.complete(testTopicMetadata(title = "stale"))
        runCurrent()
        assertEquals(
            "new",
            (holder.state.value.topicWrapper as UiStateWrapper.Success).value.title,
        )
    }

    @Test
    fun reportPostIsRejectedWhenTheSourceDoesNotSupportReports() = runTest {
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = false))
        val effects = collectEffects(store)
        val holder = createHolder(
            FakeTopicRepository(),
            supportsReport = false,
            store = store,
        )
        runCurrent()

        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        assertFalse(store.state.value.showReportDialog)
        assertEquals(
            listOf(TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportUnsupported)),
            effects,
        )
    }

    @Test
    fun reportPostOpensDialogForNonBlankPostId() = runTest {
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val holder = createHolder(FakeTopicRepository(), store = store)
        runCurrent()

        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        assertTrue(store.state.value.showReportDialog)
        assertEquals("post-1", store.state.value.reportTargetPostId)
    }

    @Test
    fun blankReportPostIdIsIgnored() = runTest {
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val holder = createHolder(FakeTopicRepository(), store = store)
        runCurrent()

        holder.onEvent(Event.ReportPost("   "))
        runCurrent()

        assertFalse(store.state.value.showReportDialog)
    }

    @Test
    fun submitReportOpensPreparedUrlAndClosesDialog() = runTest {
        val reportRepository = FakeReportRepository()
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val effects = collectEffects(store)
        val holder = createHolder(
            FakeTopicRepository(),
            reportRepository = reportRepository,
            store = store,
        )
        runCurrent()
        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        holder.onEvent(Event.SubmitReport("reason-1"))
        runCurrent()

        assertEquals(
            listOf(
                ReportCall(
                    sourceId = TEST_SOURCE_ID,
                    target = ReportTarget(
                        topicId = TEST_TOPIC_ID,
                        postId = "post-1",
                        channelId = "42",
                        channelName = "测试吧",
                        reasonId = "reason-1",
                    ),
                ),
            ),
            reportRepository.calls,
        )
        val state = store.state.value
        assertFalse(state.showReportDialog)
        assertFalse(state.isSubmittingReport)
        assertEquals(
            listOf(
                TopicDetailEffect.OpenReportUrl("https://report.example/1"),
                TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportPageReady),
            ),
            effects,
        )
    }

    @Test
    fun submitReportWithoutUrlShowsHandleMessage() = runTest {
        val reportRepository = FakeReportRepository().apply {
            handler = { Result.success(ReportHandle(message = "已提交")) }
        }
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val effects = collectEffects(store)
        val holder = createHolder(
            FakeTopicRepository(),
            reportRepository = reportRepository,
            store = store,
        )
        runCurrent()
        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        holder.onEvent(Event.SubmitReport("reason-1"))
        runCurrent()

        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportSubmitted("已提交")),
            ),
            effects,
        )
        assertFalse(store.state.value.showReportDialog)
    }

    @Test
    fun submitReportFailureKeepsDialogAndClearsSubmitting() = runTest {
        val reportRepository = FakeReportRepository().apply {
            handler = { Result.failure(IllegalStateException("boom")) }
        }
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val effects = collectEffects(store)
        val holder = createHolder(
            FakeTopicRepository(),
            reportRepository = reportRepository,
            store = store,
        )
        runCurrent()
        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        holder.onEvent(Event.SubmitReport("reason-1"))
        runCurrent()

        val state = store.state.value
        assertTrue(state.showReportDialog)
        assertFalse(state.isSubmittingReport)
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportSubmitFailed("boom")),
            ),
            effects,
        )
    }

    @Test
    fun submitReportIsGatedWhileInFlight() = runTest {
        val response = CompletableDeferred<Result<ReportHandle>>()
        val reportRepository = FakeReportRepository().apply {
            handler = { response.await() }
        }
        val store = TopicDetailStore(TopicDetailUiState(supportsReport = true))
        val holder = createHolder(
            FakeTopicRepository(),
            reportRepository = reportRepository,
            store = store,
        )
        runCurrent()
        holder.onEvent(Event.ReportPost("post-1"))
        runCurrent()

        holder.onEvent(Event.SubmitReport("reason-1"))
        runCurrent()
        holder.onEvent(Event.SubmitReport("reason-2"))
        runCurrent()

        assertEquals(1, reportRepository.calls.size)
        assertTrue(store.state.value.isSubmittingReport)

        response.complete(Result.success(ReportHandle(url = "https://report.example/1")))
        runCurrent()

        assertEquals(1, reportRepository.calls.size)
        assertFalse(store.state.value.isSubmittingReport)
    }

    @Test
    fun nonNumericTopicIdSkipsHistoryAndKeepsSourceId() = runTest {
        val history = FakeHistoryRepository()
        val repository = FakeTopicRepository()
        val holder = createHolder(repository, history = history, topicId = "topic-abc")
        runCurrent()

        assertTrue(history.added.isEmpty())
        assertEquals(
            listOf(MetadataCall(TEST_SOURCE_ID, "topic-abc", forceRefresh = false)),
            repository.metadataCalls,
        )
    }

    private fun TestScope.createHolder(
        repository: FakeTopicRepository,
        channelRepository: FakeChannelRepository = FakeChannelRepository(),
        history: FakeHistoryRepository = FakeHistoryRepository(),
        reportRepository: FakeReportRepository = FakeReportRepository(),
        supportsReport: Boolean = true,
        topicId: String = TEST_TOPIC_ID,
        store: TopicDetailStore = TopicDetailStore(TopicDetailUiState(supportsReport = supportsReport)),
    ): TopicMetadataStateHolder {
        val dependencies = TopicMetadataDependencies(
            sourceId = TEST_SOURCE_ID,
            topicId = topicId,
            getTopicMetadata = GetTopicMetadataUseCase(repository),
            getChannelName = GetChannelNameUseCase(channelRepository),
            updateLastAccessTime = UpdateTopicLastAccessTimeUseCase(repository, history),
            prepareReport = PrepareReportUseCase(reportRepository),
            supportsReport = supportsReport,
            now = { TOPIC_METADATA_NOW },
        )
        return TopicMetadataStateHolder(dependencies, store, backgroundScope)
    }
}