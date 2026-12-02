package ai.saniou.thread.data.source.usecase

import ai.saniou.thread.data.repository.ForumDetailRepositoryImpl
import ai.saniou.thread.data.repository.ForumSearchRepositoryImpl
import ai.saniou.thread.data.repository.ReportRepositoryImpl
import ai.saniou.thread.data.repository.TopicHubRepositoryImpl
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicHub
import ai.saniou.thread.domain.repository.ForumDetailRepository
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.ReportRepository
import ai.saniou.thread.domain.repository.TopicHubRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.domain.source.SearchSuggestion
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.usecase.channel.GetForumDetailUseCase
import ai.saniou.thread.domain.usecase.post.PrepareReportUseCase
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicHubUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Focused use-case tests with fake repositories plus the real repository implementations
 * over an empty registry, which pins the "unsupported source id" gating contract.
 */
class ForumExtrasUseCaseTest {

    @Test
    fun searchSuggestionsDelegateSourceQueryAndForumFlag() = runTest {
        val repository = RecordingForumSearchRepository().apply {
            suggestResult = Result.success(
                listOf(SearchSuggestion(text = "kotlin", sourceId = "tieba", isForum = true)),
            )
        }

        val result = GetSearchSuggestionsUseCase(repository)(
            sourceId = "tieba",
            query = "kot lin",
            isForum = true,
        )

        assertEquals(listOf("kotlin"), result.getOrThrow().map { it.text })
        assertEquals(
            listOf(SuggestCall(sourceId = "tieba", query = "kot lin", isForum = true)),
            repository.suggestCalls,
        )
    }

    @Test
    fun searchSuggestionsPropagateFailure() = runTest {
        val repository = RecordingForumSearchRepository().apply {
            suggestResult = Result.failure(IllegalStateException("suggest unavailable"))
        }

        val error = assertFailsWith<IllegalStateException> {
            GetSearchSuggestionsUseCase(repository)("tieba", "kotlin").getOrThrow()
        }

        assertEquals("suggest unavailable", error.message)
        assertEquals(listOf(SuggestCall("tieba", "kotlin", isForum = false)), repository.suggestCalls)
    }

    @Test
    fun prepareReportDelegatesSourceAndTarget() = runTest {
        val repository = RecordingReportRepository()
        val target = ReportTarget(topicId = "100", postId = "101", reasonId = "5")

        val handle = PrepareReportUseCase(repository)("tieba", target).getOrThrow()

        assertEquals("https://tieba.baidu.com/p/100?report=1", handle.url)
        assertEquals(listOf(ReportCall("tieba", target)), repository.calls)
    }

    @Test
    fun getForumDetailDelegatesSourceAndChannel() = runTest {
        val repository = RecordingForumDetailRepository()
        val detail = ForumDetail(channelId = "42", forumName = "测试吧")

        val result = GetForumDetailUseCase(repository)("tieba", "42").getOrThrow()

        assertEquals(detail, result)
        assertEquals(listOf("tieba" to "42"), repository.calls)
    }

    @Test
    fun getTopicHubDefaultsBlankTopicNameAndDelegates() = runTest {
        val repository = RecordingTopicHubRepository()

        val hub = GetTopicHubUseCase(repository)("tieba", "500").getOrThrow()

        assertEquals("500", hub.id)
        assertEquals(listOf(TopicHubCall("tieba", "500", "")), repository.calls)
    }

    @Test
    fun searchSuggestionsForUnsupportedSourceReturnEmptySuccess() = runTest {
        val repository = ForumSearchRepositoryImpl(DefaultConnectorRegistry(sources = emptySet()))

        val suggestions = GetSearchSuggestionsUseCase(repository)("unknown", "kotlin").getOrThrow()

        assertTrue(suggestions.isEmpty())
    }

    @Test
    fun repositoriesRejectUnsupportedSourceIds() = runTest {
        val registry = DefaultConnectorRegistry(sources = emptySet())

        val forumDetail = assertFailsWith<UnsupportedOperationException> {
            ForumDetailRepositoryImpl(registry).getForumDetail("unknown", "42").getOrThrow()
        }
        assertTrue(forumDetail.message.orEmpty().contains("does not support forum detail"))

        val topicHub = assertFailsWith<UnsupportedOperationException> {
            TopicHubRepositoryImpl(registry).getTopicHub("unknown", "500").getOrThrow()
        }
        assertTrue(topicHub.message.orEmpty().contains("does not support topic hub"))

        val report = assertFailsWith<UnsupportedOperationException> {
            ReportRepositoryImpl(registry).prepareReport(
                "unknown",
                ReportTarget(topicId = "100", postId = "101"),
            ).getOrThrow()
        }
        assertTrue(report.message.orEmpty().contains("does not support report"))
    }

