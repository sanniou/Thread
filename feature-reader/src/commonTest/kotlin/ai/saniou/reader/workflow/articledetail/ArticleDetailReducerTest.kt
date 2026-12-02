package ai.saniou.reader.workflow.articledetail

import ai.saniou.reader.workflow.reader.testArticle
import ai.saniou.thread.domain.model.content.RelatedContent
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ArticleDetailReducerTest {

    @Test
    fun loadStartedClearsErrorAndKeepsTheArticle() {
        val article = testArticle()
        val state = ArticleDetailUiState(
            article = article,
            error = IllegalStateException("boom"),
            isLoading = false,
        )

        val reduced = ArticleDetailReducer.reduce(state, ArticleDetailAction.LoadStarted)

        assertTrue(reduced.isLoading)
        assertNull(reduced.error)
        assertEquals(article, reduced.article)
    }

    @Test
    fun articleLoadedStoresArticleAndSourceName() {
        val article = testArticle()

        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(isLoading = true),
            ArticleDetailAction.ArticleLoaded(article = article, feedSourceName = "Source 1"),
        )

        assertEquals(article, reduced.article)
        assertEquals("Source 1", reduced.feedSourceName)
        assertEquals(false, reduced.isLoading)
    }

    @Test
    fun loadFailureStoresErrorAndStopsLoading() {
        val error = IllegalStateException("boom")

        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(isLoading = true),
            ArticleDetailAction.LoadFailed(error),
        )

        assertEquals(error, reduced.error)
        assertEquals(false, reduced.isLoading)
    }

    @Test
    fun bookmarkChangedFlipsOnlyTheBookmarkFlag() {
        val article = testArticle(isBookmarked = false)

        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(article = article),
            ArticleDetailAction.BookmarkChanged(isBookmarked = true),
        )

        assertEquals(true, assertNotNull(reduced.article).isBookmarked)
        assertEquals(article.title, assertNotNull(reduced.article).title)
    }

    @Test
    fun bookmarkChangeWithoutArticleIsANoop() {
        val state = ArticleDetailUiState()

        val reduced = ArticleDetailReducer.reduce(state, ArticleDetailAction.BookmarkChanged(true))

        assertNull(reduced.article)
    }

    @Test
    fun bookmarkFailureRestoresThePreviousArticleAndError() {
        val previous = testArticle(isBookmarked = false)
        val optimistic = previous.copy(isBookmarked = true)
        val error = IllegalStateException("toggle failed")

        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(article = optimistic),
            ArticleDetailAction.BookmarkFailed(previousArticle = previous, error = error),
        )

        assertEquals(previous, reduced.article)
        assertEquals(error, reduced.error)
    }

    @Test
    fun fontSizeChangeReplacesTheScale() {
        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(),
            ArticleDetailAction.FontSizeChanged(1.3f),
        )

        assertEquals(1.3f, reduced.fontSizeScale)
    }

    @Test
    fun menuExpansionReplacesTheFlag() {
        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(),
            ArticleDetailAction.MenuExpandedChanged(true),
        )

        assertTrue(reduced.isMenuExpanded)
    }

    @Test
    fun relatedPagerReplacesTheStateFieldByIdentity() {
        val pager = flowOf(PagingData.empty<RelatedContent>())

        val reduced = ArticleDetailReducer.reduce(
            ArticleDetailUiState(),
            ArticleDetailAction.RelatedPagingChanged(pager),
        )

        assertSame(pager, reduced.related)
    }
}
