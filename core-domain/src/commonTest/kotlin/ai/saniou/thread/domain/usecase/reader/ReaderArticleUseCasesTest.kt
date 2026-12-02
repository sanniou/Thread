package ai.saniou.thread.domain.usecase.reader

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.usecase.support.ArticlesQuery
import ai.saniou.thread.domain.usecase.support.FakeBookmarkRepository
import ai.saniou.thread.domain.usecase.support.FakeReaderRepository
import ai.saniou.thread.domain.usecase.support.article
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReaderArticleUseCasesTest {
    @Test
    fun articlesPagingForwardsDefaultFilters() = runTest {
        val repository = FakeReaderRepository()

        val flow = GetArticlesUseCase(repository)()

        assertSame(repository.articlesFlow, flow)
        assertEquals(listOf(ArticlesQuery(null, "", null, null)), repository.articlesQueries)
    }

    @Test
    fun articlesPagingForwardsEveryExplicitFilter() = runTest {
        val repository = FakeReaderRepository()

        GetArticlesUseCase(repository)(
            feedSourceId = "f7",
            query = "kotlin",
            isRead = false,
            isBookmarked = true,
        )

        assertEquals(
            listOf(ArticlesQuery("f7", "kotlin", isRead = false, isBookmarked = true)),
            repository.articlesQueries,
        )
    }

    @Test
    fun articleReturnsRepositoryValue() = runTest {
        val expected = article(id = "a9")
        val repository = FakeReaderRepository().apply { storedArticle = expected }

        val result = GetArticleUseCase(repository)("a9")

        assertEquals(expected, result)
        assertEquals(listOf("a9"), repository.getArticleCalls)
    }

    @Test
    fun articleReturnsNullWhenMissing() = runTest {
        val repository = FakeReaderRepository()

        assertNull(GetArticleUseCase(repository)("missing"))
    }

    @Test
    fun markAsReadForwardsFlag() = runTest {
        val repository = FakeReaderRepository()

        MarkArticleAsReadUseCase(repository)("a1", isRead = true)

        assertEquals(listOf("a1" to true), repository.readCalls)
    }

    @Test
    fun articleCountsDelegatesSourceId() = runTest {
        val repository = FakeReaderRepository().apply { articleCountsFlow = flowOf(4 to 7) }

        val result = GetArticleCountsUseCase(repository)("f1").toList()

        assertEquals(listOf(4 to 7), result)
        assertEquals(listOf("f1"), repository.articleCountsCalls)
    }

    @Test
    fun bookmarkingMarksArticleAndStoresQuoteBookmark() = runTest {
        val article = article(id = "a3", title = "好文章")
        val reader = FakeReaderRepository().apply { storedArticle = article }
        val bookmarks = FakeBookmarkRepository()

        ToggleArticleBookmarkUseCase(reader, bookmarks)("a3", currentStatus = false)

        assertEquals(listOf("a3" to true), reader.bookmarkedCalls)
        assertEquals(listOf("a3"), reader.getArticleCalls)

        val saved = bookmarks.added.single()
        assertTrue(saved is Bookmark.Quote)
        val quote = saved as Bookmark.Quote
        assertEquals("article_a3", quote.id)
        assertEquals("好文章", quote.content)
        assertEquals("a3", quote.sourceId)
        assertEquals("article", quote.sourceType)
        assertTrue(quote.tags.isEmpty())
        assertTrue(bookmarks.removedIds.isEmpty())
    }

    @Test
    fun bookmarkingMissingArticleOnlyMarksIt() = runTest {
        val reader = FakeReaderRepository().apply { storedArticle = null }
        val bookmarks = FakeBookmarkRepository()

        ToggleArticleBookmarkUseCase(reader, bookmarks)("a4", currentStatus = false)

        assertEquals(listOf("a4" to true), reader.bookmarkedCalls)
        assertTrue(bookmarks.added.isEmpty())
        assertTrue(bookmarks.removedIds.isEmpty())
    }

    @Test
    fun unbookmarkingOnlyRemovesConventionalBookmarkId() = runTest {
        val reader = FakeReaderRepository()
        val bookmarks = FakeBookmarkRepository()

        ToggleArticleBookmarkUseCase(reader, bookmarks)("a5", currentStatus = true)

        assertEquals(listOf("a5" to false), reader.bookmarkedCalls)
        assertEquals(listOf("article_a5"), bookmarks.removedIds)
        assertTrue(reader.getArticleCalls.isEmpty())
        assertTrue(bookmarks.added.isEmpty())
    }
}
