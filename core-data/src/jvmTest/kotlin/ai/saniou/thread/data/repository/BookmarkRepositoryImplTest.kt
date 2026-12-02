package ai.saniou.thread.data.repository

import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class BookmarkRepositoryImplTest {
    @Test
    fun addPersistsBookmarkAndTagsAndPagingSourceReturnsThem() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            assertFalse(repository.isBookmarked("b1").first())

            repository.addBookmark(bookmark("b1", "saved article", 10, tags = listOf(tag("read-later"))))

            assertTrue(repository.isBookmarked("b1").first())
            val page = load(repository, query = null, tags = null)
            assertEquals(listOf("b1"), page.data.map(Bookmark::id))
            assertEquals(listOf("read-later"), page.data.single().tags.map(Tag::name))
            assertEquals(null, page.nextKey)
        }
    }

    @Test
    fun pagingSourceFiltersByQueryTagsAndCombination() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("a", "kotlin coroutines", 10, listOf(tag("read-later"))))
            repository.addBookmark(bookmark("b", "kotlin flows", 20, listOf(tag("favorite"))))
            repository.addBookmark(bookmark("c", "android notes", 30, listOf(tag("read-later"), tag("favorite"))))

            assertEquals(listOf("c", "b", "a"), load(repository, null, null).data.map(Bookmark::id))
            assertEquals(listOf("b", "a"), load(repository, "kotlin", null).data.map(Bookmark::id))
            assertEquals(listOf("c", "a"), load(repository, null, listOf("read-later")).data.map(Bookmark::id))
            assertEquals(
                listOf("c"),
                load(repository, "android", listOf("read-later", "favorite")).data.map(Bookmark::id),
            )
            assertTrue(load(repository, "missing", null).data.isEmpty())
            assertTrue(load(repository, null, listOf("missing")).data.isEmpty())
        }
    }

    @Test
    fun removeDeletesLocalRowWithoutRemoteCallForNonTiebaIds() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("b1", "saved", 10, listOf(tag("read-later"))))

            repository.removeBookmark("b1")

            assertFalse(repository.isBookmarked("b1").first())
            assertTrue(load(repository, null, null).data.isEmpty())
            assertTrue(db.database.bookmarkQueries.searchAllCount().executeAsOne() == 0L)
        }
    }

    @Test
    fun reAddingSameIdReplacesContentButKeepsSingleRow() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("b1", "first", 10))
            repository.addBookmark(bookmark("b1", "second", 20))

            val page = load(repository, null, null)
            assertEquals(1, page.data.size)
            assertEquals("second", (page.data.single() as Bookmark.Text).content)
            assertEquals(20L, page.data.single().createdAt.toEpochMilliseconds())
        }
    }

    private fun repository(db: TestDb): BookmarkRepositoryImpl {
        val threadStore = TiebaThreadStoreSync(
            api = unimplementedProxy<OfficialTiebaApi>(),
            webApi = unimplementedProxy<WebTiebaApi>(),
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
        )
        return BookmarkRepositoryImpl(db.database, threadStore)
    }

    private fun bookmark(
        id: String,
        content: String,
        createdAt: Long,
        tags: List<Tag> = emptyList(),
    ) = Bookmark.Text(
        id = id,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        tags = tags,
        content = content,
    )

    private fun tag(name: String) = Tag(
        id = "tag-$name",
        name = name,
        type = TagType.USER,
    )

    private suspend fun load(
        repository: BookmarkRepositoryImpl,
        query: String?,
        tags: List<String>?,
    ): PagingSource.LoadResult.Page<Int, Bookmark> = assertIs(
        repository.getBookmarks(query, tags).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false),
        )
    )
}