    @Test
    fun repositoriesRouteSupportedSourceIdsToConnectors() = runTest {
        val forumConnector = RecordingForumDetailConnector()
        val topicConnector = RecordingTopicHubConnector()
        val reportConnector = RecordingReportConnector()
        val registry = DefaultConnectorRegistry(
            sources = emptySet(),
            forumDetailConnectors = setOf(forumConnector),
            topicHubConnectors = setOf(topicConnector),
            reportConnectors = setOf(reportConnector),
        )

        assertEquals(
            "42",
            ForumDetailRepositoryImpl(registry).getForumDetail("tieba", "42").getOrThrow().channelId,
        )
        assertEquals(
            "500",
            TopicHubRepositoryImpl(registry).getTopicHub("tieba", "500").getOrThrow().id,
        )
        assertEquals(
            "https://tieba.baidu.com/report",
            ReportRepositoryImpl(registry)
                .prepareReport("tieba", ReportTarget(topicId = "100", postId = "101"))
                .getOrThrow()
                .url,
        )
        assertEquals(listOf("42"), forumConnector.calls)
        assertEquals(listOf(TopicHubCall("tieba", "500", "")), topicConnector.calls)
        assertEquals(1, reportConnector.calls.size)
    }

    private data class SuggestCall(val sourceId: String, val query: String, val isForum: Boolean)

    private data class ReportCall(val sourceId: String, val target: ReportTarget)

    private data class TopicHubCall(val sourceId: String, val topicId: String, val topicName: String)

    private class RecordingForumSearchRepository : ForumSearchRepository {
        val suggestCalls = mutableListOf<SuggestCall>()
        var suggestResult: Result<List<SearchSuggestion>> = Result.success(emptyList())

        override suspend fun suggest(
            sourceId: String,
            query: String,
            isForum: Boolean,
        ): Result<List<SearchSuggestion>> {
            suggestCalls += SuggestCall(sourceId, query, isForum)
            return suggestResult
        }

        override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> =
            flowOf(PagingData.empty())

        override fun searchComments(sourceId: String, query: String): Flow<PagingData<Comment>> =
            flowOf(PagingData.empty())

        override fun searchChannels(sourceId: String, query: String): Flow<PagingData<Channel>> =
            flowOf(PagingData.empty())

        override fun searchUsers(sourceId: String, query: String): Flow<PagingData<Author>> =
            flowOf(PagingData.empty())

        override fun searchChannelTopics(
            sourceId: String,
            channelId: String,
            channelName: String,
            query: String,
        ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())
    }

    private class RecordingReportRepository : ReportRepository {
        val calls = mutableListOf<ReportCall>()

        override suspend fun prepareReport(
            sourceId: String,
            target: ReportTarget,
        ): Result<ReportHandle> {
            calls += ReportCall(sourceId, target)
            return Result.success(ReportHandle(url = "https://tieba.baidu.com/p/100?report=1"))
        }
    }

    private class RecordingForumDetailRepository : ForumDetailRepository {
        val calls = mutableListOf<Pair<String, String>>()

        override suspend fun getForumDetail(
            sourceId: String,
            channelId: String,
        ): Result<ForumDetail> {
            calls += sourceId to channelId
            return Result.success(ForumDetail(channelId = channelId, forumName = "测试吧"))
        }
    }

    private class RecordingTopicHubRepository : TopicHubRepository {
        val calls = mutableListOf<TopicHubCall>()

        override suspend fun getTopicHub(
            sourceId: String,
            topicId: String,
            topicName: String,
        ): Result<TopicHub> {
            calls += TopicHubCall(sourceId, topicId, topicName)
            return Result.success(TopicHub(id = topicId, name = topicName.ifBlank { topicId }))
        }
    }

    private class RecordingForumDetailConnector : ForumDetailConnector {
        override val sourceId: String = "tieba"
        val calls = mutableListOf<String>()

        override suspend fun getForumDetail(channelId: String): Result<ForumDetail> {
            calls += channelId
            return Result.success(ForumDetail(channelId = channelId, forumName = "测试吧"))
        }
    }

    private class RecordingTopicHubConnector : TopicHubConnector {
        override val sourceId: String = "tieba"
        val calls = mutableListOf<TopicHubCall>()

        override suspend fun getTopicHub(topicId: String, topicName: String): Result<TopicHub> {
            calls += TopicHubCall(sourceId, topicId, topicName)
            return Result.success(TopicHub(id = topicId, name = topicName.ifBlank { topicId }))
        }
    }

    private class RecordingReportConnector : ReportConnector {
        override val sourceId: String = "tieba"
        val calls = mutableListOf<ReportTarget>()

        override suspend fun prepareReport(target: ReportTarget): Result<ReportHandle> {
            calls += target
            return Result.success(ReportHandle(url = "https://tieba.baidu.com/report"))
        }
    }
}
