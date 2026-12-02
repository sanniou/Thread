package ai.saniou.thread.domain.usecase.bookmark

import ai.saniou.thread.domain.usecase.support.BookmarkQuery
import ai.saniou.thread.domain.usecase.support.FakeBookmarkRepository
import ai.saniou.thread.domain.usecase.support.FakeTagRepository
import ai.saniou.thread.domain.usecase.support.tag
import ai.saniou.thread.domain.usecase.support.textBookmark
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BookmarkUseCasesTest {
    @Test
    fun addForwardsBookmark() = runTest {
        val repository = FakeBookmarkRepository()
        val bookmark = textBookmark(id = "b9")

        AddBookmarkUseCase(repository)(bookmark)

        assertEquals(listOf(bookmark), repository.added)
    }

    @Test
    fun removeForwardsId() = runTest {
        val repository = FakeBookmarkRepository()

        RemoveBookmarkUseCase(repository)("b2")

        assertEquals(listOf("b2"), repository.removedIds)
    }

    @Test
    fun isBookmarkedDelegatesId() = runTest {
        val repository = FakeBookmarkRepository().apply { isBookmarkedFlow = flowOf(true) }

        val result = IsBookmarkedUseCase(repository)("b3").toList()

        assertEquals(listOf(true), result)
        assertEquals(listOf("b3"), repository.isBookmarkedCalls)
    }

    @Test
    fun tagsReturnRepositoryFlow() = runTest {
        val expected = listOf(tag())
        val repository = FakeTagRepository().apply { tagsFlow = flowOf(expected) }

        val result = GetTagsUseCase(repository)().toList()

        assertEquals(listOf(expected), result)
    }

    @Test
    fun bookmarksPagingUsesDefaultQueryAndTags() = runTest {
        val repository = FakeBookmarkRepository()
        val flow = GetBookmarksUseCase(repository)()

        flow.first()
        assertEquals(listOf(BookmarkQuery(query = null, tags = null)), repository.queries)
    }

    @Test
    fun bookmarksPagingForwardsQueryAndTags() = runTest {
        val repository = FakeBookmarkRepository()
        val flow = GetBookmarksUseCase(repository)(query = "kotlin", tags = listOf("later"))

        flow.first()

        assertEquals(listOf(BookmarkQuery(query = "kotlin", tags = listOf("later"))), repository.queries)
        assertTrue(repository.added.isEmpty())
    }
}
