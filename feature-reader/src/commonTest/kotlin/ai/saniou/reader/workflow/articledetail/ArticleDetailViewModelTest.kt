package ai.saniou.reader.workflow.articledetail

import ai.saniou.reader.workflow.reader.FakeReaderRepository
import ai.saniou.reader.workflow.reader.FakeWorkspaceSessionRepository
import ai.saniou.reader.workflow.reader.testArticle
import ai.saniou.reader.workflow.reader.testFeedSource
import ai.saniou.reader.workflow.runViewModelTest
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.reader.GetArticleUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.ToggleArticleBookmarkUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [ArticleDetailViewModel]: the production constructor builds the holder from
 * the injected use cases/ports, the adapter exposes the holder state and forwards events.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ArticleDetailViewModelTest {

    @Test
    fun loadResultIsVisibleThroughTheAdapter() = runViewModelTest {
        val harness = ArticleDetailHarness()

        val viewModel = harness.createViewModel()
        runCurrent()

        val state = viewModel.state.value
        assertEquals("article-1", state.article?.id)
        assertEquals("Source 1", state.feedSourceName)
        assertFalse(state.isLoading)
        assertEquals(1.0f, state.fontSizeScale)
        assertFalse(state.isMenuExpanded)
    }

    @Test
    fun readerChromeEventsAreForwardedWithoutAdapterLogic() = runViewModelTest {
        val viewModel = ArticleDetailHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(ArticleDetailContract.Event.OnToggleMenu(true))
        assertTrue(viewModel.state.value.isMenuExpanded)

        viewModel.onEvent(ArticleDetailContract.Event.OnChangeFontSize(1.4f))
        assertEquals(1.4f, viewModel.state.value.fontSizeScale)

        viewModel.onEvent(ArticleDetailContract.Event.OnToggleMenu(false))
        assertFalse(viewModel.state.value.isMenuExpanded)
    }

    @Test
    fun bookmarkEventGoesThroughTheProductionUseCase() = runViewModelTest {
        val harness = ArticleDetailHarness()

        val viewModel = harness.createViewModel()
        runCurrent()
        assertTrue(harness.repository.bookmarkMarks.isEmpty())

        viewModel.onEvent(ArticleDetailContract.Event.OnToggleBookmark)
        runCurrent()

        assertEquals(listOf("article-1" to true), harness.repository.bookmarkMarks)
        assertEquals(listOf("article_article-1"), harness.bookmarks.added.map(Bookmark::id))
        assertTrue(viewModel.state.value.article?.isBookmarked == true)
    }
}

private class ArticleDetailHarness(
    val repository: FakeReaderRepository = FakeReaderRepository(),
    val bookmarks: RecordingBookmarkRepository = RecordingBookmarkRepository(),
    val workspace: FakeWorkspaceSessionRepository = FakeWorkspaceSessionRepository(),
) {
    init {
        repository.setSources(testFeedSource("source-1", "Source 1"))
        repository.articleHandler = { testArticle(it, isBookmarked = false) }
    }

    fun createViewModel(): ArticleDetailViewModel = ArticleDetailViewModel(
        articleId = "article-1",
        getArticleUseCase = GetArticleUseCase(repository),
        getFeedSourceUseCase = GetFeedSourceUseCase(repository),
        toggleArticleBookmarkUseCase = ToggleArticleBookmarkUseCase(repository, bookmarks),
        contentGraphRepository = EmptyContentGraphRepository,
        updateWorkspaceSessionUseCase = UpdateWorkspaceSessionUseCase(workspace),
    )
}

private object EmptyContentGraphRepository : ContentGraphRepository {
    override suspend fun upsert(edge: ContentEdge) = Unit

    override suspend fun removeFor(reference: ContentReference) = Unit

    override fun getRelated(reference: ContentReference): Flow<PagingData<RelatedContent>> =
        flowOf(PagingData.empty())

    override suspend fun rebuild(reference: ContentReference): Int = 0
}

private class RecordingBookmarkRepository : BookmarkRepository {
    val added = mutableListOf<Bookmark>()
    val removed = mutableListOf<String>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("article detail never lists bookmarks")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removed += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}
