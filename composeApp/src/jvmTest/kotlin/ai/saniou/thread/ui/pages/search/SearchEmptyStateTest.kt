package ai.saniou.thread.ui.pages.search

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.source.ForumSearchConnector
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Search empty state: 热门搜索 exists only when this device has a real query history, and
 * picking one runs the same search a typed query runs.
 */
@OptIn(ExperimentalTestApi::class)
class SearchEmptyStateTest {

    @Test
    fun noHistoryMeansNoHotSearchBlock() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSearchPage(
                    dependencies = ThreadSearchDependencies(
                        connectors = listOf(SourceSearchConnector("nmb", FakeSearchConnector)),
                        sourceLabel = { "A岛" },
                        searchHistory = FakeSearchHistory(emptyList()),
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithText("搜索").assertExists()
        onNodeWithTag(ThreadSearchTestTags.RecentQueries).assertDoesNotExist()
        onNodeWithText("热门搜索").assertDoesNotExist()
    }

    @Test
    fun persistedHistoryPaintsHotSearchAndRunsIt() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val history = FakeSearchHistory(listOf("Pi Coding Agent", "Arch Linux"))
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSearchPage(
                    dependencies = ThreadSearchDependencies(
                        connectors = listOf(SourceSearchConnector("nmb", FakeSearchConnector)),
                        sourceLabel = { "A岛" },
                        searchHistory = history,
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadSearchTestTags.RecentQueries).assertExists()
        onNodeWithText("热门搜索").assertExists()
        onNodeWithText("Pi Coding Agent").assertExists()
        onNodeWithText("Arch Linux").assertExists()

        // Picking a chip is a real submit: it records and shows the result row.
        onNodeWithText("Arch Linux").performClick()
        waitForIdle()
        assertEquals("Arch Linux", history.lastRecorded)
        onNodeWithText("主题 Arch Linux").assertExists()
    }

    @Test
    fun submittingATypedQueryRecordsItOnce() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val history = FakeSearchHistory(emptyList())
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSearchPage(
                    dependencies = ThreadSearchDependencies(
                        connectors = listOf(SourceSearchConnector("nmb", FakeSearchConnector)),
                        sourceLabel = { "A岛" },
                        searchHistory = history,
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithContentDescription("搜索关键词").performTextInput("线程")
        onNodeWithContentDescription("搜索").performClick()
        waitForIdle()
        assertEquals(listOf("线程"), history.recorded)
    }
}

/** In-memory query log shaped like the real repository. */
private class FakeSearchHistory(initial: List<String>) : SearchHistoryRepository {
    private val state = MutableStateFlow(initial)
    val recorded = mutableListOf<String>()
    val lastRecorded: String? get() = recorded.lastOrNull()

    override fun observeRecent(limit: Int): Flow<List<String>> = state

    override suspend fun record(query: String) {
        recorded += query
        state.value = listOf(query) + state.value.filter { it != query }
    }

    override suspend fun clear() {
        state.value = emptyList()
    }
}

/** One real-shaped connector: every query answers with a topic titled after the query. */
private object FakeSearchConnector : ForumSearchConnector {
    override val sourceId: String = "nmb"

    override fun searchTopics(query: String): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun searchComments(query: String): Flow<PagingData<Comment>> = flowOf(PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.success(ForumSearchResult())

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = Result.success(
        SearchHitPage(
            topics = Page(
                items = listOf(
                    Topic(
                        id = "t-$query",
                        channelId = "c1",
                        channelName = "综合版",
                        title = "主题 $query",
                        content = "正文 $query",
                        summary = null,
                        author = Author(id = "a1", name = "作者"),
                        createdAt = Instant.fromEpochMilliseconds(0),
                        commentCount = 3,
                        agreeCount = 12,
                        sourceId = "nmb",
                        sourceName = "A岛",
                        sourceUrl = "https://example.com",
                    ),
                ),
            ),
        ),
    )
}
