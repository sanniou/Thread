package ai.saniou.thread.feature.search

import ai.saniou.forum.workflow.search.SearchPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.pageTestTopic
import ai.saniou.thread.feature.staticPagingData
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import org.kodein.di.bindProvider

private const val FORUM_SEARCH_TEST_SOURCE_ID = "tieba"

private class RenderedForumSearchRepository(
    private val topics: List<Topic> = emptyList(),
) : ForumSearchRepository {
    // Written from the page's search coroutine, read from the test thread inside `waitUntil`.
    private val searchLog = CopyOnWriteArrayList<Pair<String, String>>()

    /** Snapshot-iterating view: `CopyOnWriteArrayList` iterators never see concurrent appends. */
    val topicSearches: List<Pair<String, String>> get() = searchLog

    override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> {
        searchLog += sourceId to query
        return staticPagingData(topics)
    }

    override fun searchComments(sourceId: String, query: String): Flow<PagingData<Comment>> =
        staticPagingData(emptyList())

    override fun searchChannels(sourceId: String, query: String): Flow<PagingData<Channel>> =
        staticPagingData(emptyList())

    override fun searchUsers(
        sourceId: String,
        query: String,
    ): Flow<PagingData<ai.saniou.thread.domain.model.forum.Author>> = staticPagingData(emptyList())

    override fun searchChannelTopics(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> = staticPagingData(topics)
}

/** Rendered smoke coverage for the feature-forum [SearchPage]. */
@OptIn(ExperimentalTestApi::class)
class ForumSearchPageSmokeTest {

    private fun searchDi(repository: ForumSearchRepository) = testAppDi {
        bindProvider<ForumSearchRepository>(overrides = true) { repository }
        bindProvider<SourceRepository>(overrides = true) {
            PageTestSourceRepository(listOf())
        }
    }

    @Test
    fun rendersResultsAndSearchesAgainWhenTheQueryChanges() = runComposeUiTest {
        val repository = RenderedForumSearchRepository(
            topics = listOf(pageTestTopic(id = "topic-1", title = "Kotlin thread")),
        )
        val di = searchDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = SearchPage(sourceId = FORUM_SEARCH_TEST_SOURCE_ID, initialQuery = "kotlin"),
            )
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Kotlin thread").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Kotlin thread").assertIsDisplayed()
        assertEquals(listOf(FORUM_SEARCH_TEST_SOURCE_ID to "kotlin"), repository.topicSearches.toList())

        onNode(hasSetTextAction()).performTextReplacement("compose")
        waitUntil(timeoutMillis = 10_000) {
            repository.topicSearches.toList().any { it.second == "compose" }
        }
        assertEquals(
            listOf(FORUM_SEARCH_TEST_SOURCE_ID to "kotlin", FORUM_SEARCH_TEST_SOURCE_ID to "compose"),
            repository.topicSearches.toList(),
        )
    }

    @Test
    fun blankQueryKeepsTheSearchSurfaceIdle() = runComposeUiTest {
        val repository = RenderedForumSearchRepository()
        val di = searchDi(repository)
        setContent {
            PageTestHost(
                di = di,
                page = SearchPage(sourceId = FORUM_SEARCH_TEST_SOURCE_ID, initialQuery = ""),
            )
        }
        waitForIdle()

        onNode(hasSetTextAction()).assertIsDisplayed()
        kotlin.test.assertTrue(repository.topicSearches.isEmpty())
    }
}
