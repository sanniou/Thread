package ai.saniou.thread.feature.search

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.forum.workflow.search.SearchPage
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import cafe.adriel.voyager.navigator.Navigator
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.bindProvider
import org.kodein.di.compose.withDI

private const val TEST_SOURCE_ID = "tieba"

private data class QuerySearchCall(val sourceId: String, val query: String)

private class FakeForumSearchRepository : ForumSearchRepository {
    // Written from the page's search coroutine, read from the test thread inside `waitUntil`.
    private val searchLog = CopyOnWriteArrayList<QuerySearchCall>()

    /** Snapshot-iterating view: `CopyOnWriteArrayList` iterators never see concurrent appends. */
    val topicSearches: List<QuerySearchCall> get() = searchLog

    override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> {
        searchLog += QuerySearchCall(sourceId, query)
        return flowOf(PagingData.empty())
    }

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

private class EmptySourceRepository : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = emptyList()

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())

    override fun getSource(sourceId: String): Source? = null
}

/**
 * Page-level regression coverage for the forum [SearchPage] screen model contract.
 *
 * The page keys its ViewModel per route, but construction must resolve the production
 * `bindFactory<SearchViewModelParams, SearchViewModel>` binding. A Kodein tagged lookup would
 * fail here because the factory is untagged.
 */
@OptIn(ExperimentalTestApi::class)
class SearchPageSmokeTest {

    private fun searchDi(repository: FakeForumSearchRepository) = repository to testAppDi {
        bindProvider<ForumSearchRepository>(overrides = true) { repository }
        bindProvider<SourceRepository>(overrides = true) { EmptySourceRepository() }
    }

    @Test
    fun resolvesThroughTheProductionFactory() = runComposeUiTest {
        val repository = FakeForumSearchRepository()
        val (_, di) = searchDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = SearchPage(sourceId = TEST_SOURCE_ID, initialQuery = "kotlin"),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            repository.topicSearches.toList().isNotEmpty()
        }

        assertEquals(
            listOf(QuerySearchCall(TEST_SOURCE_ID, "kotlin")),
            repository.topicSearches.toList(),
        )
    }

    @Test
    fun differentSearchesGetIndependentViewModels() = runComposeUiTest {
        val repository = FakeForumSearchRepository()
        val (_, di) = searchDi(repository)
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                withDI(di) {
                    Navigator(SearchPage(TEST_SOURCE_ID, initialQuery = "alpha")) {
                        Column {
                            SearchPage(TEST_SOURCE_ID, initialQuery = "alpha").Content()
                            SearchPage(TEST_SOURCE_ID, initialQuery = "beta").Content()
                        }
                    }
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            repository.topicSearches.toList().map { it.query }.toSet() == setOf("alpha", "beta")
        }

        // A shared ViewModel would only ever search the first query.
        assertEquals(2, repository.topicSearches.toList().size)
    }
}
